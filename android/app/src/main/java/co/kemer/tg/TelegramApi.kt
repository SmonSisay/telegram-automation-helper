package co.kemer.tg

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class ApiException(message: String, val retryAfter: Int = 0) : Exception(message)

data class TgUser(val id: Long, val isBot: Boolean, val firstName: String, val lastName: String, val username: String)

data class TgChat(val id: Long, val type: String)

data class TgMessage(
    val messageId: Long,
    val from: TgUser?,
    val chat: TgChat,
    val text: String,
    val businessConnectionId: String
)

data class TgBusinessConnection(
    val id: String,
    val user: TgUser,
    val isEnabled: Boolean,
    val canReply: Boolean
)

data class TgUpdate(
    val updateId: Long,
    val connection: TgBusinessConnection?,
    val businessMessage: TgMessage?
)

class TelegramApi(private val token: String) {
    @Volatile
    var cancelled = false

    @Volatile
    private var conn: HttpURLConnection? = null

    fun cancel() {
        cancelled = true
        try {
            conn?.disconnect()
        } catch (_: Exception) {
        }
    }

    fun getUpdates(offset: Long): List<TgUpdate> {
        val body = JSONObject()
            .put("offset", offset)
            .put("timeout", 25)
            .put("allowed_updates", JSONArray().put("business_connection").put("business_message"))
        val result = call("getUpdates", body)
        val arr = result as JSONArray
        val out = mutableListOf<TgUpdate>()
        for (i in 0 until arr.length()) {
            val u = arr.getJSONObject(i)
            out.add(
                TgUpdate(
                    updateId = u.getLong("update_id"),
                    connection = u.optJSONObject("business_connection")?.let { parseConn(it) },
                    businessMessage = u.optJSONObject("business_message")?.let { parseMsg(it) }
                )
            )
        }
        return out
    }

    fun sendMessage(connectionId: String, chatId: Long, text: String) {
        call(
            "sendMessage",
            JSONObject()
                .put("business_connection_id", connectionId)
                .put("chat_id", chatId)
                .put("text", text)
                .put("parse_mode", "Markdown")
        )
    }

    fun getBusinessConnection(id: String): TgBusinessConnection {
        val raw = call("getBusinessConnection", JSONObject().put("business_connection_id", id))
        return parseConn(raw as JSONObject)
    }

    fun getMe(): TgUser {
        val raw = call("getMe", JSONObject())
        return parseUser(raw as JSONObject)
    }

    fun deleteWebhook() {
        call("deleteWebhook", JSONObject().put("drop_pending_updates", true))
    }

    private fun parseUser(o: JSONObject) = TgUser(
        id = o.optLong("id"),
        isBot = o.optBoolean("is_bot"),
        firstName = o.optString("first_name"),
        lastName = o.optString("last_name"),
        username = o.optString("username")
    )

    private fun parseConn(o: JSONObject): TgBusinessConnection {
        val rights = o.optJSONObject("rights") ?: JSONObject()
        return TgBusinessConnection(
            id = o.optString("id"),
            user = parseUser(o.optJSONObject("user") ?: JSONObject()),
            isEnabled = o.optBoolean("is_enabled"),
            canReply = rights.optBoolean("can_reply")
        )
    }

    private fun parseMsg(o: JSONObject): TgMessage {
        val chat = o.optJSONObject("chat") ?: JSONObject()
        val from = o.optJSONObject("from")
        return TgMessage(
            messageId = o.optLong("message_id"),
            from = from?.let { parseUser(it) },
            chat = TgChat(chat.optLong("id"), chat.optString("type")),
            text = o.optString("text"),
            businessConnectionId = o.optString("business_connection_id")
        )
    }

    private fun call(method: String, body: JSONObject): Any {
        if (cancelled) throw ApiException("cancelled")
        return doCall(method, body)
    }

    private fun doCall(method: String, body: JSONObject): Any {
        if (cancelled) throw ApiException("cancelled")
        val url = URL("https://api.telegram.org/bot$token/$method")
        val c = url.openConnection() as HttpURLConnection
        conn = c
        try {
            c.connectTimeout = 15000
            c.readTimeout = 40000
            c.requestMethod = "POST"
            c.setRequestProperty("Content-Type", "application/json")
            c.doOutput = true
            OutputStreamWriter(c.outputStream, StandardCharsets.UTF_8).use { it.write(body.toString()) }
            if (cancelled) throw ApiException("cancelled")
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.readText() ?: ""
            if (cancelled) throw ApiException("cancelled")
            if (text.isBlank()) {
                throw ApiException(if (code == 429) "Too Many Requests" else "Telegram error", if (code == 429) 5 else 0)
            }
            val env = JSONObject(text)
            if (!env.optBoolean("ok")) {
                val params = env.optJSONObject("parameters")
                val retry = when {
                    params != null && params.has("retry_after") -> params.optInt("retry_after")
                    code == 429 -> 5
                    else -> 0
                }
                throw ApiException(env.optString("description", "Telegram error"), retry)
            }
            return env.get("result")
        } finally {
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
            if (conn === c) conn = null
        }
    }
}
