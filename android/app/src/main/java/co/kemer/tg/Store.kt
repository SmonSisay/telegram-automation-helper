package co.kemer.tg

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ConnUser(
    val id: Long = 0,
    val isBot: Boolean = false,
    val firstName: String = "",
    val lastName: String = "",
    val username: String = ""
)

data class StoredConn(
    val id: String,
    val userId: Long,
    val isEnabled: Boolean,
    val canReply: Boolean,
    val user: ConnUser
)

class AppState {
    val processed = mutableListOf<String>()
    val connections = mutableMapOf<String, StoredConn>()
    val lastSent = mutableMapOf<String, Long>()
}

object Store {
    private const val MAX = 500

    fun rulesFile(ctx: Context) = File(ctx.filesDir, "rules.json")
    fun stateFile(ctx: Context) = File(ctx.filesDir, "state.json")

    fun loadRules(ctx: Context): RulesDoc {
        val f = rulesFile(ctx)
        if (!f.exists()) {
            return RulesDoc(
                rules = mutableListOf(
                    Rule(
                        id = "deposit-welcome",
                        name = "Welcome / deposit",
                        keywords = listOf(),
                        response = "",
                        enabled = true
                    )
                )
            )
        }
        val o = JSONObject(f.readText())
        val rules = mutableListOf<Rule>()
        val arr = o.optJSONArray("rules") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val kws = mutableListOf<String>()
            val ka = r.optJSONArray("keywords") ?: JSONArray()
            for (j in 0 until ka.length()) kws.add(ka.getString(j))
            rules.add(
                Rule(
                    id = r.optString("id"),
                    name = r.optString("name"),
                    keywords = kws,
                    response = r.optString("response"),
                    enabled = r.optBoolean("enabled", true),
                    matchType = r.optString("matchType", "contains_keyword")
                )
            )
        }
        return RulesDoc(paused = o.optBoolean("paused"), rules = rules)
    }

    fun saveRules(ctx: Context, doc: RulesDoc) {
        val arr = JSONArray()
        for (r in doc.rules) {
            val ka = JSONArray()
            r.keywords.forEach { ka.put(it) }
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("keywords", ka)
                    .put("response", r.response)
                    .put("enabled", r.enabled)
                    .put("matchType", r.matchType)
            )
        }
        val o = JSONObject().put("paused", doc.paused).put("rules", arr)
        rulesFile(ctx).writeText(o.toString(2))
    }

    fun savePrimaryRule(ctx: Context, keywords: List<String>, response: String) {
        val doc = loadRules(ctx)
        val rule = Rule(
            id = "deposit-welcome",
            name = "Welcome / deposit",
            keywords = keywords,
            response = response,
            enabled = true,
            matchType = "contains_keyword"
        )
        if (doc.rules.isEmpty()) doc.rules.add(rule)
        else doc.rules[0] = rule
        saveRules(ctx, doc)
    }

    fun loadState(ctx: Context): AppState {
        val st = AppState()
        val f = stateFile(ctx)
        if (!f.exists()) return st
        val o = JSONObject(f.readText())
        val p = o.optJSONArray("processed") ?: JSONArray()
        for (i in 0 until p.length()) st.processed.add(p.getString(i))
        val conns = o.optJSONObject("connections") ?: JSONObject()
        conns.keys().forEach { key ->
            val c = conns.getJSONObject(key)
            val u = c.optJSONObject("user") ?: JSONObject()
            val rights = c.optJSONObject("rights") ?: JSONObject()
            st.connections[key] = StoredConn(
                id = c.optString("id"),
                userId = c.optLong("user_id"),
                isEnabled = c.optBoolean("is_enabled"),
                canReply = rights.optBoolean("can_reply"),
                user = ConnUser(
                    id = u.optLong("id"),
                    isBot = u.optBoolean("is_bot"),
                    firstName = u.optString("first_name"),
                    lastName = u.optString("last_name"),
                    username = u.optString("username")
                )
            )
        }
        val ls = o.optJSONObject("lastSent") ?: JSONObject()
        ls.keys().forEach { k -> st.lastSent[k] = ls.optLong(k) }
        return st
    }

    fun saveState(ctx: Context, st: AppState) {
        val p = JSONArray()
        st.processed.forEach { p.put(it) }
        val conns = JSONObject()
        st.connections.forEach { (k, c) ->
            conns.put(
                k,
                JSONObject()
                    .put("id", c.id)
                    .put("user_id", c.userId)
                    .put("is_enabled", c.isEnabled)
                    .put("rights", JSONObject().put("can_reply", c.canReply))
                    .put(
                        "user",
                        JSONObject()
                            .put("id", c.user.id)
                            .put("is_bot", c.user.isBot)
                            .put("first_name", c.user.firstName)
                            .put("last_name", c.user.lastName)
                            .put("username", c.user.username)
                    )
            )
        }
        val ls = JSONObject()
        st.lastSent.forEach { (k, v) -> ls.put(k, v) }
        stateFile(ctx).writeText(
            JSONObject()
                .put("processed", p)
                .put("connections", conns)
                .put("lastSent", ls)
                .toString(2)
        )
    }

    fun rememberProcessed(st: AppState, updateId: Long): Boolean {
        val id = updateId.toString()
        if (st.processed.contains(id)) return false
        st.processed.add(id)
        if (st.processed.size > MAX) {
            st.processed.subList(0, st.processed.size - MAX).clear()
        }
        return true
    }
}
