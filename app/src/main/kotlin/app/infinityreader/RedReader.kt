package app.infinityreader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.infinityreader.core.Links

/**
 * RedReader is a separate app by another developer. It reads Reddit natively, for guests too, with access Reddit
 * gave to it. It takes Reddit addresses from any app. This app hands it an address and nothing else: it does not
 * use RedReader's key, read its data, or contain its code.
 */
object RedReader {
    const val PACKAGE = "org.quantumbadger.redreader"
    const val STORE = "https://play.google.com/store/apps/details?id=$PACKAGE"
    private val DOOR = ComponentName(PACKAGE, "$PACKAGE.activities.LinkDispatchActivity")

    /** True when it is there and still takes addresses the way this app gives them. */
    fun isInstalled(context: Context): Boolean = runCatching { context.packageManager.getActivityInfo(DOOR, 0).exported }.getOrDefault(false)

    fun open(context: Context, address: String): Boolean {
        val target = Links.forRedReader(address) ?: return false
        return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).setComponent(DOOR)) }.isSuccess
    }

    /** Its own first screen, where its terms are accepted and "Be anonymous" is chosen. */
    fun start(context: Context): Boolean =
        runCatching { context.startActivity(context.packageManager.getLaunchIntentForPackage(PACKAGE)!!) }.isSuccess
}
