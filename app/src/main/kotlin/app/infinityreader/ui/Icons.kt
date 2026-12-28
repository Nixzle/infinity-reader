package app.infinityreader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** One hand-drawn set on a 24-unit grid: 1.8 lines, round ends. */
object Icons {
    private fun line(name: String, vararg paths: String, fill: Boolean = false): Lazy<ImageVector> = lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (p in paths) addPath(
                pathData = addPathNodes(p),
                fill = if (fill) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    private const val BOOKMARK = "M7,4 H17 A1,1 0 0 1 18,5 V20 L12,15.5 L6,20 V5 A1,1 0 0 1 7,4 Z"

    val Loop by line("Loop", "M12,12 C10,9 8.5,7.5 6.5,7.5 A4.5,4.5 0 0 0 6.5,16.5 C10.5,16.5 13.5,7.5 17.5,7.5 A4.5,4.5 0 0 1 17.5,16.5 C16,16.5 15,15.6 14,14.4")
    val Reader by line("Reader", "M5,5 H19 V19 H5 Z", "M8.5,9 H15.5", "M8.5,12 H15.5", "M8.5,15 H12.5")
    val Communities by line("Communities", "M9,11 A3.2,3.2 0 1 0 9,4.6 A3.2,3.2 0 1 0 9,11 Z", "M3,19 C3,15.8 5.6,14 9,14 C12.4,14 15,15.8 15,19", "M16,5 A3,3 0 0 1 16,10.8", "M17.5,14.2 C19.7,14.8 21,16.4 21,19")
    val Bookmark by line("Bookmark", BOOKMARK)
    val BookmarkFilled by line("BookmarkFilled", BOOKMARK, fill = true)
    val Settings by line("Settings", "M4,7 H13", "M19,7 H20", "M16,9.2 A2.2,2.2 0 1 0 16,4.8 A2.2,2.2 0 1 0 16,9.2 Z", "M4,17 H5", "M11,17 H20", "M8,19.2 A2.2,2.2 0 1 0 8,14.8 A2.2,2.2 0 1 0 8,19.2 Z")
    val Search by line("Search", "M10.5,17 A6.5,6.5 0 1 0 10.5,4 A6.5,6.5 0 1 0 10.5,17 Z", "M15.3,15.3 L20,20")
    val More by line("More", "M12,5.5 V5.51", "M12,12 V12.01", "M12,18.5 V18.51")
    val Back by line("Back", "M19,12 H5", "M11,6 L5,12 L11,18")
    val Close by line("Close", "M6,6 L18,18", "M18,6 L6,18")
    val Down by line("Down", "M6,9.5 L12,15.5 L18,9.5")
    val Up by line("Up", "M6,14.5 L12,8.5 L18,14.5")
    val Share by line("Share", "M12,14 V4", "M8,7.5 L12,3.5 L16,7.5", "M6,11 V19 A1,1 0 0 0 7,20 H17 A1,1 0 0 0 18,19 V11")
    val Refresh by line("Refresh", "M19,12 A7,7 0 1 1 16.5,6.6", "M17,3 V7 H13")
    val Sort by line("Sort", "M4,7 H20", "M7,12 H17", "M10,17 H14")
    val Pin by line("Pin", "M9,4 H15 L14.2,10 L17.5,13.5 H6.5 L9.8,10 Z", "M12,13.5 V20")
    val PinFilled by line("PinFilled", "M9,4 H15 L14.2,10 L17.5,13.5 H6.5 L9.8,10 Z", "M12,13.5 V20", fill = true)
    val Add by line("Add", "M12,5 V19", "M5,12 H19")
    val Delete by line("Delete", "M5,7 H19", "M10,4 H14", "M7,7 L8,20 H16 L17,7")
    val Outside by line("Outside", "M13,5 H19 V11", "M19,5 L11,13", "M16,14 V18 A1,1 0 0 1 15,19 H6 A1,1 0 0 1 5,18 V9 A1,1 0 0 1 6,8 H10")
    val Play by line("Play", "M8,5.5 L18.5,12 L8,18.5 Z", fill = true)
    val Muted by line("Muted", "M4,10 V14 H7.5 L12,18 V6 L7.5,10 Z", "M16,10 L20,14", "M20,10 L16,14")
    val Sound by line("Sound", "M4,10 V14 H7.5 L12,18 V6 L7.5,10 Z", "M15.5,9 C16.8,10.7 16.8,13.3 15.5,15", "M18,6.8 C20.6,9.8 20.6,14.2 18,17.2")
    val SmallWindow by line("SmallWindow", "M4,6 H20 V18 H4 Z", "M12,12 H17 V15.5 H12 Z")
    val Download by line("Download", "M12,4 V14", "M8,10.5 L12,14.5 L16,10.5", "M5,19.5 H19")
    val Lock by line("Lock", "M6,11 H18 V20 H6 Z", "M8.5,11 V8 A3.5,3.5 0 0 1 15.5,8 V11")
    val Hide by line("Hide", "M4,4 L20,20", "M9.5,5.4 C15.5,4.2 19.5,8.6 21,12 C20.5,13.2 19.6,14.6 18.3,15.8", "M6.2,7.4 C4.6,8.7 3.5,10.4 3,12 C4.6,15.8 8.8,19.8 14.6,18.4")
    val Comment by line("Comment", "M5,5 H19 A1,1 0 0 1 20,6 V15 A1,1 0 0 1 19,16 H11 L7,20 V16 H5 A1,1 0 0 1 4,15 V6 A1,1 0 0 1 5,5 Z")
    val Score by line("Score", "M12,19 V5", "M6.5,10.5 L12,5 L17.5,10.5")
    val Check by line("Check", "M5,12.5 L10,17.5 L19,7")
    val Copy by line("Copy", "M9,9 H19 V20 H9 Z", "M15,9 V4 H5 V15 H9")
    val Filter by line("Filter", "M4,5 H20 L14,12.5 V19 L10,17 V12.5 Z")
    val Link by line("Link", "M10,14 L14,10", "M11,7.5 L13,5.5 A3.9,3.9 0 0 1 18.5,11 L16.5,13", "M13,16.5 L11,18.5 A3.9,3.9 0 0 1 5.5,13 L7.5,11")
    val Pictures by line("Pictures", "M4,7 H16 V19 H4 Z", "M8,4 H20 V16", "M4,16 L8,12 L12,16")
    val Parent by line("Parent", "M18,19 V13 A2,2 0 0 0 16,11 H6", "M10,7 L6,11 L10,15")
    val Guest by line("Guest", "M12,12 A4,4 0 1 0 12,4 A4,4 0 1 0 12,12 Z", "M5,20 C5,16.6 8,14.5 12,14.5 C16,14.5 19,16.6 19,20")
}
