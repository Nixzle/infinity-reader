package app.infinityreader

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.infinityreader.core.AppSettings
import app.infinityreader.core.Autoplay
import app.infinityreader.core.FeedRef
import app.infinityreader.core.FilterRules
import app.infinityreader.core.LibraryEdits
import app.infinityreader.core.Links
import app.infinityreader.core.LiveStyle
import app.infinityreader.core.RedditLink
import app.infinityreader.core.SavedItem

/**
 * Reddit's own public website, as a guest, in a locked-down web view.
 *
 * The page is Reddit's. The app says truthfully what it is (the web view's normal identity), reads nothing
 * out of the page, and uses no private interface. The one thing it adds is a style sheet that hides posts
 * matching the person's own mute list.
 */
@SuppressLint("SetJavaScriptEnabled")
class LiveWeb private constructor(private val activity: Activity, private val data: AppData, val dark: Boolean, private val leave: (String) -> Unit) {

    var url by mutableStateOf("")
        private set
    var title by mutableStateOf("")
        private set

    /** The address that was asked for and has not answered yet. */
    private var asked by mutableStateOf<String?>(null)

    /** Where the person is, or is on the way to. */
    val place: String get() = asked ?: url
    var progress by mutableIntStateOf(100)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set

    /** Reddit answered, but would not serve this connection. Its own page stays on screen, with a note above it. */
    var refused by mutableStateOf(false)
        private set
    private var refusedAt: String? = null

    private val clock = Handler(Looper.getMainLooper())

    /** A connection can look fine and deliver nothing. A blank page for minutes would seem like a broken app. */
    private val tooLong = Runnable { failure = "Reddit is taking a long time to answer. The connection may be weak." }

    /** Set while a video fills the screen. */
    var fullscreen by mutableStateOf<View?>(null)
        private set
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null

    /** Raised when the system stopped the page's process, so the screen can build a new one. */
    var crashed by mutableStateOf(false)
        private set
    var findCount by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var pressedImage by mutableStateOf<String?>(null)

    private var sheet: ScriptHandler? = null
    private var css = ""

    val view: WebView = WebView(ContextThemeWrapper(activity, if (dark) R.style.Web_Dark else R.style.Web_Light))

    init {
        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.isFocusableInTouchMode = true
        view.setBackgroundColor(if (dark) 0xFF111514.toInt() else 0xFFFFFFFF.toInt())
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, dark)
        view.webViewClient = Client()
        view.webChromeClient = Chrome()
        view.setFindListener { active, count, done -> if (done) findCount = (if (count == 0) 0 else active + 1) to count }
        view.setDownloadListener { link, _, disposition, type, _ -> download(link, disposition, type) }
        view.setOnLongClickListener {
            val hit = view.hitTestResult
            val picture = hit.type == WebView.HitTestResult.IMAGE_TYPE || hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
            val address = hit.extra
            if (picture && address != null && Links.isSafeToOpen(address)) {
                pressedImage = address
                true
            } else false
        }
    }

    fun apply(s: AppSettings) {
        view.settings.textZoom = (s.textScale * activity.resources.configuration.fontScale * 100).toInt()
        view.settings.mediaPlaybackRequiresUserGesture = s.dataSaver || s.autoplay == Autoplay.NEVER || (s.autoplay == Autoplay.WIFI && data.metered.value)
        mute(s.filters)
    }

    private fun mute(rules: FilterRules) {
        val next = LiveStyle.css(rules)
        if (next == css) return
        css = next
        val script = LiveStyle.script(css)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            sheet?.remove()
            sheet = if (css.isEmpty()) null else WebViewCompat.addDocumentStartJavaScript(view, script, SITES)
        }
        if (Links.isReddit(url)) view.evaluateJavascript(script, null)
    }

    fun open(address: String) {
        failure = null
        if (!Links.isReddit(address)) return
        val target = address.replaceFirst("http://", "https://")
        waitFor(target)
        view.loadUrl(target)
    }

    private fun waitFor(address: String) {
        asked = address
        clock.removeCallbacks(tooLong)
        clock.postDelayed(tooLong, PATIENCE)
    }

    private fun answered() {
        asked = null
        clock.removeCallbacks(tooLong)
    }

    fun reload() {
        failure = null
        val unanswered = asked
        if (unanswered != null || view.url.isNullOrEmpty()) open(place.ifEmpty { Links.webUrl(FeedRef.Popular) })
        else {
            clock.removeCallbacks(tooLong)
            clock.postDelayed(tooLong, PATIENCE)
            view.reload()
        }
    }

    fun back(): Boolean {
        if (fullscreen != null) {
            leaveFullscreen()
            return true
        }
        failure = null
        if (!view.canGoBack()) return false
        view.goBack()
        return true
    }

    fun toTop() = view.scrollTo(0, 0)

    fun find(text: String) {
        if (text.isEmpty()) {
            view.clearMatches()
            findCount = null
        } else view.findAllAsync(text)
    }

    fun findNext(forward: Boolean) = view.findNext(forward)

    fun download(link: String, disposition: String? = null, type: String? = null) {
        if (!Links.isSafeToOpen(link)) return
        val name = URLUtil.guessFileName(link, disposition, type)
        val ok = runCatching {
            val request = DownloadManager.Request(Uri.parse(link)).setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            activity.getSystemService(DownloadManager::class.java)!!.enqueue(request)
        }.isSuccess
        app.infinityreader.ui.toast(activity, if (ok) "Saving to Downloads" else "Could not start the download")
    }

    fun leaveFullscreen() {
        fullscreenDone?.onCustomViewHidden()
        fullscreenDone = null
        fullscreen = null
    }

    fun destroy() {
        answered()
        leaveFullscreen()
        (view.parent as? ViewGroup)?.removeView(view)
        view.stopLoading()
        view.destroy()
    }

    private fun moved(to: String?) {
        val now = to ?: return
        if (now == "about:blank") return
        val changed = now != url
        url = now
        canGoBack = view.canGoBack()
        if (!changed) return
        when (val link = Links.parseReddit(now)) {
            is RedditLink.ToThread -> note(link, Links.titleFromUrl(now) ?: "Post")
            is RedditLink.ToFeed -> (link.ref as? FeedRef.Sub)?.let { sub -> if (data.settings.value.keepHistory) data.edit { LibraryEdits.visited(it, sub.name, System.currentTimeMillis()) } }
            else -> Unit
        }
    }

    private fun note(link: RedditLink.ToThread, heading: String) {
        val item = SavedItem(link.postId, heading, Links.sanitize(url), link.community.orEmpty(), System.currentTimeMillis())
        data.edit { LibraryEdits.opened(it, item, data.settings.value.keepHistory) }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url.toString()
            val scheme = request.url.scheme?.lowercase()
            if (scheme != "https" && scheme != "http") {
                // Attempts to open an app store or another app. Ignored quietly unless the person asked for it.
                if (request.isForMainFrame && request.hasGesture()) app.infinityreader.ui.toast(activity, "Stayed in this app")
                return true
            }
            if (!request.isForMainFrame) return false
            if (Links.isReddit(target)) {
                waitFor(target)
                return false
            }
            leave(target)
            return true
        }

        override fun onPageStarted(view: WebView, address: String?, favicon: Bitmap?) {
            answered()
            failure = null
            // The refusal is reported before the page it belongs to starts.
            refused = address != null && address == refusedAt
            moved(address)
            if (css.isNotEmpty() && sheet == null) view.evaluateJavascript(LiveStyle.script(css), null)
        }

        override fun doUpdateVisitedHistory(view: WebView, address: String?, isReload: Boolean) {
            answered()
            moved(address)
            canGoBack = view.canGoBack()
        }

        override fun onPageFinished(view: WebView, address: String?) {
            refusedAt = null
            canGoBack = view.canGoBack()
            if (css.isNotEmpty() && sheet == null) view.evaluateJavascript(LiveStyle.script(css), null)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            answered()
            url = request.url.toString()
            failure = when (error.errorCode) {
                ERROR_HOST_LOOKUP, ERROR_CONNECT -> "There is no connection to Reddit right now."
                ERROR_TIMEOUT -> "Reddit took too long to answer."
                ERROR_FAILED_SSL_HANDSHAKE -> "The connection to Reddit was not secure, so it was stopped."
                else -> "The page did not load."
            }
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, answer: WebResourceResponse) {
            if (request.isForMainFrame && (answer.statusCode == 403 || answer.statusCode == 429)) {
                refused = true
                refusedAt = request.url.toString()
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            crashed = true
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, value: Int) {
            progress = value
        }

        override fun onReceivedTitle(view: WebView, text: String?) {
            title = Links.cleanTitle(text.orEmpty())
            val link = Links.parseReddit(view.url ?: return) as? RedditLink.ToThread ?: return
            if (title.isNotBlank() && view.url == url && !title.startsWith("http")) note(link, title)
        }

        override fun onShowCustomView(shown: View, callback: CustomViewCallback) {
            fullscreen = shown
            fullscreenDone = callback
        }

        override fun onHideCustomView() {
            fullscreen = null
            fullscreenDone = null
        }
    }

    companion object {
        private const val PATIENCE = 15_000L

        /**
         * Forgets every cookie and everything sites stored. Any open page must be destroyed first: a page that is
         * still alive could write its data back, and its address would stay one Back press away.
         */
        fun forgetGuest(context: Context, then: () -> Unit) {
            val asked = runCatching {
                WebStorage.getInstance().deleteAllData()
                WebView(context).run { clearCache(true); destroy() }
                CookieManager.getInstance().removeAllCookies {
                    CookieManager.getInstance().flush()
                    then()
                }
            }.isSuccess
            // Without a web component there is nothing stored to forget.
            if (!asked) then()
        }

        private val SITES = setOf("https://reddit.com", "https://*.reddit.com")

        /** Null when the phone has no working web component, for example while it is being updated. */
        fun create(activity: Activity, data: AppData, dark: Boolean, leave: (String) -> Unit): LiveWeb? =
            runCatching { LiveWeb(activity, data, dark, leave) }.getOrNull()
    }
}
