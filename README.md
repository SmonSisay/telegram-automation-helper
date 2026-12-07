# telegram-automation-helper

Telegram **Chat Automation** keyword auto-reply — Android app (**Kemer Bet**) plus Windows/Linux Go poller (`kemer_tg.exe`).

Go app (`kemer_tg.exe`). Replies in **your** private chats when someone says a keyword. Uses Telegram’s official **Chat Automation** (Secretary Mode / Bot API). No Premium. Never asks for a phone, login code, or password.

## Setup

1. Create a bot with [@BotFather](https://t.me/BotFather) and enable **Secretary Mode**.
2. Copy **only** `kemer_tg.exe` if you want — first run creates `.env` and `config/rules.json` in the **same folder as the exe**.
3. Put `BOT_TOKEN=...` in that `.env` (not inside the exe — do not bake the token into the binary).
4. **Settings → Chat Automation** → add the bot → allow replies.
5. Run `kemer_tg.exe` again. Stop any other copy first.

Rebuild: `go test` then `go build -o kemer_tg.exe`

The window prints **KEMER BET**, then **Please wait until startup completes...**, then **Ready**. Close the window (X) or Ctrl+C to stop and drop the HTTP poll.

From a **second** account, DM your personal user (not the bot) with a keyword such as `hi`.

## Rules

Edit `config/rules.json`. Leave `"keywords": []` to reply to **every incoming text** in authorized private chats (still 1-minute cooldown, still inbound-only). If keywords are set, matching is unchanged: `exact`, `contains_keyword`, or `contains_phrase`. Keyword rules beat an empty-keyword catch-all. Set `"paused": true` or type `pause`.

Commands: `status`, `pause`, `resume`, `disconnect`, `help`.

## Limits (Telegram)

- One connected bot per account.
- Private chats you authorized, and only if they wrote in the last 24 hours.
- HTTP 429: wait `retry_after`, retry once.
- Same chat + same rule: one reply per minute.

## Data

- Bot token stays in `.env`.
- `config/state.json` stores connection ids, processed `update_id`s, and last-reply times — not message text.

The text in `rules.json` is still your responsibility under Telegram’s content rules.

## Android APK

Folder: `android/`. Token and rules are **not** inside the APK. First launch is a wizard (welcome, bot token, Chat Automation steps, keywords/reply). The token is saved and used for polling. Settings leaves the token box empty; paste a new one there to replace it. The gear also edits keywords, the reply, and (optionally) a **kemeragent.com session link**. Home shows the KEMER BET ASCII art. Start runs a foreground poller (same official Bot API as the exe).

### Android: kemeragent session extend

In **Settings**, you can optionally paste your full agent link (`https://kemeragent.com/a/…`). **No link — session extend does nothing.** If a link is saved, it is stored in encrypted prefs (treat it like a password). Only `https://kemeragent.com/…` URLs are accepted. Use **Remove saved session link** to turn extend off.

While **Start auto-reply** is running and a link is saved, the app loads that page in a short-lived WebView about **30 seconds after start**, then about **every 30 minutes**, and tries to tap the available minutes control and **Extend session**. Status shows on the home screen and in the notification (for example `Extend: OK` or `Extend: button not found`). Saving a new link triggers an extend on the next service start (or when the poller restarts). Session extend does **not** run when auto-reply is stopped.

If kemeragent.com changes its page layout, a future app update may be needed to adjust the click logic.

### Download APK (GitHub Actions)

Every push to `main` builds a signed debug-release APK in CI. To download it:

1. Open the repo on GitHub → **Actions**.
2. Click the latest **Build Android APK** workflow run (green check).
3. Scroll to **Artifacts** → download **KemerBet-apk** → unzip → install `KemerBet.apk` on your phone.

You can also run **Actions → Build Android APK → Run workflow** to build without pushing code.

Build locally (needs Android SDK):

```bash
cd android
gradlew.bat assembleRelease
```

That overwrites `KemerBet.apk`. Sideload: copy it to the phone → open it → allow install from this source. Open Kemer Bet, finish the wizard, then Start. Connect Chat Automation on **Telegram Desktop** — the phone Chatbots screen may ask for Premium. Do not run the exe and the APK at the same time. Keep the phone awake or ignore battery optimization for the app so Android does not kill the poller.

**Manual check (session extend):** Settings → paste kemeragent link, Save → Start → wait ~30s → confirm notification/status shows an extend attempt; send a Telegram test keyword and confirm auto-reply still works; remove the saved link and confirm no further `Extend:` lines while running.
