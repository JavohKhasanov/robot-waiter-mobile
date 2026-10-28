package uz.robotwaiter.screen

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView

/**
 * The robot's screen: our web app full screen, kept awake, coming back on
 * its own when the server or the network returns.
 *
 * During a delivery CarPad takes the foreground (docs/03, 7.1). Pausing the
 * WebView hides the page, and resuming it shows the page again, so the web
 * app's own visibility handling refetches state and reconnects its socket.
 */
class ScreenActivity : Activity() {
    private lateinit var shell: Shell
    private lateinit var frame: FrameLayout
    private lateinit var overlay: View
    private lateinit var overlayTitle: TextView
    private lateinit var overlayBody: TextView
    private lateinit var overlayDetail: TextView
    private lateinit var overlayRetry: TextView

    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var address: ScreenAddress? = null

    // The error of the navigation in progress, set before onPageFinished.
    private var pageError: String? = null
    private var failures = 0
    private var retryAt = 0L
    private var network: ConnectivityManager.NetworkCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shell = Shell(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_screen)
        frame = findViewById(R.id.web_frame)
        overlay = findViewById(R.id.overlay)
        overlayTitle = findViewById(R.id.overlay_title)
        overlayBody = findViewById(R.id.overlay_body)
        overlayDetail = findViewById(R.id.overlay_detail)
        overlayRetry = findViewById(R.id.overlay_retry)
        findViewById<View>(R.id.retry_now).setOnClickListener { retryNow() }
        findViewById<View>(R.id.open_settings).setOnClickListener { openSettings() }
        findViewById<ShellLayout>(R.id.root).onSecretTaps = { openSettings() }

        WebView.setWebContentsDebuggingEnabled(applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        watchNetwork()
        if (savedInstanceState == null && shell.address == null) openSettings()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        web?.onResume()
        val a = shell.address
        when {
            a == null -> {
                address = null
                show(R.string.not_configured_title, R.string.not_configured_body, null, retry = false)
            }
            a != address -> {
                address = a
                failures = 0
                load()
            }
            pageError != null -> retryNow()
        }
    }

    override fun onPause() {
        main.removeCallbacks(tick)
        web?.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Deprecated("Guests must not leave the screen")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() {
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        network?.let { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        web?.destroy()
        super.onDestroy()
    }

    private fun load() {
        val a = address ?: return
        val w = web ?: createWeb() ?: return fail(getString(R.string.webview_missing))
        pageError = null
        overlayRetry.setText(R.string.offline_connecting)
        w.loadUrl(a.toString())
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWeb(): WebView? {
        // Throws while the system WebView is missing or being updated.
        val w = try {
            WebView(this)
        } catch (e: Exception) {
            Log.e(TAG, "no WebView", e)
            return null
        }
        w.setBackgroundColor(getColor(R.color.night))
        with(w.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            // The layout is made for the robot's screen; the system font size must not change it.
            textZoom = 100
            userAgentString = "$userAgentString RobotWaiterShell/${packageManager.getPackageInfo(packageName, 0).versionName}"
        }
        w.webViewClient = Client()
        frame.addView(w, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        web = w
        return w
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            val allowed = address?.allows(url) == true
            if (!allowed) Log.w(TAG, "blocked navigation to $url")
            return !allowed
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            pageError = null
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) pageError = error.description?.toString() ?: "error ${error.errorCode}"
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame && response.statusCode >= 500) pageError = "HTTP ${response.statusCode}"
        }

        override fun onPageFinished(view: WebView, url: String) {
            val err = pageError
            if (err != null) {
                fail(err)
            } else {
                failures = 0
                main.removeCallbacks(tick)
                overlay.visibility = View.GONE
            }
        }

        // A crashed or killed renderer takes the page with it; build a new one.
        // Android calls this only from API 26 on.
        @SuppressLint("NewApi")
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Log.e(TAG, "renderer gone, crashed=${detail.didCrash()}")
            frame.removeView(view)
            view.destroy()
            if (web === view) web = null
            main.post { load() }
            return true
        }
    }

    private fun fail(reason: String) {
        failures++
        retryAt = SystemClock.elapsedRealtime() + BACKOFF_MS[minOf(failures, BACKOFF_MS.size) - 1]
        pageError = reason
        show(R.string.offline_title, R.string.offline_body, "$reason\n$address", retry = true)
        main.removeCallbacks(tick)
        main.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val left = retryAt - SystemClock.elapsedRealtime()
            if (left <= 0) return retryNow()
            overlayRetry.text = getString(R.string.offline_retry_in, ((left + 999) / 1000).toInt())
            main.postDelayed(this, 1_000)
        }
    }

    private fun retryNow() {
        main.removeCallbacks(tick)
        if (address != null) load()
    }

    private fun show(title: Int, body: Int, detail: String?, retry: Boolean) {
        overlayTitle.setText(title)
        overlayBody.setText(body)
        overlayDetail.text = detail
        overlayDetail.visibility = if (detail == null) View.GONE else View.VISIBLE
        overlayRetry.visibility = if (retry) View.VISIBLE else View.GONE
        findViewById<View>(R.id.retry_now).visibility = overlayRetry.visibility
        overlay.visibility = View.VISIBLE
    }

    private fun watchNetwork() {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) {
                main.post { if (pageError != null && overlay.visibility == View.VISIBLE) retryNow() }
            }
        }
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(cb) }
            .onSuccess { network = cb }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private companion object {
        const val TAG = "RobotScreen"
        val BACKOFF_MS = longArrayOf(2_000, 4_000, 8_000, 15_000, 30_000)
    }
}
