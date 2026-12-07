package co.kemer.tg

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import co.kemer.tg.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var step = 0

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            binding.home.statusView.text = intent?.getStringExtra(AutoReplyService.EXTRA_STATUS)
                ?: AutoReplyService.lastStatus
            refreshToggle()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (Prefs.setupDone(this) && Prefs.token(this).isNotBlank()) showHome()
        else showWizard(0)

        binding.wizard.nextBtn.setOnClickListener { onNext() }
        binding.wizard.backBtn.setOnClickListener {
            if (step > 0) showWizard(step - 1)
        }
        binding.home.settingsBtn.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.home.toggleBtn.setOnClickListener { toggleService() }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            statusReceiver,
            IntentFilter(AutoReplyService.ACTION_STATUS),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (Prefs.setupDone(this)) {
            binding.home.statusView.text = AutoReplyService.lastStatus.ifBlank { "Stopped." }
            refreshToggle()
        }
    }

    override fun onStop() {
        unregisterReceiver(statusReceiver)
        super.onStop()
    }

    private fun showWizard(s: Int) {
        step = s
        binding.wizard.root.visibility = View.VISIBLE
        binding.home.root.visibility = View.GONE
        val w = binding.wizard
        w.tokenInput.visibility = View.GONE
        w.keywordsInput.visibility = View.GONE
        w.responseInput.visibility = View.GONE
        w.backBtn.visibility = if (s == 0) View.INVISIBLE else View.VISIBLE
        w.nextBtn.text = getString(R.string.next)
        when (s) {
            0 -> {
                w.wizardTitle.text = getString(R.string.welcome_title)
                w.wizardBody.text = getString(R.string.welcome_body)
            }
            1 -> {
                w.wizardTitle.text = getString(R.string.token_title)
                w.wizardBody.text = getString(R.string.token_help)
                w.tokenInput.visibility = View.VISIBLE
            }
            2 -> {
                w.wizardTitle.text = getString(R.string.connect_title)
                w.wizardBody.text = getString(R.string.connect_body)
            }
            3 -> {
                w.wizardTitle.text = getString(R.string.rules_title)
                w.wizardBody.text = "Leave keywords empty to answer every inbound private text. One-minute cooldown still applies."
                w.keywordsInput.visibility = View.VISIBLE
                w.responseInput.visibility = View.VISIBLE
                w.nextBtn.text = getString(R.string.save)
                val doc = Store.loadRules(this)
                val r = doc.rules.firstOrNull()
                if (r != null) {
                    w.keywordsInput.setText(r.keywords.joinToString(", "))
                    w.responseInput.setText(r.response)
                }
            }
        }
    }

    private fun onNext() {
        when (step) {
            0 -> showWizard(1)
            1 -> {
                val typed = binding.wizard.tokenInput.text.toString().trim()
                val token = typed.ifBlank { Prefs.token(this) }
                if (token.isBlank()) {
                    Toast.makeText(this, "Put your BOT TOKEN here", Toast.LENGTH_SHORT).show()
                    return
                }
                if (typed.isNotBlank()) Prefs.setToken(this, typed)
                binding.wizard.tokenInput.text?.clear()
                showWizard(2)
            }
            2 -> showWizard(3)
            3 -> {
                val kws = binding.wizard.keywordsInput.text.toString()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val resp = binding.wizard.responseInput.text.toString()
                if (resp.isBlank()) {
                    Toast.makeText(this, "Put a response message", Toast.LENGTH_SHORT).show()
                    return
                }
                Store.savePrimaryRule(this, kws, resp)
                Prefs.setSetupDone(this, true)
                showHome()
            }
        }
    }

    private fun showHome() {
        binding.wizard.root.visibility = View.GONE
        binding.home.root.visibility = View.VISIBLE
        binding.home.asciiView.text = getString(R.string.ascii_banner)
        binding.home.statusView.text = AutoReplyService.lastStatus.ifBlank { "Ready. Tap Start after Chat Automation is connected on Telegram Desktop." }
        refreshToggle()
    }

    private fun refreshToggle() {
        binding.home.toggleBtn.text =
            if (AutoReplyService.isRunning) getString(R.string.stop) else getString(R.string.start)
    }

    private fun toggleService() {
        if (AutoReplyService.isRunning) {
            startService(Intent(this, AutoReplyService::class.java).setAction(AutoReplyService.STOP))
            binding.home.statusView.text = "Stopping…"
            refreshToggle()
            return
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        ContextCompat.startForegroundService(this, Intent(this, AutoReplyService::class.java))
        refreshToggle()
    }
}
