package main

import (
	"bufio"
	"context"
	"fmt"
	"os"
	"os/signal"
	"strings"
	"sync/atomic"
	"syscall"
	"time"
)

var (
	runCancel context.CancelFunc
	appState  *AppState
	closing   atomic.Bool
)

func requestShutdown() {
	if !closing.CompareAndSwap(false, true) {
		return
	}
	fmt.Println("Closing. Releasing network connections...")
	if runCancel != nil {
		runCancel()
	}
	if appState != nil {
		saveState(appState)
	}
	httpClient.CloseIdleConnections()
	os.Exit(0)
}

func banner() {
	fmt.Print(`
 ██╗  ██╗███████╗███╗   ███╗███████╗██████╗     ██████╗ ███████╗████████╗
 ██║ ██╔╝██╔════╝████╗ ████║██╔════╝██╔══██╗    ██╔══██╗██╔════╝╚══██╔══╝
 █████╔╝ █████╗  ██╔████╔██║█████╗  ██████╔╝    ██████╔╝█████╗     ██║
 ██╔═██╗ ██╔══╝  ██║╚██╔╝██║██╔══╝  ██╔══██╗    ██╔══██╗██╔══╝     ██║
 ██║  ██╗███████╗██║ ╚═╝ ██║███████╗██║  ██║    ██████╔╝███████╗   ██║
 ╚═╝  ╚═╝╚══════╝╚═╝     ╚═╝╚══════╝╚═╝  ╚═╝    ╚═════╝ ╚══════╝   ╚═╝

`)
}

func printStatus(st *AppState) {
	doc, err := loadRules()
	if err != nil {
		fmt.Println("Rules:", err)
		doc.Paused = true
	}
	if doc.Paused {
		fmt.Println("App: paused (no auto-replies)")
	} else {
		fmt.Println("App: running")
	}
	if len(st.Connections) == 0 {
		fmt.Println("Telegram: no Chat Automation connection yet.")
		fmt.Println("In Telegram: Settings → Chat Automation → add this bot. Enable Secretary Mode in @BotFather first.")
		return
	}
	for _, c := range st.Connections {
		fmt.Println("Telegram:", summarizeConnection(c))
		if !c.IsEnabled {
			fmt.Println("Disconnected in Telegram. Re-add the bot under Settings → Chat Automation.")
		} else if !canReply(c) {
			fmt.Println("Connected but reply permission is off. Reconnect and allow replies.")
		}
	}
}

func setPaused(paused bool) {
	doc, err := loadRules()
	if err != nil {
		fmt.Println(err)
		return
	}
	doc.Paused = paused
	if err := saveRules(doc); err != nil {
		fmt.Println(err)
		return
	}
	if paused {
		fmt.Println("Paused. Incoming messages will not get auto-replies.")
	} else {
		fmt.Println("Resumed.")
	}
}

func onCommand(line string, st *AppState) {
	cmd := strings.ToLower(strings.TrimSpace(line))
	switch cmd {
	case "":
		return
	case "pause":
		setPaused(true)
	case "resume":
		setPaused(false)
	case "status":
		printStatus(st)
	case "disconnect":
		setPaused(true)
		fmt.Println("This app cannot remove the bot from your profile. Open Telegram → Settings → Chat Automation and disconnect it there.")
	case "help", "?":
		fmt.Println("Commands: status | pause | resume | disconnect | help")
	default:
		fmt.Println("Unknown command. Type help.")
	}
}

func main() {
	initPaths()
	loadEnv()
	banner()

	token := os.Getenv("BOT_TOKEN")
	if token == "" {
		fmt.Println("Working folder:", appRoot)
		fmt.Println("Set BOT_TOKEN in the .env file next to kemer_tg.exe, then run the exe again.")
		fmt.Println("The exe writes .env and config/rules.json beside itself if they are missing.")
		os.Exit(1)
	}

	st := loadState()
	appState = st
	runCtx, runCancel = context.WithCancel(context.Background())

	go func() {
		sc := bufio.NewScanner(os.Stdin)
		for sc.Scan() {
			onCommand(sc.Text(), st)
		}
	}()

	hookWindowClose()
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, os.Interrupt, syscall.SIGTERM)
	go func() {
		<-sig
		requestShutdown()
	}()

	fmt.Println("Please wait until startup completes...")
	for {
		if closing.Load() {
			return
		}
		if err := deleteWebhook(token); err != nil {
			fmt.Println("Cannot reach Telegram yet:", dnsHint(err))
			time.Sleep(5 * time.Second)
			continue
		}
		break
	}
	printStatus(st)
	fmt.Println("Ready. Polling. Type help. Close this window or Ctrl+C to stop.")

	var offset int64
	for !closing.Load() {
		updates, err := getUpdates(token, offset)
		if err != nil {
			if closing.Load() || runCtx.Err() != nil {
				return
			}
			fmt.Println("getUpdates failed:", err)
			time.Sleep(3 * time.Second)
			continue
		}
		for _, u := range updates {
			offset = u.UpdateID + 1
			handleUpdate(token, st, u)
		}
	}
}
