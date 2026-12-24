package com.jeiel85.allokdallok.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.allokdallok.core.Picture
import kotlin.math.floor

/** The desk a picture is painted on: what lies around the sheet, and its ink. The sheet itself is always white, so that colours look as they are. */
class Desk(val name: String, ground: Long, ink: Long) { val ground = Color(ground); val ink = Color(ink); val sheet = Color(0xFFFFFDFA) }
val DESKS = listOf(Desk("살구", 0xFFF8EADB, 0xFF4A3A2E), Desk("하늘", 0xFFE3EEF6, 0xFF2B3A4B), Desk("풀빛", 0xFFE6F0DF, 0xFF2F4132), Desk("연보라", 0xFFECE6F5, 0xFF3A3150))
val Picture.desk get() = DESKS[(number - 1) % DESKS.size]
fun Picture.colour(number: Int) = Color(colours[number - 1])
/** The ink a number or a mark is written in on top of a colour: dark on light colours, white on dark ones. */
fun onColour(colour: Color) = if (colour.luminance() > .5f) Color(0xFF2B2B2B) else Color.White
private fun writing() = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
private val shared = writing()
private val DIGITS = "0123456789".toCharArray()

/** Where the cells of [picture] stand: on a grid of cells [cell] wide whose top left corner is [origin]. */
class Lay private constructor(val picture: Picture, val cell: Float, private val origin: Offset) {
    /** The grid in the middle of [area], no cell of it wider than [most]. A split screen can leave no room at all; the cells are then small, never of no size. */
    constructor(picture: Picture, area: Rect, most: Float) : this(picture, minOf(area.width / picture.wide, area.height / picture.tall, most).coerceAtLeast(3f), area)
    private constructor(picture: Picture, cell: Float, area: Rect) : this(picture, cell, Offset(area.center.x - cell * picture.wide / 2, area.center.y - cell * picture.tall / 2))
    /** This lay on its way to [other], [t] of the way there. */
    fun towards(other: Lay, t: Float) = Lay(picture, cell + (other.cell - cell) * t, origin + (other.origin - origin) * t)

    val sheet get() = Rect(origin, Size(cell * picture.wide, cell * picture.tall))
    fun corner(c: Int) = origin + Offset((c % picture.wide) * cell, (c / picture.wide) * cell)
    fun middle(c: Int) = corner(c) + Offset(cell / 2, cell / 2)
    /** The cell under [at], if any. */
    fun cellAt(at: Offset): Int? {
        val x = floor((at.x - origin.x) / cell).toInt(); val y = floor((at.y - origin.y) / cell).toInt()
        return if (x in 0 until picture.wide && y in 0 until picture.tall) y * picture.wide + x else null
    }
}

/** The sheet the picture is painted on. */
fun DrawScope.sheet(lay: Lay, desk: Desk) {
    val r = lay.sheet.inflate(lay.cell * .35f); val round = CornerRadius(lay.cell * .5f)
    drawRoundRect(desk.ink.copy(alpha = .08f), r.topLeft + Offset(0f, lay.cell * .12f), r.size, round)
    drawRoundRect(desk.sheet, r.topLeft, r.size, round)
}

/**
 * The cells of the picture. A painted cell has its colour, growing to its size while [grown] of it is below 1; a cell not painted yet shows its number,
 * and a tint of its colour when that is the colour the brush carries ([chosen]). The lines between cells are drawn [lines] strong: they go when the picture is done.
 */
fun DrawScope.cells(lay: Lay, desk: Desk, painted: (Int) -> Boolean, grown: (Int) -> Float, chosen: Int, lines: Float, paint: Paint = shared) {
    val picture = lay.picture; val cell = lay.cell; val whole = Size(cell + .6f, cell + .6f)
    paint.textSize = cell * .46f; val down = -(paint.ascent() + paint.descent()) / 2
    for (c in picture.cells.indices) {
        val n = picture.cells[c]; if (n == 0) continue
        val corner = lay.corner(c); val colour = picture.colour(n)
        if (painted(c)) {
            val g = grown(c)
            if (g >= 1f) drawRect(colour, corner, whole) else {
                // The colour spreads from the middle of the cell, a little past its size and back.
                val s = (.4f + .6f * g + .28f * kotlin.math.sin(g * kotlin.math.PI.toFloat())).coerceAtMost(1.12f)
                drawRect(androidx.compose.ui.graphics.lerp(desk.sheet, colour, .3f), corner, whole)
                drawRoundRect(colour, lay.middle(c) - Offset(cell * s / 2, cell * s / 2), Size(cell * s, cell * s), CornerRadius(cell * .3f * (1f - g)))
            }
        } else if (n == chosen) drawRect(androidx.compose.ui.graphics.lerp(desk.sheet, colour, .34f), corner, whole)
    }
    if (lines > 0f) {
        val line = desk.ink.copy(alpha = .13f * lines); val width = (cell * .03f).coerceIn(1f, 3f)
        for (c in picture.cells.indices) if (picture.cells[c] > 0) drawRect(line, lay.corner(c), Size(cell, cell), style = Stroke(width))
        drawIntoCanvas { canvas ->
            for (c in picture.cells.indices) {
                val n = picture.cells[c]; if (n == 0 || painted(c)) continue
                paint.color = desk.ink.copy(alpha = (if (n == chosen) .95f else .5f) * lines).toArgb()
                val m = lay.middle(c); canvas.nativeCanvas.drawText(DIGITS, n % 10, 1, m.x, m.y + down, paint)
            }
        }
    }
}

/** A picture all painted, for the album. */
fun portrait(picture: Picture, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val lay = Lay(picture, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .1f), side.toFloat())
        drawRect(picture.desk.ground); sheet(lay, picture.desk)
        cells(lay, picture.desk, { true }, { 1f }, 0, 0f, writing())
    }
}
