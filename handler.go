package main

import (
	"fmt"
	"strings"
	"time"
)

const cooldown = time.Minute

func canReply(c StoredConn) bool {
	return c.IsEnabled && c.Rights.CanReply
}

func summarizeConnection(c StoredConn) string {
	name := strings.TrimSpace(c.User.FirstName + " " + c.User.LastName)
	if name == "" {
		name = c.User.Username
	}
	if name == "" {
		name = fmt.Sprintf("%d", c.User.ID)
	}
	reply := "no_reply"
	if canReply(c) {
		reply = "can_reply"
	}
	on := "disabled"
	if c.IsEnabled {
		on = "enabled"
	}
	return fmt.Sprintf("%s (%s, %s, id=%s)", name, on, reply, c.ID)
}

func storeConnection(st *AppState, c *BusinessConnection) {
	if c == nil || c.ID == "" {
		return
	}
	st.Connections[c.ID] = StoredConn{
		ID:        c.ID,
		UserID:    c.User.ID,
		IsEnabled: c.IsEnabled,
		Rights:    c.Rights,
		User:      ConnUser{ID: c.User.ID, IsBot: c.User.IsBot, FirstName: c.User.FirstName, LastName: c.User.LastName, Username: c.User.Username},
	}
}

func ensureConnection(token string, st *AppState, id string) (StoredConn, error) {
	if c, ok := st.Connections[id]; ok {
		return c, nil
	}
	got, err := getBusinessConnection(token, id)
	if err != nil {
		return StoredConn{}, err
	}
	storeConnection(st, got)
	return st.Connections[id], nil
}

func isOutgoing(msg *Message, conn StoredConn) bool {
	if msg.From == nil {
		return false
	}
	if conn.UserID != 0 && msg.From.ID == conn.UserID {
		return true
	}
	return msg.From.IsBot
}

func cooldownKey(chatID int64, ruleID string) string {
	return fmt.Sprintf("%d:%s", chatID, ruleID)
}

func inCooldown(st *AppState, chatID int64, ruleID string) bool {
	prev, ok := st.LastSent[cooldownKey(chatID, ruleID)]
	if !ok {
		return false
	}
	return time.Now().UnixMilli()-prev < cooldown.Milliseconds()
}

func markSent(st *AppState, chatID int64, ruleID string) {
	if st.LastSent == nil {
		st.LastSent = map[string]int64{}
	}
	st.LastSent[cooldownKey(chatID, ruleID)] = time.Now().UnixMilli()
	if len(st.LastSent) > 500 {
		// shortcut: drop oldest keys by iteration order when map grows too large, prune on next save is enough
		n := 0
		for k := range st.LastSent {
			if n > 100 {
				delete(st.LastSent, k)
			}
			n++
		}
	}
}

func handleUpdate(token string, st *AppState, u Update) {
	if !rememberProcessed(st, u.UpdateID) {
		saveState(st)
		return
	}
	if u.BusinessConnection != nil {
		storeConnection(st, u.BusinessConnection)
		saveState(st)
		fmt.Println("Connection:", summarizeConnection(st.Connections[u.BusinessConnection.ID]))
		return
	}
	msg := u.BusinessMessage
	if msg == nil {
		saveState(st)
		return
	}
	doc, err := loadRules()
	if err != nil {
		fmt.Println(err.Error())
		saveState(st)
		return
	}
	if doc.Paused {
		saveState(st)
		return
	}
	if msg.BusinessConnectionID == "" {
		saveState(st)
		return
	}
	conn, err := ensureConnection(token, st, msg.BusinessConnectionID)
	if err != nil {
		fmt.Println("getBusinessConnection failed:", err)
		saveState(st)
		return
	}
	if !canReply(conn) {
		saveState(st)
		return
	}
	if isOutgoing(msg, conn) {
		saveState(st)
		return
	}
	if msg.Text == "" {
		saveState(st)
		return
	}
	if msg.Chat.Type != "" && msg.Chat.Type != "private" {
		saveState(st)
		return
	}
	rule := pickRule(doc.Rules, msg.Text)
	if rule == nil {
		saveState(st)
		return
	}
	chatID := msg.Chat.ID
	if msg.From != nil {
		chatID = msg.From.ID
	}
	if inCooldown(st, chatID, rule.ID) {
		saveState(st)
		return
	}
	markSent(st, chatID, rule.ID)
	if err := sendMessage(token, msg.BusinessConnectionID, chatID, rule.Response); err != nil {
		fmt.Printf("sendMessage failed: %s chat=%d type=%s\n", err, chatID, msg.Chat.Type)
		if strings.Contains(err.Error(), "BUSINESS_PEER_INVALID") {
			fmt.Println("This private chat is not in Chat Automation. Settings → Chat Automation → your bot → include this chat. It must show the bot bar. Test from a second account DMing your personal user.")
		}
		saveState(st)
		return
	}
	fmt.Printf("Replied with rule %s (update %d)\n", rule.ID, u.UpdateID)
	saveState(st)
}
