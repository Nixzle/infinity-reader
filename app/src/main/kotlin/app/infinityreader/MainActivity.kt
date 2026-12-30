package app.infinityreader

import android.app.KeyguardManager
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.infinityreader.core.AppSettings
import app.infinityreader.core.FeedRef
import app.infinityreader.core.LibraryEdits
import app.infinityreader.core.Links
import app.infinityreader.core.ReadIn
import app.infinityreader.core.VideoRef
import app.infinityreader.ui.Icons
import app.infinityreader.ui.Message
import app.infinityreader.ui.ReaderTheme
import app.infinityreader.ui.Shell
import kotlinx.coroutines.delay
import java.util.Calendar

class MainActivity : ComponentActivity() {
    private val data: AppData by lazy { (application as ReaderApp).data }

    private var live by mutableStateOf<LiveWeb?>(null)
    private var liveAddress: String? = null

    /** A Reddit link from outside, waiting for the shell to show it. */
    private var incoming by mutableStateOf<String?>(null)
    private var leaving by mutableStateOf<String?>(null)
    private var locked by mutableStateOf(false)
    private var smallWindow by mutableStateOf(false)
    private var video by mutableStateOf<VideoRef?>(null)
    private var asking = false

    /** False while guest data is being cleared. No page is opened until that is done. */
    private var guestReady by mutableStateOf(true)
    private var liveUnavailable by mutableStateOf(false)

    /** Looked at again on every return, since it may have been installed or removed meanwhile. */
    private var redReaderIsHere by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = savedInstanceState
        val s = data.settings.value
        locked = s.appLock && canLock()
        liveAddress = state?.getString(ADDRESS)
        if (state == null) take(intent)
        if (s.freshGuest && !guestCleared) forgetGuest()
        guestCleared = true
        redReaderIsHere = RedReader.isInstalled(this)
        setContent { Root() }
    }

    @Composable
    private fun Root() {
        val s by data.settings.collectAsStateWithLifecycle()
        val phoneDark = isSystemInDarkTheme()
        var hour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
        LaunchedEffect(Unit) { while (true) { delay(60_000); hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) } }
        val dark = s.isDark(phoneDark, hour)

        LaunchedEffect(dark) {
            val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
            enableEdgeToEdge(bars, bars)
        }
        LaunchedEffect(s.hideInRecents) { if (s.hideInRecents) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }

        // The page is dark or light from the moment it is made, so a change of theme makes a new one at the same address.
        val gone = live?.crashed == true
        val native = redReaderIsHere && s.readIn == ReadIn.REDREADER
        LaunchedEffect(dark, gone, locked, guestReady, native) {
            if (native) {
                // Reddit's website is not used at all, so it is not loaded either.
                live?.destroy()
                live = null
                return@LaunchedEffect
            }
            if (locked || !guestReady || (live != null && live!!.dark == dark && !gone)) return@LaunchedEffect
            startLive(dark, s)
        }
        val metered by data.metered.collectAsStateWithLifecycle()
        LaunchedEffect(live, s, metered) { live?.apply(s) }
        val kept = rememberSaveableStateHolder()

        ReaderTheme(s, dark) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                if (locked) {
                    Message(Icons.Lock, "Locked", "Use your fingerprint, face or screen lock.", action = "Unlock", onAction = ::unlock)
                    LaunchedEffect(Unit) { unlock() }
                } else kept.SaveableStateProvider("shell") { Shell(
                    data = data, live = live, liveUnavailable = liveUnavailable, onNewGuest = ::newGuest, incoming = incoming, onIncomingShown = { incoming = null }, leaving = leaving, onLeavingDone = { leaving = null },
                    onRetryLive = { startLive(dark, s) }, onNative = if (native) ::openNative else null, inSmallWindow = smallWindow, onVideo = { video = it }, onSmallWindow = ::enterSmallWindow, onOutside = ::outside,
                ) }
                // Never over the lock screen.
                if (!locked) live?.fullscreen?.let { Fullscreen(it) }
            }
        }
    }

    /** A video from the live site, over everything else. */
    @Composable
    private fun Fullscreen(view: android.view.View) {
        BackHandler { live?.leaveFullscreen() }
        SideEffect { bars(false) }
        androidx.compose.runtime.DisposableEffect(view) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); bars(true) }
        }
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
            AndroidView({ c -> FrameLayout(c).apply { (view.parent as? ViewGroup)?.removeView(view); addView(view, FrameLayout.LayoutParams(-1, -1)) } }, Modifier.fillMaxSize(), onRelease = { it.removeAllViews() })
        }
    }

    private fun bars(show: Boolean) = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (show) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun startLive(dark: Boolean, s: AppSettings) {
        val at = live?.place?.takeIf { it.isNotEmpty() } ?: liveAddress
        live?.destroy()
        live = LiveWeb.create(this, data, dark, ::leave)?.also {
            it.apply(s)
            it.open(at ?: Links.webUrl(FeedRef.Popular))
        }
        liveUnavailable = live == null
    }

    private fun forgetGuest(then: () -> Unit = {}) {
        guestReady = false
        live?.destroy()
        live = null
        liveAddress = null
        LiveWeb.forgetGuest(this) {
            guestReady = true
            then()
        }
    }

    private fun newGuest() = forgetGuest { app.infinityreader.ui.toast(this, "Cookies and site data cleared") }

    private fun openNative(url: String) {
        if (RedReader.open(this, url)) data.edit { LibraryEdits.went(it, url, System.currentTimeMillis(), data.settings.value.keepHistory) }
        else {
            redReaderIsHere = RedReader.isInstalled(this)
            app.infinityreader.ui.toast(this, if (redReaderIsHere) "RedReader cannot open that" else "RedReader is not installed any more")
        }
    }

    private fun leave(url: String) {
        if (data.settings.value.askBeforeLeaving) leaving = url else outside(url)
    }

    private fun outside(url: String) = app.infinityreader.ui.openOutside(this, url, data.settings.value.cleanLinks)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val link = Links.findReddit(text.take(4000))
        if (link != null) incoming = Links.sanitize(link) else app.infinityreader.ui.toast(this, "There is no Reddit link in that")
    }

    // --- Lock ---

    private fun canLock() = getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    private fun unlock() {
        if (!canLock()) { locked = false; return }
        if (asking) return
        asking = true
        val prompt = BiometricPrompt.Builder(this).setTitle("Unlock ${getString(R.string.app_name)}").apply {
            if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            else @Suppress("DEPRECATION") setDeviceCredentialAllowed(true)
        }.build()
        prompt.authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { asking = false; locked = false }
            override fun onAuthenticationError(code: Int, message: CharSequence?) { asking = false }
        })
    }

    // --- Coming and going ---

    private fun enterSmallWindow() {
        val v = video
        val shape = if (v != null && v.width > 0) Rational(v.width, v.height) else Rational(16, 9)
        // Android refuses shapes outside about 1:2.39 to 2.39:1.
        val safe = if (shape.toFloat() in 0.42f..2.38f) shape else if (shape.toFloat() > 1) Rational(238, 100) else Rational(42, 100)
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(safe).build()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (video != null || live?.fullscreen != null) enterSmallWindow()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        smallWindow = isInPictureInPictureMode
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        live?.place?.takeIf { it.isNotEmpty() }?.let { outState.putString(ADDRESS, it) }
    }

    override fun onStart() {
        super.onStart()
        redReaderIsHere = RedReader.isInstalled(this)
    }

    override fun onStop() {
        super.onStop()
        data.flush()
        // Only when a page exists: without a web component this call would crash.
        if (live != null) runCatching { CookieManager.getInstance().flush() }
        if (data.settings.value.appLock && canLock() && !isChangingConfigurations) locked = true
    }

    override fun onDestroy() {
        live?.destroy()
        live = null
        // Leaving with Back can keep the process alive, and the next visit must still be a new guest.
        if (isFinishing) guestCleared = false
        super.onDestroy()
    }

    private companion object {
        const val ADDRESS = "live"
        var guestCleared = false
    }
}
