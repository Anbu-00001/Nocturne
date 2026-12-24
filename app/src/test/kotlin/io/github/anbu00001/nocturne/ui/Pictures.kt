package io.github.anbu00001.nocturne.ui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.draw.ReadingCanvas
import org.junit.Assert.assertTrue
import java.io.File

/** Everything a screen can look like: the day on a light and on a dark phone, the evening, the largest text that still stands in rows, and the largest of all. */
enum class Look(val evening: Boolean, val dark: Boolean, val text: Float = 1f) {
    DAY(false, false),
    DARK(false, true),
    EVENING(true, true),
    BIG(false, false, 1.3f),
    LARGE(false, false, 2f),
}

/**
 * Draws a screen in every look, leaves each picture in build/screens to be looked at, and holds all of them to what no
 * picture shows at a glance: every text reads against what lies behind it, none is cut off or written over another, every
 * place to press is 48 dp and has a name.
 */
class Pictures(private val compose: ComposeContentTestRule) {
    private var look by mutableStateOf(Look.DAY)
    private val density get() = compose.density.density
    private val apps by lazy { sampleApps(ApplicationProvider.getApplicationContext()) }

    /** [unread]: words that need not read, being those of something that cannot be pressed yet. */
    fun draw(name: String, vararg looks: Look = Look.entries.toTypedArray(), unread: Set<String> = emptySet(), content: @Composable () -> Unit) {
        look = looks.first()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, look.text), LocalAppLabels provides apps) {
                NocturneTheme(look.evening, look.dark) { content() }
            }
        }
        val faults = looks.flatMap { each ->
            look = each
            compose.waitForIdle()
            save("$name-${each.name.lowercase()}")
            faults(root(), unread).map { fault -> "$name-${each.name.lowercase()}: $fault" }
        }
        look = looks.first()
        compose.waitForIdle()
        assertTrue(faults.joinToString("\n", "\n"), faults.isEmpty())
    }

    /** What was drawn last, in another look. */
    fun wear(other: Look) {
        look = other
        compose.waitForIdle()
    }

    /** The phone's own bars, which Robolectric has none of: [status] dp of clock and battery and [navigation] dp of keys. */
    fun bars(status: Int, navigation: Int) {
        val view = (compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().root as ViewRootForTest).view
        fun pixels(dp: Int) = (dp * density).toInt()
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, pixels(status), 0, 0)).setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, pixels(navigation))).build(),
            )
        }
        compose.waitForIdle()
    }

    /** One point of the screen as it stands, in dp from its corner. */
    fun colour(x: Float, y: Float): Int {
        compose.waitForIdle()
        return compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().getPixel((x * density).toInt(), (y * density).toInt())
    }

    /** What stands in front now, a dialog for one, held to the same rules. */
    fun check(name: String, unread: Set<String> = emptySet()) {
        save(name)
        val faults = faults(root(), unread)
        assertTrue(faults.joinToString("\n", "$name\n"), faults.isEmpty())
    }

    /** The screen as it stands, after something was done to it. */
    fun save(name: String) {
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        // A dialog's own window cannot be captured here, so its view is drawn.
        val picture = if (roots.fetchSemanticsNodes().size == 1) roots[0].captureToImage().asAndroidBitmap() else drawn(root()).first
        File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A dialog is a root of its own over the first. */
    private fun root(): SemanticsNode = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last()

    private fun nodes(merged: Boolean): List<SemanticsNode> {
        val found = ArrayList<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            found += node
            node.children.forEach(::walk)
        }
        // What lies behind a dialog cannot be reached.
        walk(compose.onAllNodes(isRoot(), useUnmergedTree = !merged).fetchSemanticsNodes().last())
        return found
    }

    /** Words a reader meets on the screen; times, numbers, day letters and units do not count. */
    fun words(): List<String> = nodes(merged = false).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.flatMap { it.text.split(' ') }
        .filter { word -> word.count(Char::isLetter) > 1 && word.none(Char::isDigit) }

    private fun drawn(root: SemanticsNode): Pair<Bitmap, ReadingCanvas> {
        val view = (root.root as ViewRootForTest).view
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = ReadingCanvas(picture)
        compose.runOnUiThread { view.draw(canvas) }
        return picture to canvas
    }

    private fun faults(root: SemanticsNode, unread: Set<String>): List<String> = buildList {
        val canvas = drawn(root).second
        val words = canvas.words
        for (word in words) if (word.contrast < READS && word.text !in unread) add("\"${word.text}\" reads at %.1f".format(word.contrast))
        for (word in words) if (canvas.onTheArc(word)) add("\"${word.text}\" lies on the arc")
        words.forEachIndexed { i, one ->
            val ink = RectF(one.box).apply { inset(1f, 1f) }
            for (other in words.drop(i + 1)) if (RectF.intersects(ink, other.box)) add("\"${one.text}\" lies on \"${other.text}\"")
        }
        for (node in nodes(merged = false)) cut(node)?.let { add("\"$it\" is cut off") }

        val pressed = nodes(merged = true).filter { SemanticsActions.OnClick in it.config && it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 }
        val least = 48 * density - 1
        for (node in pressed) {
            val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            if (name.isNullOrBlank()) add("something to press at ${node.boundsInRoot} has no name")
            if (node.size.width >= least && node.size.height >= least) continue
            // Compose lets a finger reach past a small place as far as 48 dp, but only where no other place begins.
            val reach = node.touchBoundsInRoot
            val rival = pressed.firstOrNull { it.id != node.id && it.touchBoundsInRoot.overlaps(reach.deflate(1.5f)) && !it.isAbove(node) && !node.isAbove(it) }
            if (reach.width < least || reach.height < least || rival != null) add("\"$name\" is only ${(node.size.width / density).toInt()} by ${(node.size.height / density).toInt()} dp to press")
        }
    }

    /** The text of [node] if it has more of it than room, or had to break a word to fit. */
    private fun cut(node: SemanticsNode): String? {
        val layout = ArrayList<TextLayoutResult>().also { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.firstOrNull() ?: return null
        val text = layout.layoutInput.text.text
        val lines = 0 until layout.lineCount
        val over = lines.any { layout.isLineEllipsized(it) || layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 2 } || layout.getLineBottom(layout.lineCount - 1) > node.size.height + 2
        val unfinished = layout.getLineEnd(layout.lineCount - 1) < text.length
        val broken = lines.drop(1).any { line -> layout.getLineStart(line).let { it in 1..<text.length && text[it - 1].isLetterOrDigit() && text[it].isLetterOrDigit() } }
        return if (over || unfinished || broken) text else null
    }

    private fun SemanticsNode.isAbove(other: SemanticsNode) = generateSequence(other.parent) { it.parent }.any { it.id == id }

    private companion object {
        /** WCAG 2.2, 1.4.3, for text of any size. */
        const val READS = 4.5
    }
}
