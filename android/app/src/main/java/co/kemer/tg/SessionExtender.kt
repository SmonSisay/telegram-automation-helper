package co.kemer.tg

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object SessionExtender {
    private const val TIMEOUT_MS = 90_000L
    private const val HYDRATE_MS = 2_000L
    private const val BETWEEN_STEPS_MS = 1_500L

    private val inFlight = AtomicBoolean(false)

    /**
     * Opens [url] in a short-lived WebView and clicks kemeragent “minutes” + “Extend session” controls.
     * Safe to call from a background thread; blocks until finished or [TIMEOUT_MS].
     */
    fun runBlocking(ctx: Context, url: String): String {
        if (!Prefs.isValidSessionExtendUrl(url)) {
            return "Extend: invalid link"
        }
        if (!inFlight.compareAndSet(false, true)) {
            return "Extend: already running"
        }
        try {
            val latch = CountDownLatch(1)
            var outcome = "Extend: timeout"
            val app = ctx.applicationContext
            val main = Handler(Looper.getMainLooper())
            main.post {
                var webView: WebView? = null
                var finished = false
                fun finish(msg: String) {
                    if (finished) return
                    finished = true
                    outcome = msg
                    try {
                        webView?.stopLoading()
                        webView?.destroy()
                    } catch (_: Exception) {
                    }
                    webView = null
                    latch.countDown()
                }
                main.postDelayed({ finish(outcome) }, TIMEOUT_MS)
                try {
                    webView = WebView(app).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            private var pageReady = false

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                if (pageReady || view == null) return
                                pageReady = true
                                view.postDelayed({ runClickSequence(view, ::finish) }, HYDRATE_MS)
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onReceivedError(
                                view: WebView?,
                                errorCode: Int,
                                description: String?,
                                failingUrl: String?
                            ) {
                                finish("Extend: network error")
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    finish("Extend: network error")
                                }
                            }
                        }
                    }
                    webView?.loadUrl(url.trim())
                } catch (e: Exception) {
                    finish("Extend: ${e.message ?: "WebView error"}")
                }
            }
            latch.await(TIMEOUT_MS + 5_000L, TimeUnit.MILLISECONDS)
            return outcome
        } finally {
            inFlight.set(false)
        }
    }

    private fun runClickSequence(view: WebView, finish: (String) -> Unit) {
        view.evaluateJavascript(JS_PICK_MINUTES) { minResult ->
            val min = minResult?.trim('"') ?: ""
            val delay = if (min.startsWith("clicked_min")) BETWEEN_STEPS_MS else 0L
            view.postDelayed({
                view.evaluateJavascript(JS_EXTEND_SESSION) { extResult ->
                    val ext = extResult?.trim('"') ?: ""
                    when {
                        ext.startsWith("clicked_extend") -> finish("Extend: OK")
                        min.startsWith("clicked_min") && ext == "not_found" ->
                            finish("Extend: minutes chosen, confirm button not found")
                        ext == "not_found" && min == "not_found" ->
                            finish("Extend: button not found")
                        else -> finish("Extend: inconclusive")
                    }
                }
            }, delay)
        }
    }

    private const val JS_CLICKABLES = """
        function textOf(el) {
          return ((el.innerText || el.textContent || el.value || '') + '').trim().toLowerCase();
        }
        function clickables() {
          return Array.from(document.querySelectorAll(
            'button, a, [role="button"], input[type="submit"], input[type="button"]'
          ));
        }
    """

    private const val JS_PICK_MINUTES = """
        (function() {
          $JS_CLICKABLES
          var els = clickables();
          for (var i = 0; i < els.length; i++) {
            var t = textOf(els[i]);
            if (!t) continue;
            if ((t.indexOf('min') >= 0 && t.indexOf('available') >= 0) || /\d+\s*min/.test(t)) {
              els[i].click();
              return 'clicked_min:' + t.substring(0, 48);
            }
          }
          return 'not_found';
        })();
    """

    private const val JS_EXTEND_SESSION = """
        (function() {
          $JS_CLICKABLES
          var els = clickables();
          for (var i = 0; i < els.length; i++) {
            var t = textOf(els[i]);
            if (!t) continue;
            if (t.indexOf('extend') >= 0) {
              els[i].click();
              return 'clicked_extend:' + t.substring(0, 48);
            }
          }
          return 'not_found';
        })();
    """
}