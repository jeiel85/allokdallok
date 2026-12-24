package com.jeiel85.allokdallok.core

/**
 * One picture being painted. A cell takes only the colour its number names, so nothing is ever painted wrong.
 * What is painted in one stroke of the finger is taken back together. [log] is an earlier [Painting.log].
 */
class Painting(val picture: Picture, log: String = "") {
    private val done_ = BooleanArray(picture.cells.size)
    private val strokes = ArrayList<ArrayList<Int>>()
    private val remaining = IntArray(picture.colours.size + 1) { picture.count(it) }

    init {
        // A log is used only when every cell in it could have been painted, stroke by stroke.
        val ok = log.split(",").filter { it.isNotEmpty() }.all { part ->
            stroke(); part.split(".").all { c -> c.toIntOrNull()?.let { it in picture.cells.indices && paint(it, picture.cells[it]) } == true }
        }
        // What is painted from now on is a stroke of its own, not more of the last one read.
        if (ok) stroke() else reset()
    }

    fun reset() { done_.fill(false); strokes.clear(); for (k in remaining.indices) remaining[k] = picture.count(k) }

    fun painted(cell: Int) = done_[cell]
    /** How many cells are still to be painted, in one colour or in all. */
    fun left(colour: Int) = remaining.getOrElse(colour) { 0 }.let { if (colour == 0) 0 else it }
    val left get() = (1 until remaining.size).sumOf { remaining[it] }
    val done get() = left == 0
    /** How many strokes have painted something. */
    val count get() = strokes.count { it.isNotEmpty() }
    val log get() = strokes.filter { it.isNotEmpty() }.joinToString(",") { it.joinToString(".") }

    /** Begins a stroke: what is painted from now on, until the next stroke begins, is taken back together. */
    fun stroke() { if (strokes.isEmpty() || strokes.last().isNotEmpty()) strokes += ArrayList<Int>() }

    /** Paints [cell] with [colour]. False for a cell that is none, bare paper, a cell of another colour, or one painted already. */
    fun paint(cell: Int, colour: Int): Boolean {
        if (cell !in done_.indices || colour == 0 || picture.cells[cell] != colour || done_[cell]) return false
        if (strokes.isEmpty()) strokes += ArrayList<Int>()
        done_[cell] = true; remaining[colour]--; strokes.last() += cell
        return true
    }

    /**
     * Takes the last stroke back, and gives the cells it had painted; null when there is none, or the picture is done.
     * What is painted after that is a stroke of its own, also when the finger that made the stroke taken back is still down.
     */
    fun undo(): List<Int>? {
        if (done) return null
        while (strokes.isNotEmpty() && strokes.last().isEmpty()) strokes.removeAt(strokes.size - 1)
        if (strokes.isEmpty()) return null
        val last = strokes.removeAt(strokes.size - 1)
        for (cell in last) { done_[cell] = false; remaining[picture.cells[cell]]++ }
        stroke()
        return last
    }

    /** A cell to paint next with [colour]: the first, row by row, that is not painted yet; of the lowest colour with cells left when that colour is used up. Null when the picture is done. */
    fun hint(colour: Int): Int? {
        val k = if (left(colour) > 0) colour else (1 until remaining.size).firstOrNull { remaining[it] > 0 } ?: return null
        return picture.cells.indices.first { picture.cells[it] == k && !done_[it] }
    }

    /** Paints the cell [hint] names, as a stroke of its own, and gives it. */
    fun help(colour: Int): Int? = hint(colour)?.also { stroke(); paint(it, picture.cells[it]); stroke() }
}
