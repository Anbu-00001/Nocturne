package io.github.anbu00001.nocturne.draw

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A word as it was written: the part of its ink that is in the picture, in pixels, and its least contrast with what lay under it. */
class Word(val text: String, val box: RectF, val contrast: Double)

/**
 * A canvas that looks at what lies under each word just before it is written, which no finished picture can tell. A screen
 * drawn on it by its view and a widget drawn on it by its painter are both read this way.
 */
class ReadingCanvas(private val bitmap: Bitmap, scale: Float = 1f) : Canvas(bitmap) {
    val words = ArrayList<Word>()

    /** Sleep drawn along an arc, from [inner] to [outer] away from its middle and over [sweep] degrees from [start]. */
    private class Band(val x: Float, val y: Float, val inner: Float, val outer: Float, val start: Float, val sweep: Float)

    private class Disc(val x: Float, val y: Float, val radius: Float)

    private val bands = ArrayList<Band>()
    private val discs = ArrayList<Disc>()
    private val at = Matrix()
    private val shown = Rect()

    init {
        scale(scale, scale)
    }

    private fun read(text: CharSequence, from: Int, to: Int, x: Float, y: Float, paint: Paint) {
        val written = text.subSequence(from, to).toString()
        if (written.isBlank() || paint.color ushr 24 == 0) return
        val tall = Rect().also { paint.getTextBounds(written, 0, written.length, it) }
        val wide = paint.measureText(written)
        val left = when (paint.textAlign) {
            Paint.Align.CENTER -> x - wide / 2
            Paint.Align.RIGHT -> x - wide
            else -> x
        }
        val box = RectF(left, y + tall.top, left + wide, y + tall.bottom)
        @Suppress("DEPRECATION") // the only way to know where a word lands, and the picture is a software one
        getMatrix(at)
        // What scrolled out of its list, or under a bar, is not on the screen.
        if (!getClipBounds(shown) || !box.intersect(RectF(shown))) return
        at.mapRect(box)
        words += Word(written, box, under(box, paint.color) ?: return)
    }

    /** Null where nothing of the word is in the picture. */
    private fun under(box: RectF, color: Int): Double? {
        val seen = ArrayList<Double>()
        val met = HashMap<Int, Double>()
        for (px in box.left.toInt().coerceAtLeast(0)..box.right.toInt().coerceAtMost(bitmap.width - 1)) {
            for (py in box.top.toInt().coerceAtLeast(0)..box.bottom.toInt().coerceAtMost(bitmap.height - 1)) {
                seen += bitmap.getPixel(px, py).let { ground -> met.getOrPut(ground) { contrast(over(color, ground), ground) } }
            }
        }
        // The least thirtieth is left out: a star behind a word is smaller than any of its letters.
        return seen.sorted().let { it.getOrNull(it.size / 30) }
    }

    /** Whether [word] touches a night's sleep on its arc, or the moon or the sun that stand on it. They may be drawn after it. */
    fun onTheArc(word: Word): Boolean = bands.any { band ->
        val box = word.box
        val across = generateSequence(box.left) { it + 1 }.takeWhile { it < box.right }.toList() + box.right
        val down = generateSequence(box.top) { it + 1 }.takeWhile { it < box.bottom }.toList() + box.bottom
        val rim = across.flatMap { listOf(it to box.top, it to box.bottom) } + down.flatMap { listOf(box.left to it, box.right to it) }
        val onBand = rim.any { (x, y) ->
            hypot(x - band.x, y - band.y) in band.inner..band.outer && Math.floorMod(Math.toDegrees(atan2(y - band.y, x - band.x).toDouble()).roundToInt() - band.start.roundToInt(), 360) <= band.sweep
        }
        val middle = (band.inner + band.outer) / 2
        onBand || discs.any { disc -> abs(hypot(disc.x - band.x, disc.y - band.y) - middle) < 1.5f && rim.any { (x, y) -> hypot(x - disc.x, y - disc.y) < disc.radius } }
    }

    override fun drawArc(oval: RectF, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) {
        // The empty path has no shade along it, and is faint enough to be written on.
        if (paint.style == Paint.Style.STROKE && paint.shader != null) {
            @Suppress("DEPRECATION")
            getMatrix(at)
            val box = RectF(oval).also(at::mapRect)
            val half = at.mapRadius(paint.strokeWidth) / 2
            bands += Band(box.centerX(), box.centerY(), box.width() / 2 - half, box.width() / 2 + half, startAngle, sweepAngle)
        }
        super.drawArc(oval, startAngle, sweepAngle, useCenter, paint)
    }

    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
        @Suppress("DEPRECATION")
        getMatrix(at)
        val middle = floatArrayOf(cx, cy).also(at::mapPoints)
        discs += Disc(middle[0], middle[1], at.mapRadius(radius))
        super.drawCircle(cx, cy, radius, paint)
    }

    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        read(text, 0, text.length, x, y, paint)
        super.drawText(text, x, y, paint)
    }

    override fun drawText(text: String, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
        read(text, start, end, x, y, paint)
        super.drawText(text, start, end, x, y, paint)
    }

    override fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
        read(text, start, end, x, y, paint)
        super.drawText(text, start, end, x, y, paint)
    }

    override fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: Paint) {
        read(String(text), index, index + count, x, y, paint)
        super.drawText(text, index, count, x, y, paint)
    }

    override fun drawTextRun(text: CharArray, index: Int, count: Int, contextIndex: Int, contextCount: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) {
        read(String(text), index, index + count, x, y, paint)
        super.drawTextRun(text, index, count, contextIndex, contextCount, x, y, isRtl, paint)
    }

    override fun drawTextRun(text: CharSequence, start: Int, end: Int, contextStart: Int, contextEnd: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) {
        read(text, start, end, x, y, paint)
        super.drawTextRun(text, start, end, contextStart, contextEnd, x, y, isRtl, paint)
    }
}
