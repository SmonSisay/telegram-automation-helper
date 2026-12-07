# telegram-automation-helper

Automatic keyword replies for **your** Telegram account using Telegram’s official **Chat Automation** API (BotFather **Secretary Mode**). Nothing asks for your phone number, login code, or password.

Two clients share the same behavior:

| Client | Where it runs | Best for |
|--------|----------------|----------|
| **Android app** | Phone (`android/`) | Run from the phone with a foreground service |
| **Desktop poller** | Windows / Linux / macOS (Go) | PC or VPS that stays on |

Use **one poller per bot token** at a time (do not run the Android app and the desktop poller together on the same token).

---

## What it does

1. You create a bot and connect it under **Telegram → Settings → Chat Automation** (enable **reply to messages**).
2. The app **polls** Telegram for `business_message` updates.
3. When someone **DMs your personal account** (not the bot) with text that matches your rules, it sends your configured reply **as you**.
4. **Optional (Android only):** if you save an agent-portal session link, the app can open that page periodically and tap **Extend session** while auto-reply is running.

Inbound only · private chats · **one reply per minute** per chat and rule · respects Telegram’s 24-hour window for new chats.

---

## Quick start (Android)

### 1. Install the APK

**From GitHub Actions (recommended)**

1. Open [**Actions**](https://github.com/SmonSisay/telegram-automation-helper/actions) → latest green **Build Android APK** run.
2. Download artifact **`KemerBet-apk`** (zip).
3. Unzip and install the `.apk` on your phone (allow install from unknown sources if prompted).

You can also click **Run workflow** to build without pushing code.

### 2. Bot and Telegram setup

1. In [@BotFather](https://t.me/BotFather): create a bot, copy the **token**, turn on **Secretary Mode** / Chat Automation for business.
2. On **Telegram Desktop** (easiest): **Settings → Chat Automation** → add your bot → allow **Reply to messages** → include the chats you need.
3. Open the Android app → complete the wizard → paste the **bot token** → set **keywords** (or leave empty to reply to every message) → set the **reply text**.

### 3. Run

Tap **Start auto-reply**. Keep the notification visible; disable battery optimization for the app if Android stops the service.

**Test:** from a second account, message **your user** (not the bot) with a keyword such as `hi`.

### Settings

- **Token:** leave blank to keep the saved token; paste a new one to replace it.
- **Keywords / reply:** edit anytime; saving restarts the poller if it is already running.
- **Agent session link (optional):** paste `https://kemeragent.com/a/…` only if you use that portal. **No link = extend does nothing.** Remove the saved link to turn it off. The URL is stored encrypted—treat it like a password.

---

## Quick start (desktop / Go)

Requirements: [Go 1.22+](https://go.dev/dl/)

```bash
git clone https://github.com/SmonSisay/telegram-automation-helper.git
cd telegram-automation-helper
go test ./...
go build -o telegram-poller .
```

First run creates `.env` and `config/rules.json` next to the binary.

1. Put `BOT_TOKEN=...` in `.env`.
2. Connect the bot under **Chat Automation** (same as Android).
3. Run `./telegram-poller` (or your chosen binary name).

**Console commands:** `status` · `pause` · `resume` · `help` · `disconnect` (instructions only; disconnect in Telegram settings).

---

## Rules (`config/rules.json`)

```json
{
  "paused": false,
  "rules": [
    {
      "id": "welcome",
      "name": "Welcome",
      "keywords": ["hi", "hello"],
      "response": "Your reply text here",
      "enabled": true,
      "matchType": "contains_keyword"
    }
  ]
}
```

| Field | Meaning |
|-------|--------|
| `keywords` | Empty list = match **every** inbound message (catch-all). Keyword rules win over catch-all. |
| `matchType` | `exact` · `contains_keyword` (word boundary) · `contains_phrase` |
| `paused` | `true` stops all auto-replies |

On Android, the wizard/settings screen edits the primary rule; the same JSON format is used internally.

---

## Telegram limits

- One connected automation bot per account.
- Replies only in **private** chats you authorized; Telegram may block chats with no message in the last **24 hours**.
- On HTTP **429**, the client waits `retry_after` and retries once.
- Reply content must follow [Telegram’s rules](https://core.telegram.org/bots/faq); you are responsible for your messages.

---

## Privacy and local data

| Stored | Where | Contents |
|--------|--------|----------|
| Bot token | Android encrypted prefs / desktop `.env` | Secret—never commit |
| Rules | `config/rules.json` or app storage | Keywords and reply text |
| State | `config/state.json` (desktop) | Connection IDs, update IDs, cooldown timestamps—**not** message bodies |

---

## Build Android APK locally

Needs Android SDK 34 and JDK 17:

```bash
cd android
chmod +x gradlew
./gradlew assembleRelease
```

The release APK is copied to the repository root as `KemerBet.apk` (legacy filename from the build script).

---

## Repository layout

```
├── android/          # Android app (Kotlin)
├── config/rules.json # Default rules (embedded in Go binary on first run)
├── *.go              # Desktop poller
└── .github/workflows # CI: build APK on push to main
```

---

## License

Use and modify for your own automation. Not affiliated with Telegram.