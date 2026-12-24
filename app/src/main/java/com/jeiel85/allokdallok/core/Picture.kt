package com.jeiel85.allokdallok.core

import kotlin.random.Random

/**
 * Picture [number]: a grid of cells, each to be painted in the colour its number names.
 * The first pictures are drawn by hand ([DRAWN]); after them the number seeds a pattern, the same for everyone:
 * thirteen cells each way, alike in all four quarters and across both slants, in four or five colours of one palette.
 */
class Picture(val number: Int) {
    val name: String
    val wide: Int
    val tall: Int
    /** The colours, the first for cells numbered 1. */
    val colours: List<Long>
    /** For every cell, row by row, the number of its colour, or 0 where the paper stays bare. */
    val cells: IntArray

    init {
        val drawn = DRAWN.getOrNull(number - 1)
        if (drawn != null) {
            name = drawn.name; colours = drawn.colours; tall = drawn.rows.size; wide = drawn.rows[0].length
            cells = IntArray(wide * tall) { drawn.rows[it / wide][it % wide].let { c -> if (c == '.') 0 else c - 'a' + 1 } }
        } else {
            name = "무늬 ${number - DRAWN.size}"; wide = SIDE; tall = SIDE
            var made: Pair<List<Long>, IntArray>? = null; var turn = 0
            while (made == null) made = pattern(Random(number * 7919L + 151 + turn++ * 47L))
            colours = made.first; cells = made.second
        }
    }

    /** How many cells are to be painted, in all or in one colour. */
    val count get() = cells.count { it > 0 }
    fun count(colour: Int) = cells.count { it == colour }

    private fun pattern(random: Random): Pair<List<Long>, IntArray>? {
        val palette = PALETTES[random.nextInt(PALETTES.size)].shuffled(random); val kinds = 4 + random.nextInt(2)
        // Rings round the middle take a colour each; most cells follow their ring, the others go their own way, alike in all eight places a cell has.
        val half = SIDE / 2; val ring = IntArray(half + 1) { 1 + random.nextInt(kinds) }; val cells = IntArray(SIDE * SIDE)
        for (i in 0..half) for (j in i..half) {
            val colour = if (random.nextFloat() < .6f) ring[j] else 1 + random.nextInt(kinds)
            for ((x, y) in listOf(i to j, j to i)) for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) cells[(half + sy * y) * SIDE + half + sx * x] = colour
        }
        // Every colour is there, in more than a cell or two, and none takes over the picture.
        if ((1..kinds).any { k -> cells.count { it == k }.let { it < 4 || it > cells.size * 55 / 100 } }) return null
        return palette.take(kinds) to cells
    }

    companion object {
        const val SIDE = 13
        private val PALETTES = listOf(
            listOf(0xFFE76F51, 0xFFF4A261, 0xFFE9C46A, 0xFF2A9D8F, 0xFF264653),
            listOf(0xFFF28482, 0xFFF6BD60, 0xFF84A59D, 0xFFF5CAC3, 0xFF5C6B8A),
            listOf(0xFF6D597A, 0xFFB56576, 0xFFE56B6F, 0xFFEAAC8B, 0xFF355070),
            listOf(0xFF606C38, 0xFFDDA15E, 0xFFBC6C25, 0xFFA3B18A, 0xFF3A4A2A),
            listOf(0xFF3D5A80, 0xFF98C1D9, 0xFFEE6C4D, 0xFFF2CC8F, 0xFF293241),
            listOf(0xFF9B7FE0, 0xFFF7A8C4, 0xFFF6D365, 0xFF7BCFB5, 0xFF5A9BD8),
        )
    }
}
