package co.kemer.tg

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import java.text.DateFormat
import java.util.Date
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import co.kemer.tg.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        val storedToken = Prefs.token(this)
        b.tokenInput.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        b.tokenInput.setText("")
        b.tokenInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (storedToken.isNotEmpty() && count > 1 && s?.toString()?.trim() == storedToken) {
                    b.tokenInput.post {
                        if (b.tokenInput.text.toString().trim() == storedToken) b.tokenInput.text?.clear()
                    }
                }
            }
        })

        val storedLink = Prefs.sessionExtendUrl(this)
        b.sessionLinkInput.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        b.sessionLinkInput.setText("")
        if (storedLink.isNotEmpty()) {
            b.sessionLinkInput.hint = getString(R.string.session_link_saved_hint)
            b.clearSessionLinkBtn.visibility = View.VISIBLE
        }
        b.sessionLinkInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (storedLink.isNotEmpty() && count > 1 && s?.toString()?.trim() == storedLink) {
                    b.sessionLinkInput.post {
                        if (b.sessionLinkInput.text.toString().trim() == storedLink) {
                            b.sessionLinkInput.text?.clear()
                        }
                    }
                }
            }
        })
        b.clearSessionLinkBtn.setOnClickListener {
            Prefs.clearSessionExtend(this)
            b.sessionLinkInput.text?.clear()
            b.sessionLinkInput.hint = getString(R.string.session_link_hint)
            b.clearSessionLinkBtn.visibility = View.GONE
            refreshLastExtend(b)
            Toast.makeText(this, "Session link removed", Toast.LENGTH_SHORT).show()
        }
        refreshLastExtend(b)

        val r = Store.loadRules(this).rules.firstOrNull()
        if (r != null) {
            b.keywordsInput.setText(r.keywords.joinToString(", "))
            b.responseInput.setText(r.response)
        }
        b.saveBtn.setOnClickListener {
            val typed = b.tokenInput.text.toString().trim()
            val token = typed.ifBlank { Prefs.token(this) }
            if (token.isBlank()) {
                Toast.makeText(this, "Put your BOT TOKEN here", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (typed.isNotBlank()) Prefs.setToken(this, typed)

            val typedLink = b.sessionLinkInput.text.toString().trim()
            if (typedLink.isNotBlank()) {
                if (!Prefs.isValidSessionExtendUrl(typedLink)) {
                    Toast.makeText(this, R.string.session_link_invalid, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                Prefs.setSessionExtendUrl(this, typedLink)
                Prefs.requestSessionExtendOnStart(this)
            }

            val resp = b.responseInput.text.toString()
            if (resp.isBlank()) {
                Toast.makeText(this, "Put a response message", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val kws = b.keywordsInput.text.toString().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            Store.savePrimaryRule(this, kws, resp)
            if (AutoReplyService.isRunning) {
                startService(Intent(this, AutoReplyService::class.java).setAction(AutoReplyService.RESTART))
            }
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun refreshLastExtend(b: ActivitySettingsBinding) {
        if (!Prefs.sessionExtendActive(this) && Prefs.sessionExtendUrl(this).isBlank()) {
            b.sessionExtendLastView.setText(R.string.session_extend_last_never)
            return
        }
        val at = Prefs.sessionExtendLastAt(this)
        if (at <= 0L) {
            b.sessionExtendLastView.setText(R.string.session_extend_last_never)
            return
        }
        val whenStr = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))
        val msg = Prefs.sessionExtendLastMsg(this).ifBlank { "—" }
        b.sessionExtendLastView.text = getString(R.string.session_extend_last, whenStr, msg)
    }
}