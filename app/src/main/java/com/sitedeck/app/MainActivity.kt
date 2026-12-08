package com.sitedeck.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.concurrent.thread

/**
 * Dilavar Movies — streaming-style launcher.
 * HOME: app-tile grid of sites. Opening a tile goes straight to FULLSCREEN browsing;
 * Back returns to the grid. Optional cloud sync keeps phone and TV site lists equal.
 */
class MainActivity : AppCompatActivity() {

    private var webView: WebView? = null
    private var homeRoot: View? = null
    private var webContainer: FrameLayout? = null
    private var cardsGrid: RecyclerView? = null
    private var btnManage: Button? = null
    private var btnUa: Button? = null
    private var btnLock: Button? = null
    private var btnAds: Button? = null
    private var badge: TextView? = null
    private var fullscreenContainer: FrameLayout? = null
    private var cursorView: TvCursorView? = null

    private var adapter: SiteCardAdapter? = null

    // State
    private var tvMode = false
    private var adBlockOn = true
    private var redirectLockOn = true
    private var desktopUa = false
    private var cursorMode = false
    private var currentBaseHost: String? = null

    // Fullscreen video
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    // Double-back exit
    private var backPressedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tvMode = detectTvMode()
        setContentView(R.layout.activity_main)
        bindViews()
        setupWebView()
        AdBlocker.load(this)

        // Restore toggles
        val prefs = getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE)
        adBlockOn = prefs.getBoolean("adblock", true)
        redirectLockOn = prefs.getBoolean("redirect_lock", true)
        desktopUa = prefs.getBoolean("desktop_ua", false)
        applyUserAgent(reload = false)
        updateToggleLabels()

        setupGrid()
        refreshCards()
        handleBackNavigation()

        // Silent cloud sync pull (phone <-> TV) if a sync code is configured
        autoPullSync()
        // Silent update check
        checkUpdateSilently()

        if (tvMode) {
            Toast.makeText(this, "Press OK on a tile to watch · Menu = mouse cursor", Toast.LENGTH_LONG).show()
        }
    }

    private fun detectTvMode(): Boolean {
        val uiType = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        return uiType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    private fun bindViews() {
        webView = findViewById(R.id.webview)
        homeRoot = findViewById(R.id.homeRoot)
        webContainer = findViewById(R.id.webContainer)
        cardsGrid = findViewById(R.id.cardsGrid)
        badge = findViewById(R.id.badge)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        cursorView = findViewById(R.id.tvCursor)
        btnManage = findViewById(R.id.btnManage)
        btnUa = findViewById(R.id.btnUa)
        btnLock = findViewById(R.id.btnLock)
        btnAds = findViewById(R.id.btnAds)

        btnManage?.setOnClickListener {
            startActivity(Intent(this, ManageSitesActivity::class.java))
        }
        btnUa?.setOnClickListener {
            desktopUa = !desktopUa
            saveToggles()
            applyUserAgent(reload = true)
            updateToggleLabels()
        }
        btnLock?.setOnClickListener {
            redirectLockOn = !redirectLockOn
            saveToggles()
            updateToggleLabels()
        }
        btnAds?.setOnClickListener {
            adBlockOn = !adBlockOn
            saveToggles()
            updateToggleLabels()
        }
    }

    private fun saveToggles() {
        getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE).edit()
            .putBoolean("adblock", adBlockOn)
            .putBoolean("redirect_lock", redirectLockOn)
            .putBoolean("desktop_ua", desktopUa)
            .apply()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val wv = webView ?: return
        wv.setBackgroundColor(Color.parseColor("#0E1116"))
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(false)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.allowFileAccess = false
        s.cacheMode = WebSettings.LOAD_DEFAULT
        applyUserAgent(reload = false)

        wv.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                // Domain-Lock applies ONLY to the main frame so iframes/embedded
                // third-party video players keep loading normally.
                if (!request.isForMainFrame) return false
                return blockMainFrameNavigation(request.url)
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                if (!adBlockOn) return null
                return if (AdBlocker.isAdHost(request.url.host)) AdBlocker.emptyResponse() else null
            }

            override fun onPageFinished(view: WebView, url: String?) {
                // Invisible click-shield cleaner: neutralize transparent full-screen
                // ad overlay divs so the first tap hits the real Play button.
                view.evaluateJavascript(OVERLAY_CLEANER_JS, null)
            }
        }

        wv.webChromeClient = object : WebChromeClient() {

            // Block ALL window.open() / target="_blank" forced pop-ups & new tabs.
            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                showBadge("Pop-up blocked")
                return false
            }

            // Block JavaScript pop-up dialogs.
            override fun onJsAlert(
                view: WebView, url: String?, message: String?, result: android.webkit.JsResult
            ): Boolean {
                result.cancel()
                return true
            }

            override fun onJsConfirm(
                view: WebView, url: String?, message: String?, result: android.webkit.JsResult
            ): Boolean {
                result.cancel()
                return true
            }

            override fun onJsPrompt(
                view: WebView, url: String?, message: String?, defaultValue: String?,
                result: android.webkit.JsPromptResult
            ): Boolean {
                result.cancel()
                return true
            }

            // Fullscreen HTML5 video.
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer?.let { fc ->
                    fc.removeAllViews()
                    fc.addView(
                        view,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    fc.visibility = View.VISIBLE
                }
                if (!tvMode) {
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                enterImmersive()
            }

            override fun onHideCustomView() {
                exitFullscreenInternal()
            }
        }
    }

    /**
     * Main-frame Domain-Lock Anti-Redirect Shield.
     * Top-level navigations to ad networks or unknown external domains are blocked;
     * iframe content is untouched (handled above via isForMainFrame check).
     */
    private fun blockMainFrameNavigation(uri: Uri): Boolean {
        val host = uri.host?.lowercase() ?: return false
        if (adBlockOn && AdBlocker.isAdHost(host)) {
            showBadge("Blocked redirect")
            return true
        }
        if (redirectLockOn) {
            val base = currentBaseHost
            if (base != null && !hostMatches(host, base)) {
                showBadge("Blocked redirect")
                return true
            }
        }
        return false
    }

    private fun hostMatches(host: String, base: String): Boolean {
        if (host == base) return true
        return host.endsWith(".$base") || base.endsWith(".$host")
    }

    private fun applyUserAgent(reload: Boolean) {
        val wv = webView ?: return
        wv.settings.userAgentString = if (desktopUa) DESKTOP_UA else WebSettings.getDefaultUserAgent(this)
        if (reload && wv.url != null) wv.reload()
    }

    // ---------------- Home grid ----------------

    private fun setupGrid() {
        val grid = cardsGrid ?: return
        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val itemDp = if (tvMode) 190f else 140f
        val span = (widthDp / itemDp).toInt().coerceIn(2, 5)
        grid.layoutManager = GridLayoutManager(this, span)
        grid.isNestedScrollingEnabled = false
        adapter = SiteCardAdapter(::openSite, tvMode)
        grid.adapter = adapter
    }

    fun refreshCards() {
        adapter?.setItems(SiteStore.load(this))
    }

    override fun onResume() {
        super.onResume()
        refreshCards()
    }

    private fun openSite(site: Site) {
        hideKeyboard()
        getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE).edit()
            .putLong("last_site_id", site.id).apply()
        currentBaseHost = Uri.parse(site.url).host?.lowercase()
        homeRoot?.visibility = View.GONE
        webContainer?.visibility = View.VISIBLE
        webView?.loadUrl(site.url)
        enterImmersive()
        webView?.requestFocus()
    }

    private fun goHome() {
        setCursorMode(false)
        homeRoot?.visibility = View.VISIBLE
        webContainer?.visibility = View.GONE
        restoreSystemBars()
    }

    private fun isWebVisible(): Boolean = webContainer?.visibility == View.VISIBLE

    // ---------------- Badge ----------------

    private fun showBadge(text: String) {
        val b = badge ?: return
        b.text = text
        b.visibility = View.VISIBLE
        b.animate().alpha(1f).setDuration(120).start()
        b.removeCallbacks(badgeHide)
        b.postDelayed(badgeHide, 1800)
    }

    private val badgeHide = Runnable {
        badge?.animate()?.alpha(0f)?.setDuration(400)?.withEndAction {
            badge?.visibility = View.GONE
        }?.start()
    }

    // ---------------- TV virtual mouse ----------------

    private fun setCursorMode(on: Boolean) {
        val enabled = if (isWebVisible()) on else false
        cursorMode = enabled
        cursorView?.visibility = if (enabled) View.VISIBLE else View.GONE
        if (enabled) {
            cursorView?.center()
            Toast.makeText(this, "Mouse: D-Pad moves · OK clicks · Back exits", Toast.LENGTH_SHORT).show()
        } else {
            webView?.requestFocus()
        }
    }

    private fun tapAtCursor() {
        val wv = webView ?: return
        val cursor = cursorView ?: return
        val cl = IntArray(2); cursor.getLocationOnScreen(cl)
        val wl = IntArray(2); wv.getLocationOnScreen(wl)
        val rx = cursor.cursorX + (cl[0] - wl[0])
        val ry = cursor.cursorY + (cl[1] - wl[1])
        val now = SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, rx, ry, 0)
        wv.dispatchTouchEvent(down)
        down.recycle()
        wv.postDelayed({
            val up = android.view.MotionEvent.obtain(
                now + 60, now + 60, android.view.MotionEvent.ACTION_UP, rx, ry, 0
            )
            wv.dispatchTouchEvent(up)
            up.recycle()
        }, 60)
    }

    private fun updateToggleLabels() {
        btnUa?.text = if (desktopUa) "UA: Desktop" else "UA: Mobile"
        btnLock?.text = if (redirectLockOn) "Lock: ON" else "Lock: OFF"
        btnAds?.text = if (adBlockOn) "Ads: ON" else "Ads: OFF"
    }

    // ---------------- Key / back handling ----------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = event.action
        val keyCode = event.keyCode

        if (cursorMode) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (action != KeyEvent.ACTION_UP) cursorView?.move(0f, -STEP)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (action != KeyEvent.ACTION_UP) cursorView?.move(0f, STEP)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (action != KeyEvent.ACTION_UP) cursorView?.move(-STEP, 0f)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (action != KeyEvent.ACTION_UP) cursorView?.move(STEP, 0f)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (action == KeyEvent.ACTION_DOWN) tapAtCursor()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (action == KeyEvent.ACTION_DOWN) setCursorMode(false)
                    return true
                }
            }
        } else if (tvMode && isWebVisible() && action == KeyEvent.ACTION_DOWN &&
            keyCode == KeyEvent.KEYCODE_MENU
        ) {
            setCursorMode(!cursorMode)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isFullscreenVideo() -> exitFullscreenInternal()
                    cursorMode -> setCursorMode(false)
                    isWebVisible() -> {
                        if (webView?.canGoBack() == true) webView?.goBack() else goHome()
                    }
                    else -> {
                        val now = SystemClock.uptimeMillis()
                        if (now - backPressedAt < 2200) {
                            finish()
                        } else {
                            backPressedAt = now
                            Toast.makeText(
                                this@MainActivity,
                                "Press Back again to exit",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        })
    }

    // ---------------- Fullscreen video ----------------

    private fun isFullscreenVideo(): Boolean = customView != null

    private fun exitFullscreenInternal() {
        fullscreenContainer?.let { fc ->
            fc.removeAllViews()
            fc.visibility = View.GONE
        }
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        if (!tvMode) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        // Still inside a website -> stay fullscreen browsing; on home -> normal bars.
        if (isWebVisible()) enterImmersive() else restoreSystemBars()
        webView?.requestFocus()
    }

    private fun restoreSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------------- Cloud sync ----------------

    private fun checkUpdateSilently() {
        val prefs = getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE)
        val url = prefs.getString("update_url", Updater.BAKED_UPDATE_URL) ?: Updater.BAKED_UPDATE_URL
        if (url.isBlank()) return
        thread {
            try {
                val info = Updater.fetch(url)
                val cur = packageManager.getPackageInfo(packageName, 0).longVersionCode
                if (info.versionCode > cur) {
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            "Update available! ⚙ Manage → App Updates → Check",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (_: Exception) {
                // Offline / unreachable — ignore.
            }
        }
    }

    private fun autoPullSync() {
        val id = getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE).getString("sync_id", null)
            ?: return
        thread {
            try {
                val remote = SyncClient.fetch(id)
                val imported = SyncClient.parse(remote)
                val added = SiteStore.merge(this, imported)
                if (added > 0) {
                    runOnUiThread {
                        refreshCards()
                        Toast.makeText(this, "Synced $added site(s) from cloud", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                // Silent — offline or unreachable blob should never break the app.
            }
        }
    }

    // ---------------- Misc ----------------

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    override fun onDestroy() {
        webView?.apply {
            loadUrl("about:blank")
            clearHistory()
            removeAllViews()
            destroy()
        }
        webView = null
        super.onDestroy()
    }

    companion object {
        private const val STEP = 30f
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        /**
         * Post-load cleanup: fixed/absolute, nearly transparent (opacity ~0) divs
         * covering >70% of the viewport with a high z-index get pointer-events:none
         * so the first tap reaches the real video Play button, not an invisible ad layer.
         */
        private val OVERLAY_CLEANER_JS = """
            (function(){
              try{
                var vw=window.innerWidth, vh=window.innerHeight;
                if(!vw||!vh)return;
                var els=document.querySelectorAll('div');
                for(var i=0;i<els.length;i++){
                  var el=els[i];
                  var s=window.getComputedStyle(el);
                  if(!s)continue;
                  var pos=s.position;
                  if(pos!=='fixed'&&pos!=='absolute')continue;
                  var op=parseFloat(s.opacity);
                  if(isNaN(op)||op>0.06)continue;
                  var r=el.getBoundingClientRect();
                  if(r.width*r.height<0.7*vw*vh)continue;
                  var z=parseInt(s.zIndex,10)||0;
                  if(z<10&&pos!=='fixed')continue;
                  el.style.setProperty('pointer-events','none','important');
                  el.setAttribute('data-dilavarmovies-cleaned','1');
                }
              }catch(e){}
            })();
        """.trimIndent()
    }
}
