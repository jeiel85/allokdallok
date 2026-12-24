package com.jeiel85.allokdallok

import com.jeiel85.allokdallok.core.DRAWN
import com.jeiel85.allokdallok.core.Painting
import com.jeiel85.allokdallok.core.Picture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test fun theDrawnPicturesAreWhatTheirRowsSay() {
        assertEquals(30, DRAWN.size); assertEquals(DRAWN.size, DRAWN.map { it.name }.distinct().size)
        for ((i, drawn) in DRAWN.withIndex()) {
            val picture = Picture(i + 1); val what = "picture ${i + 1} ${drawn.name}"
            // Small pictures first: nine cells each way, then eleven, then thirteen.
            val side = if (i < 4) 9 else if (i < 14) 11 else 13
            assertEquals(what, side, drawn.rows.size); assertTrue(what, drawn.rows.all { it.length == side })
            assertEquals(what, side, picture.wide); assertEquals(what, side, picture.tall); assertEquals(side * side, picture.cells.size)
            assertEquals(drawn.name, picture.name); assertEquals(drawn.colours, picture.colours)
            // Every letter names one of the colours, and every colour is used; from two colours to six.
            assertTrue(what, drawn.colours.size in 2..6); assertEquals(what, drawn.colours.size, drawn.colours.distinct().size)
            val letters = drawn.rows.joinToString("").toSet() - '.'
            assertEquals(what, (0 until drawn.colours.size).map { 'a' + it }.toSet(), letters)
            for (y in 0 until side) for (x in 0 until side) assertEquals(what, drawn.rows[y][x].let { if (it == '.') 0 else it - 'a' + 1 }, picture.cells[y * side + x])
            assertEquals(what, drawn.rows.sumOf { row -> row.count { it != '.' } }, picture.count); assertTrue(what, picture.count >= side * side * 3 / 10)
            assertEquals(what, picture.count, (1..picture.colours.size).sumOf { picture.count(it) }); assertEquals(0, picture.count(picture.colours.size + 1))
            // The colours are full colours, none of them see-through.
            assertTrue(what, drawn.colours.all { it ushr 24 == 0xFFL })
        }
    }

    @Test fun afterTheDrawnPicturesComePatternsAlikeInEveryQuarter() {
        val seen = HashSet<String>()
        for (n in DRAWN.size + 1..DRAWN.size + 400) {
            val p = Picture(n); val s = Picture.SIDE; val what = "picture $n"
            assertEquals("무늬 ${n - DRAWN.size}", p.name); assertEquals(s, p.wide); assertEquals(s, p.tall); assertEquals(s * s, p.cells.size)
            assertTrue(what, p.colours.size in 4..5); assertEquals(what, p.colours.size, p.colours.distinct().size)
            // No paper is left bare, every colour has its cells, and none has most of them.
            assertTrue(what, p.cells.all { it in 1..p.colours.size }); assertEquals(s * s, p.count)
            assertTrue(what, (1..p.colours.size).all { p.count(it) >= 4 && p.count(it) <= s * s * 55 / 100 })
            for (y in 0 until s) for (x in 0 until s) {
                val c = p.cells[y * s + x]
                assertEquals(what, c, p.cells[y * s + (s - 1 - x)]); assertEquals(what, c, p.cells[(s - 1 - y) * s + x]); assertEquals(what, c, p.cells[x * s + y])
            }
            assertTrue(Picture(n).cells.contentEquals(p.cells)); assertEquals(p.colours, Picture(n).colours)
            seen += p.cells.joinToString("") + p.colours
        }
        assertTrue("${seen.size} different patterns of 400", seen.size >= 395)
    }

    @Test fun aCellTakesOnlyItsOwnColour() {
        val picture = Picture(2); val painting = Painting(picture)   // the apple: four colours
        assertEquals(picture.count, painting.left); assertEquals(0, painting.count); assertFalse(painting.done)
        val red = picture.cells.indexOf(1); val leaf = picture.cells.indexOf(3); val bare = picture.cells.indexOf(0)
        assertFalse(painting.paint(red, 2)); assertFalse(painting.paint(red, 3)); assertFalse(painting.paint(red, 0)); assertFalse(painting.painted(red))
        assertFalse(painting.paint(bare, 0)); assertFalse(painting.paint(bare, 1)); assertFalse(painting.paint(-1, 1)); assertFalse(painting.paint(picture.cells.size, 1)); assertFalse(painting.paint(red, 9))
        assertEquals("", painting.log)
        assertTrue(painting.paint(red, 1)); assertTrue(painting.painted(red)); assertFalse(painting.paint(red, 1))
        assertEquals(picture.count(1) - 1, painting.left(1)); assertEquals(picture.count(3), painting.left(3)); assertEquals(picture.count - 1, painting.left)
        assertTrue(painting.paint(leaf, 3)); assertEquals(picture.count(3) - 1, painting.left(3))
        assertEquals(0, painting.left(0)); assertEquals(0, painting.left(5)); assertEquals(0, painting.left(-1))
    }

    @Test fun whatOneStrokePaintedIsTakenBackTogether() {
        val picture = Picture(1); val painting = Painting(picture); val reds = picture.cells.indices.filter { picture.cells[it] == 1 }
        assertNull(painting.undo())
        painting.stroke(); for (c in reds.take(4)) assertTrue(painting.paint(c, 1))
        // A stroke that paints nothing leaves no trace.
        painting.stroke(); painting.stroke(); assertFalse(painting.paint(reds[0], 1)); assertEquals(1, painting.count)
        painting.stroke(); assertTrue(painting.paint(reds[4], 1)); assertTrue(painting.paint(reds[5], 1))
        assertEquals(2, painting.count); assertEquals(reds.take(4).joinToString(".") + "," + reds[4] + "." + reds[5], painting.log)
        assertEquals(listOf(reds[4], reds[5]), painting.undo()); assertFalse(painting.painted(reds[4])); assertTrue(painting.painted(reds[3])); assertEquals(picture.count(1) - 4, painting.left(1))
        assertEquals(reds.take(4), painting.undo()); assertEquals(picture.count, painting.left); assertEquals("", painting.log); assertNull(painting.undo())
        // What is painted after a stroke was taken back does not join the stroke before it.
        val mid = Painting(picture); mid.stroke(); mid.paint(reds[0], 1); mid.stroke(); mid.paint(reds[1], 1)
        assertEquals(listOf(reds[1]), mid.undo()); assertTrue(mid.paint(reds[2], 1)); assertEquals(2, mid.count); assertEquals("${reds[0]},${reds[2]}", mid.log)
        assertEquals(listOf(reds[2]), mid.undo()); assertTrue(mid.painted(reds[0]))
        // Without a stroke begun, what is painted is a stroke all the same.
        val plain = Painting(picture); assertTrue(plain.paint(reds[0], 1)); assertTrue(plain.paint(reds[1], 1)); assertEquals(1, plain.count); assertEquals(listOf(reds[0], reds[1]), plain.undo())
    }

    @Test fun thePictureIsDoneWhenEveryCellIsPainted() {
        for (n in listOf(1, 6, 22, 31)) {
            val picture = Picture(n); val painting = Painting(picture); val cells = picture.cells.indices.filter { picture.cells[it] > 0 }
            painting.stroke()
            for ((i, c) in cells.withIndex()) { assertFalse("picture $n", painting.done); assertTrue(painting.paint(c, picture.cells[c])); assertEquals(cells.size - i - 1, painting.left) }
            assertTrue(painting.done); assertTrue((1..picture.colours.size).all { painting.left(it) == 0 })
            // A finished picture stays as it is.
            val log = painting.log; assertNull(painting.undo()); assertNull(painting.hint(1)); assertNull(painting.help(1)); assertFalse(painting.paint(cells[0], picture.cells[cells[0]])); assertEquals(log, painting.log)
            painting.reset(); assertEquals(picture.count, painting.left); assertEquals("", painting.log); assertFalse(painting.painted(cells[0]))
        }
    }

    @Test fun helpPaintsTheNextCellOfTheColourRowByRow() {
        val picture = Picture(3); val painting = Painting(picture)   // the mushroom: four colours
        val third = picture.cells.indices.filter { picture.cells[it] == 3 }
        assertEquals(third[0], painting.hint(3)); assertEquals(third[0], painting.help(3)); assertTrue(painting.painted(third[0])); assertEquals(third[1], painting.hint(3))
        // Each cell help paints is a stroke of its own, and so is what is painted after it.
        assertEquals(third[1], painting.help(3)); assertEquals(2, painting.count); assertTrue(painting.paint(third[2], 3)); assertEquals(3, painting.count)
        assertEquals(listOf(third[2]), painting.undo()); assertEquals(listOf(third[1]), painting.undo())
        // A colour that is used up, or is none, hands over to the lowest colour with cells left.
        painting.stroke(); for (c in third) painting.paint(c, 3)
        assertEquals(0, painting.left(3)); assertEquals(picture.cells.indexOf(1), painting.hint(3)); assertEquals(picture.cells.indexOf(1), painting.hint(0)); assertEquals(picture.cells.indexOf(1), painting.hint(7))
        // Help alone finishes the picture, a cell a press.
        val alone = Painting(picture); var presses = 0
        while (!alone.done) { assertNotNull(alone.help(2)); presses++ }
        assertEquals(picture.count, presses); assertEquals(picture.count, alone.count)
    }

    @Test fun whatWasPaintedIsWrittenDownAndReadBack() {
        val picture = Picture(5); val painting = Painting(picture); val cells = picture.cells.indices.filter { picture.cells[it] > 0 }
        painting.stroke(); for (c in cells.take(5)) painting.paint(c, picture.cells[c])
        painting.stroke(); painting.paint(cells[9], picture.cells[cells[9]]); painting.help(4)
        val again = Painting(picture, painting.log)
        assertEquals(painting.log, again.log); assertEquals(painting.left, again.left); assertEquals(3, again.count); assertTrue(cells.all { painting.painted(it) == again.painted(it) })
        // What is painted after a log was read is a stroke of its own.
        assertTrue(again.paint(cells[12], picture.cells[cells[12]])); assertEquals(4, again.count); assertEquals(listOf(cells[12]), again.undo())
        // A log with a cell that could not have been painted, or that is no log at all, is not used.
        val bare = picture.cells.indexOf(0)
        for (bad in listOf("$bare", "${cells[0]}.${cells[0]}", "${cells[0]},${cells[0]}", "${picture.cells.size}", "-1", "a", "${cells[0]}..${cells[1]}", "${cells[0]}.", "1;2", "${cells[0]}.x")) {
            val fresh = Painting(picture, bad); assertEquals(bad, "", fresh.log); assertEquals(bad, picture.count, fresh.left); assertFalse(fresh.painted(cells[0]))
        }
        assertEquals("", Painting(picture, "").log); assertEquals("${cells[0]}", Painting(picture, ",${cells[0]},,").log)
        // The log of a finished picture reads back as finished.
        val whole = Painting(picture); whole.stroke(); for (c in cells) whole.paint(c, picture.cells[c])
        assertTrue(Painting(picture, whole.log).done); assertEquals(1, Painting(picture, whole.log).count)
    }
}
