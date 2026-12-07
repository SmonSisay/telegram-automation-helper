package co.kemer.tg

import android.content.Context

object Handler {
    private const val COOLDOWN_MS = 60_000L

    fun canReply(c: StoredConn) = c.isEnabled && c.canReply

    fun summarize(c: StoredConn): String {
        var name = (c.user.firstName + " " + c.user.lastName).trim()
        if (name.isEmpty()) name = c.user.username
        if (name.isEmpty()) name = c.user.id.toString()
        val reply = if (canReply(c)) "can_reply" else "no_reply"
        val on = if (c.isEnabled) "enabled" else "disabled"
        return "$name ($on, $reply)"
    }

    fun storeConn(st: AppState, c: TgBusinessConnection) {
        st.connections[c.id] = StoredConn(
            id = c.id,
            userId = c.user.id,
            isEnabled = c.isEnabled,
            canReply = c.canReply,
            user = ConnUser(c.user.id, c.user.isBot, c.user.firstName, c.user.lastName, c.user.username)
        )
    }

    fun handle(ctx: Context, api: TelegramApi, st: AppState, u: TgUpdate, log: (String) -> Unit) {
        if (!Store.rememberProcessed(st, u.updateId)) {
            Store.saveState(ctx, st)
            return
        }
        if (u.connection != null) {
            storeConn(st, u.connection)
            Store.saveState(ctx, st)
            log("Connection: ${summarize(st.connections[u.connection.id]!!)}")
            return
        }
        val msg = u.businessMessage
        if (msg == null) {
            Store.saveState(ctx, st)
            return
        }
        val doc = Store.loadRules(ctx)
        if (doc.paused || msg.businessConnectionId.isEmpty() || msg.text.isEmpty()) {
            Store.saveState(ctx, st)
            return
        }
        if (msg.chat.type.isNotEmpty() && msg.chat.type != "private") {
            Store.saveState(ctx, st)
            return
        }
        val conn = st.connections[msg.businessConnectionId] ?: run {
            val got = api.getBusinessConnection(msg.businessConnectionId)
            storeConn(st, got)
            st.connections[msg.businessConnectionId]!!
        }
        if (!canReply(conn)) {
            Store.saveState(ctx, st)
            return
        }
        if (msg.from != null && (msg.from.id == conn.userId || msg.from.isBot)) {
            Store.saveState(ctx, st)
            return
        }
        val rule = Matcher.pickRule(doc.rules, msg.text)
        if (rule == null) {
            Store.saveState(ctx, st)
            return
        }
        val chatId = msg.from?.id ?: msg.chat.id
        val key = "$chatId:${rule.id}"
        val prev = st.lastSent[key] ?: 0
        if (System.currentTimeMillis() - prev < COOLDOWN_MS) {
            Store.saveState(ctx, st)
            return
        }
        st.lastSent[key] = System.currentTimeMillis()
        try {
            api.sendMessage(msg.businessConnectionId, chatId, rule.response)
            log("Replied with rule ${rule.id}")
        } catch (e: Exception) {
            log("sendMessage failed: ${e.message}")
        }
        Store.saveState(ctx, st)
    }
}
