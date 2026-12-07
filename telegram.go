package main

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"
)

type apiError struct {
	msg        string
	retryAfter int
}

func (e *apiError) Error() string { return e.msg }

type apiEnvelope struct {
	OK          bool            `json:"ok"`
	Result      json.RawMessage `json:"result"`
	Description string          `json:"description"`
	Parameters  *struct {
		RetryAfter int `json:"retry_after"`
	} `json:"parameters"`
}

var httpClient = &http.Client{Timeout: 70 * time.Second}

var runCtx = context.Background()

func apiCall(token, method string, body any) (json.RawMessage, error) {
	raw, err := doAPI(token, method, body)
	if err != nil {
		if ae, ok := err.(*apiError); ok && ae.retryAfter > 0 {
			select {
			case <-runCtx.Done():
				return nil, runCtx.Err()
			case <-time.After(time.Duration(ae.retryAfter) * time.Second):
			}
			return doAPI(token, method, body)
		}
		return nil, err
	}
	return raw, nil
}

func doAPI(token, method string, body any) (json.RawMessage, error) {
	payload, err := json.Marshal(body)
	if err != nil {
		return nil, err
	}
	url := "https://api.telegram.org/bot" + token + "/" + method
	req, err := http.NewRequestWithContext(runCtx, http.MethodPost, url, bytes.NewReader(payload))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", "application/json")
	res, err := httpClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer res.Body.Close()
	buf, err := io.ReadAll(res.Body)
	if err != nil {
		return nil, err
	}
	var env apiEnvelope
	if err := json.Unmarshal(buf, &env); err != nil {
		return nil, fmt.Errorf("bad JSON from Telegram (%d)", res.StatusCode)
	}
	if !env.OK {
		retry := 0
		if env.Parameters != nil {
			retry = env.Parameters.RetryAfter
		} else if res.StatusCode == 429 {
			retry = 1
		}
		msg := env.Description
		if msg == "" {
			msg = "Telegram error"
		}
		return nil, &apiError{msg: msg, retryAfter: retry}
	}
	return env.Result, nil
}

type User struct {
	ID        int64  `json:"id"`
	IsBot     bool   `json:"is_bot"`
	FirstName string `json:"first_name"`
	LastName  string `json:"last_name"`
	Username  string `json:"username"`
}

type Chat struct {
	ID   int64  `json:"id"`
	Type string `json:"type"`
}

type Message struct {
	MessageID            int64  `json:"message_id"`
	From                 *User  `json:"from"`
	Chat                 Chat   `json:"chat"`
	Text                 string `json:"text"`
	BusinessConnectionID string `json:"business_connection_id"`
}

type BusinessConnection struct {
	ID        string     `json:"id"`
	User      User       `json:"user"`
	IsEnabled bool       `json:"is_enabled"`
	Rights    ConnRights `json:"rights"`
}

type Update struct {
	UpdateID           int64               `json:"update_id"`
	BusinessConnection *BusinessConnection `json:"business_connection"`
	BusinessMessage    *Message            `json:"business_message"`
}

func getUpdates(token string, offset int64) ([]Update, error) {
	raw, err := apiCall(token, "getUpdates", map[string]any{
		"offset":          offset,
		"timeout":         50,
		"allowed_updates": []string{"business_connection", "business_message"},
	})
	if err != nil {
		return nil, err
	}
	var updates []Update
	if err := json.Unmarshal(raw, &updates); err != nil {
		return nil, err
	}
	return updates, nil
}

func sendMessage(token, connectionID string, chatID int64, text string) error {
	_, err := apiCall(token, "sendMessage", map[string]any{
		"business_connection_id": connectionID,
		"chat_id":                chatID,
		"text":                   text,
		"parse_mode":             "Markdown",
	})
	return err
}

func getBusinessConnection(token, id string) (*BusinessConnection, error) {
	raw, err := apiCall(token, "getBusinessConnection", map[string]any{
		"business_connection_id": id,
	})
	if err != nil {
		return nil, err
	}
	var c BusinessConnection
	if err := json.Unmarshal(raw, &c); err != nil {
		return nil, err
	}
	return &c, nil
}

func deleteWebhook(token string) error {
	_, err := apiCall(token, "deleteWebhook", map[string]any{"drop_pending_updates": false})
	return err
}

func dnsHint(err error) string {
	s := err.Error()
	if strings.Contains(s, "no such host") || strings.Contains(s, "ENOTFOUND") || strings.Contains(s, "dns") {
		return "DNS cannot resolve api.telegram.org. Check internet, try another DNS (1.1.1.1), or use the same VPN you use for the Telegram app."
	}
	return s
}
