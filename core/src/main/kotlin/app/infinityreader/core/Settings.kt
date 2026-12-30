package app.infinityreader.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

enum class ThemeMode(val label: String) { SYSTEM("Follow phone"), LIGHT("Light"), DARK("Dark"), SCHEDULE("By time of day") }
enum class Palette(val label: String) { FERN("Fern"), HARBOUR("Harbour"), CLAY("Clay"), PLUM("Plum"), GRAPHITE("Graphite"), PHONE("Phone colours") }
enum class FeedLayout(val label: String) { COMPACT("Compact"), CARD("Cards"), GALLERY("Gallery"), IMMERSIVE("Full screen") }
enum class SwipeAction(val label: String) { NONE("Nothing"), SAVE("Save"), HIDE("Hide"), SHARE("Share"), OPEN_LIVE("Open on Reddit"), COLLAPSE("Collapse"), COPY("Copy text") }
enum class Autoplay(val label: String) { ALWAYS("Always"), WIFI("On Wi-Fi"), NEVER("Never") }
enum class Tab(val label: String) { LIVE("Reddit"), READER("Reader"), COMMUNITIES("Communities"), LIBRARY("Library"), SETTINGS("Settings") }
enum class OpenIn(val label: String) { LIVE("Reddit"), READER("Reader") }

/** Where Reddit itself is read. RedReader is a separate app; until it is installed the website is used. */
enum class ReadIn(val label: String) { REDREADER("RedReader, once installed"), WEBSITE("Reddit's website") }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val darkFromHour: Int = 20,
    val lightFromHour: Int = 7,
    val amoled: Boolean = false,
    val palette: Palette = Palette.FERN,
    val textScale: Float = 1f,
    val spacing: Float = 1f,
    val layout: FeedLayout = FeedLayout.CARD,
    val feedSort: Sort = Sort.HOT,
    val feedTime: TimeRange = TimeRange.DAY,
    val commentSort: CommentSort = CommentSort.BEST,
    val postSwipeStart: SwipeAction = SwipeAction.SAVE,
    val postSwipeEnd: SwipeAction = SwipeAction.HIDE,
    val commentSwipeStart: SwipeAction = SwipeAction.COLLAPSE,
    val commentSwipeEnd: SwipeAction = SwipeAction.COPY,
    val commentIndent: Int = 12,
    val colouredThreadLines: Boolean = true,
    val collapseReplies: Boolean = false,
    val autoplay: Autoplay = Autoplay.WIFI,
    val startMuted: Boolean = true,
    val playbackSpeed: Float = 1f,
    val maxVideoHeight: Int = 1080,
    val dataSaver: Boolean = false,
    val preloadMedia: Boolean = true,
    val haptics: Boolean = true,
    val reduceMotion: Boolean = false,
    val oneHanded: Boolean = false,
    val tabs: List<Tab> = DEFAULT_TABS,
    val startTab: Tab = Tab.LIVE,
    val openCommunitiesIn: OpenIn = OpenIn.LIVE,
    val rememberScroll: Boolean = true,
    val keepHistory: Boolean = true,
    val cleanLinks: Boolean = true,
    val askBeforeLeaving: Boolean = false,
    val appLock: Boolean = false,
    val hideInRecents: Boolean = false,
    /** Forget cookies and site data each time the app is opened afresh, so every visit is a new guest. */
    val freshGuest: Boolean = false,
    /** Reddit's website has a top bar of its own. This app's bar already does its job. */
    val hideSiteBar: Boolean = true,
    val readIn: ReadIn = ReadIn.REDREADER,
    val filters: FilterRules = FilterRules(),
) {
    /** Whatever was stored, the app must stay usable: numbers in range, and Settings always reachable. */
    fun normalised(): AppSettings {
        val t = tabs.distinct().let { if (Tab.SETTINGS in it) it else it + Tab.SETTINGS }
        return copy(
            darkFromHour = darkFromHour.coerceIn(0, 23),
            lightFromHour = lightFromHour.coerceIn(0, 23),
            textScale = textScale.finite(1f).coerceIn(0.8f, 1.6f),
            spacing = spacing.finite(1f).coerceIn(0.7f, 1.5f),
            commentIndent = commentIndent.coerceIn(4, 28),
            playbackSpeed = playbackSpeed.finite(1f).coerceIn(0.25f, 3f),
            maxVideoHeight = maxVideoHeight.coerceIn(144, 2160),
            tabs = t,
            startTab = if (startTab in t) startTab else t.first(),
        )
    }

    companion object {
        /** The sample-post reader is left out until there is an approved source to put in it. */
        val DEFAULT_TABS = listOf(Tab.LIVE, Tab.COMMUNITIES, Tab.LIBRARY, Tab.SETTINGS)
    }

    private fun Float.finite(or: Float) = if (isNaN() || isInfinite()) or else this

    fun isDark(phoneIsDark: Boolean, hour: Int): Boolean = when (theme) {
        ThemeMode.SYSTEM -> phoneIsDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SCHEDULE ->
            if (darkFromHour == lightFromHour) phoneIsDark
            else if (darkFromHour > lightFromHour) hour >= darkFromHour || hour < lightFromHour
            else hour in darkFromHour until lightFromHour
    }
}

/**
 * Settings on disk are versioned. A field this version does not know is ignored; one it is missing
 * takes its default. That is what lets an older backup open in a newer app, and the other way round.
 */
object SettingsCodec {
    const val VERSION = 2

    fun toJson(s: AppSettings): JsonObject = buildJsonObject {
        fun put(k: String, v: String) = put(k, JsonPrimitive(v))
        fun put(k: String, v: Number) = put(k, JsonPrimitive(v))
        fun put(k: String, v: Boolean) = put(k, JsonPrimitive(v))
        put("version", VERSION)
        put("theme", s.theme.name); put("darkFromHour", s.darkFromHour); put("lightFromHour", s.lightFromHour)
        put("amoled", s.amoled); put("palette", s.palette.name); put("textScale", s.textScale); put("spacing", s.spacing)
        put("layout", s.layout.name); put("feedSort", s.feedSort.name); put("feedTime", s.feedTime.name)
        put("commentSort", s.commentSort.name)
        put("postSwipeStart", s.postSwipeStart.name); put("postSwipeEnd", s.postSwipeEnd.name)
        put("commentSwipeStart", s.commentSwipeStart.name); put("commentSwipeEnd", s.commentSwipeEnd.name)
        put("commentIndent", s.commentIndent); put("colouredThreadLines", s.colouredThreadLines); put("collapseReplies", s.collapseReplies)
        put("autoplay", s.autoplay.name); put("startMuted", s.startMuted); put("playbackSpeed", s.playbackSpeed)
        put("maxVideoHeight", s.maxVideoHeight); put("dataSaver", s.dataSaver); put("preloadMedia", s.preloadMedia)
        put("haptics", s.haptics); put("reduceMotion", s.reduceMotion); put("oneHanded", s.oneHanded)
        put("tabs", strings(s.tabs.map { it.name })); put("startTab", s.startTab.name); put("openCommunitiesIn", s.openCommunitiesIn.name)
        put("rememberScroll", s.rememberScroll); put("keepHistory", s.keepHistory); put("cleanLinks", s.cleanLinks)
        put("askBeforeLeaving", s.askBeforeLeaving); put("appLock", s.appLock); put("hideInRecents", s.hideInRecents); put("freshGuest", s.freshGuest); put("hideSiteBar", s.hideSiteBar); put("readIn", s.readIn.name)
        put("filters", buildJsonObject {
            put("keywords", strings(s.filters.keywords)); put("communities", strings(s.filters.communities))
            put("authors", strings(s.filters.authors)); put("flairs", strings(s.filters.flairs)); put("domains", strings(s.filters.domains))
            put("hiddenTypes", strings(s.filters.hiddenTypes.map { it.name }))
            put("hideNsfw", JsonPrimitive(s.filters.hideNsfw)); put("hideSpoilers", JsonPrimitive(s.filters.hideSpoilers))
            put("hideRead", JsonPrimitive(s.filters.hideRead)); put("hideDuplicates", JsonPrimitive(s.filters.hideDuplicates))
        })
    }

    fun fromJson(source: JsonObject): AppSettings {
        val o = migrate(source)
        val d = AppSettings()
        val f = o["filters"] as? JsonObject ?: JsonObject(emptyMap())
        return AppSettings(
            theme = o.enum("theme", d.theme), darkFromHour = o.int("darkFromHour", d.darkFromHour), lightFromHour = o.int("lightFromHour", d.lightFromHour),
            amoled = o.bool("amoled", d.amoled), palette = o.enum("palette", d.palette),
            textScale = o.float("textScale", d.textScale), spacing = o.float("spacing", d.spacing),
            layout = o.enum("layout", d.layout), feedSort = o.enum("feedSort", d.feedSort), feedTime = o.enum("feedTime", d.feedTime),
            commentSort = o.enum("commentSort", d.commentSort),
            postSwipeStart = o.enum("postSwipeStart", d.postSwipeStart), postSwipeEnd = o.enum("postSwipeEnd", d.postSwipeEnd),
            commentSwipeStart = o.enum("commentSwipeStart", d.commentSwipeStart), commentSwipeEnd = o.enum("commentSwipeEnd", d.commentSwipeEnd),
            commentIndent = o.int("commentIndent", d.commentIndent), colouredThreadLines = o.bool("colouredThreadLines", d.colouredThreadLines),
            collapseReplies = o.bool("collapseReplies", d.collapseReplies),
            autoplay = o.enum("autoplay", d.autoplay), startMuted = o.bool("startMuted", d.startMuted),
            playbackSpeed = o.float("playbackSpeed", d.playbackSpeed), maxVideoHeight = o.int("maxVideoHeight", d.maxVideoHeight),
            dataSaver = o.bool("dataSaver", d.dataSaver), preloadMedia = o.bool("preloadMedia", d.preloadMedia),
            haptics = o.bool("haptics", d.haptics), reduceMotion = o.bool("reduceMotion", d.reduceMotion), oneHanded = o.bool("oneHanded", d.oneHanded),
            tabs = o.list("tabs")?.mapNotNull { n -> Tab.entries.firstOrNull { it.name == n } }?.takeIf { it.isNotEmpty() } ?: d.tabs,
            startTab = o.enum("startTab", d.startTab), openCommunitiesIn = o.enum("openCommunitiesIn", d.openCommunitiesIn),
            rememberScroll = o.bool("rememberScroll", d.rememberScroll), keepHistory = o.bool("keepHistory", d.keepHistory),
            cleanLinks = o.bool("cleanLinks", d.cleanLinks), askBeforeLeaving = o.bool("askBeforeLeaving", d.askBeforeLeaving),
            appLock = o.bool("appLock", d.appLock), hideInRecents = o.bool("hideInRecents", d.hideInRecents),
            freshGuest = o.bool("freshGuest", d.freshGuest), hideSiteBar = o.bool("hideSiteBar", d.hideSiteBar), readIn = o.enum("readIn", d.readIn),
            filters = FilterRules(
                keywords = f.list("keywords").orEmpty(), communities = f.list("communities").orEmpty(), authors = f.list("authors").orEmpty(),
                flairs = f.list("flairs").orEmpty(), domains = f.list("domains").orEmpty(),
                hiddenTypes = f.list("hiddenTypes").orEmpty().mapNotNull { n -> PostType.entries.firstOrNull { it.name == n } }.toSet(),
                hideNsfw = f.bool("hideNsfw", true), hideSpoilers = f.bool("hideSpoilers", false),
                hideRead = f.bool("hideRead", false), hideDuplicates = f.bool("hideDuplicates", true),
            ),
        ).normalised()
    }

    /** Version 1 kept one "swipe" pair for everything and called the black theme "black". */
    private fun migrate(o: JsonObject): JsonObject {
        if (o.int("version", VERSION) >= 2) return o
        val m = o.toMutableMap()
        o["black"]?.let { m["amoled"] = it }
        o["swipeStart"]?.let { m["postSwipeStart"] = it }
        o["swipeEnd"]?.let { m["postSwipeEnd"] = it }
        o["blockedWords"]?.let { words -> m["filters"] = JsonObject((o["filters"] as? JsonObject).orEmpty() + ("keywords" to words)) }
        m["version"] = JsonPrimitive(VERSION)
        return JsonObject(m)
    }
}

internal fun strings(l: Collection<String>): JsonArray = JsonArray(l.map(::JsonPrimitive))
internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.bool(k: String, or: Boolean): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull ?: or
internal fun JsonObject.int(k: String, or: Int): Int = (this[k] as? JsonPrimitive)?.intOrNull ?: or
internal fun JsonObject.long(k: String, or: Long): Long = (this[k] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: or
internal fun JsonObject.float(k: String, or: Float): Float = (this[k] as? JsonPrimitive)?.floatOrNull ?: or
internal fun JsonObject.list(k: String): List<String>? = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
internal fun JsonObject.objects(k: String): List<JsonObject> = (this[k] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
internal inline fun <reified E : Enum<E>> JsonObject.enum(k: String, or: E): E = str(k)?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: or
internal fun JsonElement?.orEmptyObject(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())
