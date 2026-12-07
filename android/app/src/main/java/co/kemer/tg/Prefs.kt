package co.kemer.tg

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object Prefs {
    private const val NAME = "kemer_secure"
    const val TOKEN = "bot_token"
    const val SETUP = "setup_done"
    private const val SESSION_EXTEND_URL = "session_extend_url"
    private const val SESSION_EXTEND_LAST_AT = "session_extend_last_at"
    private const val SESSION_EXTEND_LAST_MSG = "session_extend_last_msg"

    fun prefs(ctx: Context): SharedPreferences {
        val master = MasterKey.Builder(ctx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            ctx,
            NAME,
            master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun token(ctx: Context): String = prefs(ctx).getString(TOKEN, "") ?: ""

    fun setToken(ctx: Context, value: String) {
        prefs(ctx).edit().putString(TOKEN, value.trim()).apply()
    }

    fun setupDone(ctx: Context): Boolean = prefs(ctx).getBoolean(SETUP, false)

    fun setSetupDone(ctx: Context, done: Boolean) {
        prefs(ctx).edit().putBoolean(SETUP, done).apply()
    }

    fun sessionExtendUrl(ctx: Context): String =
        prefs(ctx).getString(SESSION_EXTEND_URL, "") ?: ""

    fun setSessionExtendUrl(ctx: Context, value: String) {
        prefs(ctx).edit().putString(SESSION_EXTEND_URL, value.trim()).apply()
    }

    fun sessionExtendActive(ctx: Context): Boolean =
        sessionExtendUrl(ctx).isNotBlank() && isValidSessionExtendUrl(sessionExtendUrl(ctx))

    fun clearSessionExtend(ctx: Context) {
        prefs(ctx).edit()
            .remove(SESSION_EXTEND_URL)
            .remove(SESSION_EXTEND_LAST_AT)
            .remove(SESSION_EXTEND_LAST_MSG)
            .apply()
    }

    fun sessionExtendLastAt(ctx: Context): Long =
        prefs(ctx).getLong(SESSION_EXTEND_LAST_AT, 0L)

    fun setSessionExtendResult(ctx: Context, atMs: Long, message: String) {
        prefs(ctx).edit()
            .putLong(SESSION_EXTEND_LAST_AT, atMs)
            .putString(SESSION_EXTEND_LAST_MSG, message)
            .apply()
    }

    fun sessionExtendLastMsg(ctx: Context): String =
        prefs(ctx).getString(SESSION_EXTEND_LAST_MSG, "") ?: ""

    /** Persists a one-shot extend after settings save; cleared when consumed. */
    fun consumeSessionExtendOnStart(ctx: Context): Boolean {
        val key = "session_extend_on_start"
        val p = prefs(ctx)
        if (!p.getBoolean(key, false)) return false
        p.edit().putBoolean(key, false).apply()
        return true
    }

    fun requestSessionExtendOnStart(ctx: Context) {
        prefs(ctx).edit().putBoolean("session_extend_on_start", true).apply()
    }

    fun isValidSessionExtendUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val uri = Uri.parse(trimmed)
        if (uri.scheme?.lowercase() != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "kemeragent.com" || host.endsWith(".kemeragent.com")
    }
}
