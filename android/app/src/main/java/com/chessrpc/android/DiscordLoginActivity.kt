package com.chessrpc.android

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar

class DiscordLoginActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TOKEN = "captured_token"
    }

    private lateinit var webView: WebView
    @Volatile private var captured = false

    private val extractorJs = """
        (function() {
          if (window.__chessRpcHooked) return;
          window.__chessRpcHooked = true;

          function reportToken(raw) {
            if (!raw) return;
            var clean = String(raw).replace(/^"|"$/g, '').trim();
            if (clean.length > 20 && clean.indexOf('Bot ') !== 0) {
              try { AndroidBridge.onTokenCaptured(clean); } catch (e) {}
            }
          }

          var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
          XMLHttpRequest.prototype.setRequestHeader = function(name, value) {
            if (name && String(name).toLowerCase() === 'authorization') {
              reportToken(value);
            }
            return origSetHeader.apply(this, arguments);
          };

          if (window.fetch) {
            var origFetch = window.fetch;
            window.fetch = function(input, init) {
              try {
                if (init && init.headers) {
                  var h = init.headers;
                  if (typeof h.get === 'function') {
                    reportToken(h.get('Authorization') || h.get('authorization'));
                  } else if (h.Authorization || h.authorization) {
                    reportToken(h.Authorization || h.authorization);
                  }
                }
              } catch (e) {}
              return origFetch.apply(this, arguments);
            };
          }

          setInterval(function() {
            try {
              if (location.pathname.indexOf('/login') === 0) return;
              var f = document.createElement('iframe');
              f.style.display = 'none';
              document.body.appendChild(f);
              var t = f.contentWindow && f.contentWindow.localStorage && f.contentWindow.localStorage.getItem('token');
              f.remove();
              reportToken(t);
            } catch (e) {}
          }, 800);
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }

        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.login_web_title)
            setNavigationIcon(android.R.drawable.ic_menu_close_clear_cancel)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar)

        webView = WebView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        root.addView(webView)
        setContentView(root)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = userAgentString.replace("; wv", "")
        }

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onTokenCaptured(token: String) {
                if (captured) return
                val clean = token.trim().removeSurrounding("\"")
                if (clean.length < 20) return
                captured = true
                runOnUiThread {
                    val data = Intent().putExtra(EXTRA_TOKEN, clean)
                    setResult(RESULT_OK, data)
                    finish()
                }
            }
        }, "AndroidBridge")

        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view?.evaluateJavascript(extractorJs, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(extractorJs, null)
            }
        }

        webView.loadUrl("https://discord.com/login")
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
