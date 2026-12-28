package app.infinityreader.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.infinityreader.core.Links
import java.util.Locale

@Composable
fun IconAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = LocalContentColor.current, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
        Icon(icon, contentDescription = label, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

/** The plain bar at the top of every screen that is not the live site. */
@Composable
fun ScreenBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(WindowInsets.statusBars).heightIn(min = 60.dp).padding(start = if (onBack == null) 20.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconAction(Icons.Back, "Back", onClick = onBack)
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun Message(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (action != null) {
                Spacer(Modifier.size(4.dp))
                Button(onClick = onAction) { Text(action) }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < 33) toast(context, "Copied")
}

fun shareLink(context: Context, url: String, title: String, clean: Boolean) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, if (clean) Links.sanitize(url) else url).putExtra(Intent.EXTRA_SUBJECT, title)
    context.startActivity(Intent.createChooser(send, null))
}

/** Opens a web address in the person's browser. Anything that is not plain http or https is refused. */
fun openOutside(context: Context, url: String, clean: Boolean) {
    if (!Links.isSafeToOpen(url)) {
        toast(context, "Blocked an unusual link")
        return
    }
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(if (clean) Links.sanitize(url) else url)).addCategory(Intent.CATEGORY_BROWSABLE)
    // This app also answers to Reddit addresses, so ask for a browser by name to avoid opening itself.
    if (Links.isReddit(url)) browserPackage(context)?.let(view::setPackage)
    try {
        context.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        toast(context, "No browser found")
    }
}

private fun browserPackage(context: Context): String? {
    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
    val found = context.packageManager.resolveActivity(probe, 0)?.activityInfo?.packageName
    return found?.takeIf { it != "android" && it != context.packageName }
}

fun shortCount(n: Int): String = when {
    n < 0 -> "-" + shortCount(-n)
    n < 1000 -> n.toString()
    n < 10_000 -> String.format(Locale.getDefault(), "%.1fk", n / 1000f)
    n < 1_000_000 -> "${n / 1000}k"
    else -> String.format(Locale.getDefault(), "%.1fm", n / 1_000_000f)
}

fun age(then: Long, now: Long = System.currentTimeMillis()): String {
    val m = (now - then).coerceAtLeast(0) / 60_000
    return when {
        m < 1 -> "now"
        m < 60 -> "${m}m"
        m < 1440 -> "${m / 60}h"
        m < 10_080 -> "${m / 1440}d"
        m < 525_600 -> "${m / 10_080}w"
        else -> "${m / 525_600}y"
    }
}

/** The same age in words, for the screen reader. */
fun spokenAge(then: Long, now: Long = System.currentTimeMillis()): String {
    val m = (now - then).coerceAtLeast(0) / 60_000
    fun of(n: Long, unit: String) = "$n $unit${if (n == 1L) "" else "s"} ago"
    return when {
        m < 1 -> "just now"
        m < 60 -> of(m, "minute")
        m < 1440 -> of(m / 60, "hour")
        m < 10_080 -> of(m / 1440, "day")
        m < 525_600 -> of(m / 10_080, "week")
        else -> of(m / 525_600, "year")
    }
}
