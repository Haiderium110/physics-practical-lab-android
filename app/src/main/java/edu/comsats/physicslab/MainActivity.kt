package edu.comsats.physicslab

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private var bridgeInstalledViaDocumentStart = false

    private val appOrigin = "https://appassets.androidplatform.net"
    private val entryUrl = "$appOrigin/assets/index.html"

    private val lightBg = Color.parseColor("#F3F5F8")
    private val darkBg = Color.parseColor("#0E131A")

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggable) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(if (isSystemDarkMode()) darkBg else lightBg)
        }

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            overScrollMode = WebView.OVER_SCROLL_NEVER
        }

        rootContainer.addView(webView)
        setContentView(rootContainer)

        // Apply status bar, navigation bar, cutout, and IME insets so the web app's
        // sticky header and bottom controls never overlap system UI.
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            windowInsets
        }

        applySystemBarTheme(isSystemDarkMode())

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        configureWebView(assetLoader, isDebuggable)
        setupBackNavigation()

        if (savedInstanceState == null) {
            webView.loadUrl(entryUrl)
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(assetLoader: WebViewAssetLoader, isDebuggable: Boolean) {
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
            javaScriptCanOpenWindowsAutomatically = false
        }

        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                BRIDGE_JS,
                setOf(appOrigin)
            )
            bridgeInstalledViaDocumentStart = true
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                // Keep bundled app URLs inside WebView; open external links in the system browser.
                if (url.host == "appassets.androidplatform.net") {
                    return false
                }
                val scheme = url.scheme?.lowercase()
                if (scheme == "http" || scheme == "https" || scheme == "mailto") {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, url))
                    }
                    return true
                }
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                if (!bridgeInstalledViaDocumentStart && url.startsWith(appOrigin)) {
                    view.evaluateJavascript(BRIDGE_JS, null)
                }
                view.evaluateJavascript(SYNC_THEME_JS, null)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                if (isDebuggable) {
                    val tag = "PhysicsLabWebView"
                    val msg = "${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})"
                    when (consoleMessage.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> Log.e(tag, msg)
                        ConsoleMessage.MessageLevel.WARNING -> Log.w(tag, msg)
                        else -> Log.d(tag, msg)
                    }
                }
                return true
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Close the in-page experiments drawer dialog before navigating back or exiting.
                webView.evaluateJavascript(
                    "(function(){var d=document.getElementById('drawer');if(d&&d.open){d.close();return true;}return false;})()"
                ) { result ->
                    if (result == "true") return@evaluateJavascript
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
    }

    private fun isSystemDarkMode(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun applySystemBarTheme(isDark: Boolean) {
        rootContainer.setBackgroundColor(if (isDark) darkBg else lightBg)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        webView.evaluateJavascript(SYNC_THEME_JS, null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        webView.stopLoading()
        rootContainer.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    private inner class AndroidBridge {

        @JavascriptInterface
        fun onThemeChanged(isDark: Boolean) {
            runOnUiThread {
                applySystemBarTheme(isDark)
            }
        }

        @JavascriptInterface
        fun printPage() {
            runOnUiThread {
                val printManager = getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    ?: return@runOnUiThread
                val jobName = "Physics_Practical_Lab_Report"
                val adapter = webView.createPrintDocumentAdapter(jobName)
                printManager.print(
                    jobName,
                    adapter,
                    PrintAttributes.Builder().build()
                )
            }
        }

        @JavascriptInterface
        fun copyText(text: String) {
            runOnUiThread {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Physics Practical Lab", text))
            }
        }

        @JavascriptInterface
        fun saveFile(rawFilename: String, content: String, rawMimeType: String) {
            val safeName = sanitizeFilename(rawFilename)
            val mimeType = if (rawMimeType.isBlank()) "text/csv" else rawMimeType.substringBefore(';').trim()
            val bytes = content.toByteArray(Charsets.UTF_8)

            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = contentResolver
                    val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create MediaStore entry")
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("Could not open output stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS
                    )
                    if (!downloadsDir.exists()) downloadsDir.mkdirs()
                    val target = uniqueFile(downloadsDir, safeName)
                    FileOutputStream(target).use { it.write(bytes) }
                }
            }.onSuccess {
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "Saved $safeName to Downloads",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.onFailure { err ->
                Log.e("PhysicsLabWebView", "Failed to save file $safeName", err)
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "Could not save $safeName",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        private fun sanitizeFilename(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.')
            return cleaned.ifEmpty { "physics_lab_export.csv" }
        }

        private fun uniqueFile(dir: File, name: String): File {
            var candidate = File(dir, name)
            if (!candidate.exists()) return candidate
            val dot = name.lastIndexOf('.')
            val stem = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            var i = 1
            while (candidate.exists()) {
                candidate = File(dir, "${stem}_$i$ext")
                i++
            }
            return candidate
        }
    }

    companion object {
        private const val SYNC_THEME_JS = """
            (function() {
              try {
                var meta = document.querySelector('meta[name="color-scheme"]');
                var c = meta ? meta.content : 'light dark';
                var isDark = (c === 'dark') || (c !== 'light' && window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
                if (window.AndroidBridge && window.AndroidBridge.onThemeChanged) {
                  window.AndroidBridge.onThemeChanged(!!isDark);
                }
              } catch (_) {}
            })();
        """

        // Injected at document start (or onPageFinished fallback) so printing,
        // CSV blob exports, clipboard fallback, and system bar theming all work natively.
        private const val BRIDGE_JS = """
            (function() {
              if (window.__pplAndroidBridgeInstalled) return;
              window.__pplAndroidBridgeInstalled = true;

              // Native print integration
              window.print = function() {
                if (window.AndroidBridge && window.AndroidBridge.printPage) {
                  window.AndroidBridge.printPage();
                }
              };

              // Intercept blob: URL downloads so exportCSV saves directly to Downloads
              var blobs = new Map();
              var origCreate = URL.createObjectURL.bind(URL);
              var origRevoke = URL.revokeObjectURL.bind(URL);
              URL.createObjectURL = function(obj) {
                var u = origCreate(obj);
                if (obj instanceof Blob) blobs.set(u, obj);
                return u;
              };
              URL.revokeObjectURL = function(u) {
                setTimeout(function() { blobs.delete(u); }, 3000);
                return origRevoke(u);
              };
              var origClick = HTMLAnchorElement.prototype.click;
              HTMLAnchorElement.prototype.click = function() {
                if (this.hasAttribute('download') && this.href && this.href.indexOf('blob:') === 0) {
                  var filename = this.getAttribute('download') || 'export.csv';
                  var blob = blobs.get(this.href);
                  if (blob && window.AndroidBridge && window.AndroidBridge.saveFile) {
                    var mime = blob.type || 'text/csv';
                    blob.text().then(function(text) {
                      window.AndroidBridge.saveFile(filename, text, mime);
                    });
                    return;
                  }
                }
                return origClick.apply(this, arguments);
              };

              // Keep Android status & navigation bars synced with the page's color-scheme meta
              function syncTheme() {
                try {
                  var meta = document.querySelector('meta[name="color-scheme"]');
                  var c = meta ? meta.content : 'light dark';
                  var isDark = (c === 'dark') || (c !== 'light' && window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
                  if (window.AndroidBridge && window.AndroidBridge.onThemeChanged) {
                    window.AndroidBridge.onThemeChanged(!!isDark);
                  }
                } catch (_) {}
              }

              function watchMeta() {
                var meta = document.querySelector('meta[name="color-scheme"]');
                if (meta && window.MutationObserver) {
                  new MutationObserver(syncTheme).observe(meta, { attributes: true, attributeFilter: ['content'] });
                }
                if (window.matchMedia) {
                  var mq = window.matchMedia('(prefers-color-scheme: dark)');
                  if (mq.addEventListener) mq.addEventListener('change', syncTheme);
                }
                syncTheme();
              }

              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', watchMeta, { once: true });
              } else {
                watchMeta();
              }
            })();
        """
    }
}
