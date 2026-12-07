package main

import (
	_ "embed"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
)

//go:embed config/rules.json
var bundledRules []byte

const maxProcessed = 500

type Rule struct {
	ID        string   `json:"id"`
	Name      string   `json:"name"`
	Keywords  []string `json:"keywords"`
	Response  string   `json:"response"`
	Enabled   *bool    `json:"enabled"`
	MatchType string   `json:"matchType"`
}

func (r Rule) isOn() bool {
	return r.Enabled == nil || *r.Enabled
}

type RulesDoc struct {
	Paused bool   `json:"paused"`
	Rules  []Rule `json:"rules"`
}

type ConnUser struct {
	ID        int64  `json:"id"`
	IsBot     bool   `json:"is_bot"`
	FirstName string `json:"first_name"`
	LastName  string `json:"last_name"`
	Username  string `json:"username"`
}

type ConnRights struct {
	CanReply bool `json:"can_reply"`
}

type StoredConn struct {
	ID        string     `json:"id"`
	UserID    int64      `json:"user_id"`
	IsEnabled bool       `json:"is_enabled"`
	Rights    ConnRights `json:"rights"`
	User      ConnUser   `json:"user"`
}

type AppState struct {
	Processed   []string               `json:"processed"`
	Connections map[string]StoredConn  `json:"connections"`
	LastSent    map[string]int64       `json:"lastSent"`
	mu          sync.Mutex             `json:"-"`
}

var (
	appRoot   string
	rulesPath string
	statePath string
)

func initPaths() {
	appRoot = findRoot()
	_ = os.MkdirAll(filepath.Join(appRoot, "config"), 0755)
	rulesPath = filepath.Join(appRoot, "config", "rules.json")
	statePath = filepath.Join(appRoot, "config", "state.json")
	ensureSidecars()
}

func findRoot() string {
	if exe, err := os.Executable(); err == nil {
		dir := filepath.Dir(exe)
		if resolved, err := filepath.EvalSymlinks(dir); err == nil {
			dir = resolved
		}
		return dir
	}
	wd, _ := os.Getwd()
	return wd
}

func ensureSidecars() {
	if _, err := os.Stat(rulesPath); err != nil {
		_ = os.WriteFile(rulesPath, bundledRules, 0644)
	}
	envPath := filepath.Join(appRoot, ".env")
	if _, err := os.Stat(envPath); err != nil {
		_ = os.WriteFile(envPath, []byte("BOT_TOKEN=\n"), 0600)
	}
}

func loadEnv() {
	data, err := os.ReadFile(filepath.Join(appRoot, ".env"))
	if err != nil {
		return
	}
	for _, line := range strings.Split(string(data), "\n") {
		line = strings.TrimSpace(strings.TrimSuffix(line, "\r"))
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		eq := strings.IndexByte(line, '=')
		if eq < 1 {
			continue
		}
		key := strings.TrimSpace(line[:eq])
		val := strings.TrimSpace(line[eq+1:])
		val = strings.Trim(val, `"'`)
		if os.Getenv(key) == "" {
			_ = os.Setenv(key, val)
		}
	}
}

func atomicWrite(path string, data []byte) error {
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, data, 0600); err != nil {
		return err
	}
	return os.Rename(tmp, path)
}

func loadRules() (RulesDoc, error) {
	raw, err := os.ReadFile(rulesPath)
	if err != nil {
		return RulesDoc{}, fmt.Errorf("missing %s", rulesPath)
	}
	var doc RulesDoc
	if err := json.Unmarshal(raw, &doc); err != nil {
		return RulesDoc{}, fmt.Errorf("invalid JSON in rules.json: %w", err)
	}
	if doc.Rules == nil {
		return RulesDoc{}, fmt.Errorf("rules.json must have a rules array")
	}
	okType := map[string]bool{"exact": true, "contains_keyword": true, "contains_phrase": true, "contains": true, "": true}
	for _, r := range doc.Rules {
		if r.ID == "" {
			return RulesDoc{}, fmt.Errorf("each rule needs an id")
		}
		if strings.TrimSpace(r.Response) == "" {
			return RulesDoc{}, fmt.Errorf("rule %s needs a response", r.ID)
		}
		if !okType[strings.ToLower(r.MatchType)] {
			return RulesDoc{}, fmt.Errorf("rule %s has unknown matchType %s", r.ID, r.MatchType)
		}
	}
	return doc, nil
}

func saveRules(doc RulesDoc) error {
	b, err := json.MarshalIndent(doc, "", "  ")
	if err != nil {
		return err
	}
	return atomicWrite(rulesPath, append(b, '\n'))
}

func loadState() *AppState {
	st := &AppState{
		Connections: map[string]StoredConn{},
		LastSent:    map[string]int64{},
	}
	raw, err := os.ReadFile(statePath)
	if err != nil {
		return st
	}
	_ = json.Unmarshal(raw, st)
	if st.Connections == nil {
		st.Connections = map[string]StoredConn{}
	}
	if st.LastSent == nil {
		st.LastSent = map[string]int64{}
	}
	return st
}

func saveState(st *AppState) {
	st.mu.Lock()
	defer st.mu.Unlock()
	b, err := json.MarshalIndent(st, "", "  ")
	if err != nil {
		return
	}
	_ = atomicWrite(statePath, append(b, '\n'))
}

func rememberProcessed(st *AppState, updateID int64) bool {
	id := strconv.FormatInt(updateID, 10)
	for _, p := range st.Processed {
		if p == id {
			return false
		}
	}
	st.Processed = append(st.Processed, id)
	if len(st.Processed) > maxProcessed {
		st.Processed = st.Processed[len(st.Processed)-maxProcessed:]
	}
	return true
}
