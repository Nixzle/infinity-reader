package app.infinityreader.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.infinityreader.AppData
import app.infinityreader.core.CommentSort
import app.infinityreader.core.Post
import app.infinityreader.core.ProviderException
import app.infinityreader.core.VideoRef
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Zoom and position of one picture. Kept inside the edges so it can never be lost off screen. */
private class Zoom {
    var scale by mutableFloatStateOf(1f)
    var at by mutableStateOf(Offset.Zero)

    fun by(zoom: Float, pan: Offset, size: IntSize) {
        scale = (scale * zoom).coerceIn(1f, 6f)
        move(at + pan, size)
    }

    fun move(to: Offset, size: IntSize) {
        val x = size.width * (scale - 1) / 2
        val y = size.height * (scale - 1) / 2
        at = if (scale <= 1.01f) Offset.Zero else Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y, y))
    }
}

@Composable
private fun ZoomPicture(url: String, description: String, onTap: () -> Unit) {
    val zoom = remember(url) { Zoom() }
    val scope = rememberCoroutineScope()
    var size by remember { mutableStateOf(IntSize.Zero) }
    fun toggle(point: Offset) {
        val from = zoom.scale
        val to = if (from > 1.2f) 1f else 2.5f
        val start = zoom.at
        val target = if (to == 1f) Offset.Zero else Offset((size.width / 2 - point.x) * (to - 1), (size.height / 2 - point.y) * (to - 1))
        scope.launch { animate(0f, 1f) { t, _ -> zoom.scale = from + (to - from) * t; zoom.move(start + (target - start) * t, size) } }
    }
    Box(
        Modifier.fillMaxSize()
            .semantics { customActions = listOf(CustomAccessibilityAction("Zoom") { toggle(Offset(size.width / 2f, size.height / 2f)); true }) }
            .pointerInput(url) {
                size = this.size
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on an unzoomed picture belongs to the pager.
                        if (event.changes.count { it.pressed } > 1 || zoom.scale > 1f) {
                            zoom.by(event.calculateZoom(), event.calculatePan(), this@pointerInput.size)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(url) { detectTapGestures(onDoubleTap = ::toggle, onTap = { onTap() }) },
    ) {
        AsyncImage(url, description, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.scale; scaleY = zoom.scale; translationX = zoom.at.x; translationY = zoom.at.y }, contentScale = ContentScale.Fit)
    }
}

@Composable
fun MediaScreen(data: AppData, postId: String, first: Int, inSmallWindow: Boolean, onVideo: (VideoRef?) -> Unit, onSmallWindow: () -> Unit, onBack: () -> Unit) {
    var post by remember(postId) { mutableStateOf(data.post(postId)) }
    var gone by remember(postId) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val look = LocalLook.current
    var chrome by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(postId) {
        if (post == null) try { post = withContext(Dispatchers.Default) { data.provider.thread(postId, CommentSort.BEST) }.post } catch (e: ProviderException) { gone = true }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("media")) {
        val p: Post? = post
        when {
            gone -> Message(Icons.Pictures, "Not available", "This picture or video could not be opened.", action = "Go back", onAction = onBack)
            p == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            p.video != null -> FullVideo(p.video!!, inSmallWindow, onVideo, onSmallWindow, onBack, p.title)
            else -> {
                val pager = rememberPagerState(first.coerceIn(0, (p.images.size - 1).coerceAtLeast(0))) { p.images.size }
                HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = if (look.settings.preloadMedia && !look.settings.dataSaver) 1 else 0) { i ->
                    ZoomPicture(p.images[i].url, p.images[i].caption ?: p.title) { chrome = !chrome }
                }
                if (chrome) {
                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconAction(Icons.Back, "Back", tint = Color.White, onClick = onBack)
                        Text(if (p.images.size > 1) "${pager.currentPage + 1} of ${p.images.size}" else "", Modifier.weight(1f).padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.titleSmall)
                        IconAction(Icons.Download, "Save picture", tint = Color.White) { scope.launch { toast(context, if (savePicture(context, p.images[pager.currentPage].url, "${p.id}-${pager.currentPage + 1}")) "Saved to Pictures" else "Could not save the picture") } }
                    }
                    val caption = p.images.getOrNull(pager.currentPage)?.caption ?: p.title
                    Text(caption, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).navigationBarsPadding().padding(20.dp, 40.dp, 20.dp, 20.dp), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun FullVideo(video: VideoRef, inSmallWindow: Boolean, onVideo: (VideoRef?) -> Unit, onSmallWindow: () -> Unit, onBack: () -> Unit, title: String) {
    val context = LocalContext.current
    val s = LocalLook.current.settings
    val limit = if (s.dataSaver) 360 else s.maxVideoHeight
    var quality by rememberSaveable { mutableStateOf(video.pick(limit)?.label.orEmpty()) }
    var speed by rememberSaveable { mutableFloatStateOf(s.playbackSpeed) }
    var place by rememberSaveable { mutableLongStateOf(0L) }
    val player = remember { ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_ONE; volume = if (s.startMuted) 0f else 1f; playWhenReady = true } }
    var muted by remember { mutableStateOf(s.startMuted) }

    LaunchedEffect(quality) {
        val v = video.variants.firstOrNull { it.label == quality } ?: video.variants.first()
        val at = if (player.mediaItemCount > 0) player.currentPosition else place
        player.setMediaItem(MediaItem.fromUri(v.url), at)
        player.prepare()
    }
    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { place = player.currentPosition; player.pause() }
    DisposableEffect(Unit) {
        onVideo(video)
        onDispose { onVideo(null); player.release() }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ c ->
            PlayerView(c).apply {
                this.player = player
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowNextButton(false); setShowPreviousButton(false)
                controllerShowTimeoutMs = 3500
                contentDescription = title
            }
        }, Modifier.fillMaxSize().navigationBarsPadding(), update = { it.useController = !inSmallWindow })
        if (!inSmallWindow) Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", tint = Color.White, onClick = onBack)
            Box(Modifier.weight(1f))
            Pick("Speed", "$speed×", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f), { "$it×" }) { speed = it }
            if (video.variants.size > 1) Pick("Quality", quality, video.variants.map { it.label }, { it }) { quality = it }
            if (video.hasAudio) IconAction(if (muted) Icons.Muted else Icons.Sound, if (muted) "Turn sound on" else "Turn sound off", tint = Color.White) { muted = !muted; player.volume = if (muted) 0f else 1f }
            IconAction(Icons.SmallWindow, "Play in a small window", tint = Color.White, onClick = onSmallWindow)
        }
    }
}

@Composable
private fun <T> Pick(what: String, now: String, options: List<T>, name: (T) -> String, onPick: (T) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    androidx.compose.material3.TextButton({ open = true }) { Text(now, color = Color.White) }
    DropdownMenu(open, { open = false }) {
        Text(what, Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        options.forEach { o -> DropdownMenuItem({ Text(name(o)) }, { open = false; onPick(o) }, trailingIcon = { if (name(o) == now) Icon(Icons.Check, "Selected") }) }
    }
}

/** A silent preview inside the feed. Only the one video in view has a player, so memory stays flat. */
@OptIn(UnstableApi::class)
@Composable
fun FeedVideo(video: VideoRef, modifier: Modifier) {
    val context = LocalContext.current
    val s = LocalLook.current.settings
    var ready by remember { mutableStateOf(false) }
    val player = remember(video) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            video.pick(minOf(s.maxVideoHeight, 480))?.let { setMediaItem(MediaItem.fromUri(it.url)) }
            playWhenReady = true
            prepare()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { player.play() }
    DisposableEffect(player) {
        val watch = object : Player.Listener { override fun onRenderedFirstFrame() { ready = true } }
        player.addListener(watch)
        onDispose { player.removeListener(watch); player.release() }
    }
    AndroidView({ c ->
        PlayerView(c).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
    }, modifier.graphicsLayer { alpha = if (ready) 1f else 0f }, update = { it.player = player }, onRelease = { it.player = null })
}

private suspend fun savePicture(context: Context, url: String, name: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(coil.size.Size.ORIGINAL).allowHardware(false).build()) as? SuccessResult ?: return@runCatching false
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching false
        val row = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Infinity Reader")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, row) ?: return@runCatching false
        val written = runCatching { resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } }.getOrDefault(false)
        if (written) resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) else resolver.delete(uri, null, null)
        written
    }.getOrDefault(false)
}
