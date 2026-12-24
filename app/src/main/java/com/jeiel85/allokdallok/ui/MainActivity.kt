package com.jeiel85.allokdallok.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.allokdallok.core.Painting
import com.jeiel85.allokdallok.core.Picture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("picture", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val painting = remember(number) { Painting(Picture(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) DESKS[0] else painting.picture.desk
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (painting.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(painting, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("picture", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("한 칸씩 칠하다 보면 그림이 돼요.", "번호만 따라가면 틀릴 일이 없어요.", "빈칸이 줄어드는 걸 보는 게 좋아요.", "색이 모이면 모양이 보여요.", "오늘도 그림 한 장을 채웠어요.")

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float, val hue: Int)

@Composable
private fun Play(painting: Painting, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val picture = painting.picture; val desk = picture.desk; val kinds = picture.colours.size; val total = picture.count
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(painting.done) }
    // The colour the brush carries: at first the lowest that still has cells to paint.
    var chosen by remember { mutableIntStateOf((1..kinds).firstOrNull { painting.left(it) > 0 } ?: 1) }
    // What is drawn runs a little behind what has happened: how far every painted cell has grown to its size yet.
    val grown = remember { FloatArray(picture.cells.size) { 1f } }
    val motes = remember { ArrayList<Mote>() }
    // When a cell last sounded: a stroke over a row of cells does not sound every one of them at once.
    val sounded = remember { longArrayOf(0L) }
    // How tall the panel of a finished picture is, and how far the picture has moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (painting.done) 1f else 0f) }
    // How tall the bars at the top and at the bottom really are: large type makes them taller than reckoned.
    var head by remember { mutableIntStateOf(0) }
    var foot by remember { mutableIntStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the picture only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 16 * px
        // A window lower than this cannot hold the colours and the buttons one above the other under the top bar.
        val low = !wide && h / px < 300
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        // Under the picture stand the colours to choose from, and under them the bar of tools.
        val top = maxOf(bar, head.toFloat()); val below = maxOf(bar + 72 * px, foot.toFloat())
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap).deflate(8 * px) else Rect(gap, top + 8 * px, w - gap, h - below - 12 * px).deflate(8 * px)
        val lay = remember(w, h, head, foot) { Lay(picture, area, 48 * px) }
        // A stroke goes on over a picture that changes its place under it (the window is turned, or a bar grows): the gesture always asks for the picture as it lies now.
        val board by androidx.compose.runtime.rememberUpdatedState(lay)
        // Where the finished picture lies: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel, head, foot) { if (!wide && panel > 0 && h - panel - top - 16 * px >= area.height * .45f) Lay(picture, Rect(gap, top + 8 * px, w - gap, h - panel - 12 * px).deflate(8 * px), 48 * px) else null }

        /** A cell has just been painted: its colour spreads, and a colour that is used up hands the brush to the next one that is not. */
        fun spread(cell: Int) {
            grown[cell] = 0f; version++
            val now = System.nanoTime(); if (now - sounded[0] > 50_000_000L) { sounded[0] = now; sound.place(total - painting.left); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            if (painting.left(chosen) == 0) (1 until kinds).map { (chosen - 1 + it) % kinds + 1 }.firstOrNull { painting.left(it) > 0 }?.let { chosen = it }
        }
        /** Paints one cell in its own colour, whatever the brush carries: what a screen reader does with a cell. */
        fun dab(cell: Int) {
            val n = picture.cells[cell]; if (n == 0 || painting.done || painting.painted(cell)) return
            chosen = n; painting.stroke()
            if (painting.paint(cell, n)) { spread(cell); save(painting.log) } else version++
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var drawing = false
                for (c in grown.indices) if (grown[c] < 1f) { drawing = true; grown[c] = minOf(1f, grown[c] + dt / .24f) }
                // The picture is drawn anew only while something on it moves.
                if (drawing || finished || motes.isNotEmpty()) time += dt
                if (!finished && painting.done && !drawing) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 24 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, -8 * px + Random.nextFloat() * h * .4f), Offset((Random.nextFloat() - .5f) * 22 * px, (18 + Random.nextFloat() * 26) * px), 1f, (2.5f + Random.nextFloat() * 2.5f) * px, Random.nextFloat() * 6f, Random.nextInt(kinds))
            }
        }

        Canvas(Modifier.fillMaxSize().pointerInput(px) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished || painting.done) return@awaitEachGesture
                val first = board.cellAt(down.position) ?: return@awaitEachGesture
                // The whole stroke paints with the colour it began with, also when that colour is used up on the way.
                down.consume(); painting.stroke(); val colour = chosen
                var any = false; var moved = false; var taken = false; var last = down.position
                fun brush(cell: Int) { if (painting.paint(cell, colour)) { any = true; spread(cell) } }
                brush(first)
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        // A touch that the system takes away comes as a lift already used up.
                        if (!change.pressed && change.isConsumed) taken = true
                        // Every cell between the last place of the finger and this one is brushed, however fast the finger moves.
                        val to = change.position; val steps = ((to - last).getDistance() / (board.cell * .3f)).toInt().coerceIn(1, 240)
                        for (i in 1..steps) board.cellAt(last + (to - last) * (i / steps.toFloat()))?.let { if (it != first) moved = true; brush(it) }
                        last = to; change.consume()
                        if (!change.pressed) break
                    }
                } finally {
                    if (any) save(painting.log)
                    // A tap on a cell of another colour takes that colour up, so that the next tap paints it.
                    else if (!moved && !taken) picture.cells[first].let { n -> if (n > 0 && n != colour && !painting.painted(first)) { chosen = n; version++; sound.tok(.08f) } }
                }
            }
        }) {
            time; version
            val seen = if (above != null && rise > 0f) lay.towards(above, rise * rise * (3 - 2 * rise)) else lay
            sheet(seen, desk)
            cells(seen, desk, { painting.painted(it) }, { grown[it] }, if (finished) 0 else chosen, if (finished) 1f - rise else 1f)
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(picture.colour(f.hue + 1).copy(alpha = .9f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.2f + f.beat) * 6 * px, 0f)) }
        }
        // The picture as a screen reader meets it: the sheet, and every cell by its row and column with the number of its colour. A cell can be painted from there.
        val done = if (version >= 0) total - painting.left else 0
        val saying = if (finished) "${picture.number}번째 그림 ${picture.name}, 다 칠했어요" else "${picture.number}번째 그림, 가로 ${picture.wide}칸 세로 ${picture.tall}칸, 칸 ${total}개 가운데 ${done}개를 칠했어요"
        // The cells are told of inside the sheet they belong to. Side by side with it they would hide it from a screen reader wherever no cell is blank:
        // a thing a screen reader can act on counts as at least a fingertip wide, and a sheet full of such cells lies under them altogether.
        lay.sheet.let { m ->
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(m.left.roundToInt(), m.top.roundToInt()) }.size((m.width / px).dp, (m.height / px).dp).semantics { contentDescription = saying }) {
                if (version >= 0 && !finished) {
                    val spot = lay.cell * .8f
                    for (c in picture.cells.indices) {
                        val n = picture.cells[c]; if (n == 0) continue
                        val wet = painting.painted(c); val words = "${c / picture.wide + 1}행 ${c % picture.wide + 1}열, ${n}번 색, " + if (wet) "칠함" else "아직"
                        Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((lay.middle(c).x - spot / 2 - m.left).roundToInt(), (lay.middle(c).y - spot / 2 - m.top).roundToInt()) }.size((spot / px).dp).semantics {
                            contentDescription = words
                            // A painted cell has nothing left to do.
                            if (!wet) onClick("칠하기") { dab(c); true }
                        })
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { head = it.height }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${picture.number}번째 그림", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = desk.ink, maxLines = 1, softWrap = false)
                Text(if (finished) "${picture.name} · ${desk.name}" else "${done}/${total}칸 · ${desk.name}", color = desk.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", desk.ink, setSound)
            Tool(Icons.Outlined.GridView, "칠한 그림 보기", desk.ink, album)
        }
        // The colours and the bar of tools stand in one column: where large type makes them taller, they grow upwards together.
        if (!finished) Column(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).onSizeChanged { if (!wide) foot = it.height }) {
            // A window too low for the colours above the buttons, a sliver of a split screen, has them side by side, without the words.
            val chips: @Composable (Modifier) -> Unit = { place -> Row(place.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                for (n in 1..kinds) {
                    val left = if (version >= 0) painting.left(n) else 0; val colour = picture.colour(n); val on = n == chosen && left > 0
                    val words = "${n}번 색, " + (if (left == 0) "다 칠함" else "${left}칸 남음") + if (on) ", 고름" else ""
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = left > 0, onClickLabel = "이 색 고르기") { chosen = n; version++; sound.tok(.08f) }.semantics(mergeDescendants = true) { contentDescription = words }.padding(horizontal = 4.dp, vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(if (on) 46.dp else 38.dp).clip(CircleShape).background(colour.copy(alpha = if (left == 0) .3f else 1f)).border(if (on) 3.dp else 1.dp, desk.ink.copy(alpha = if (on) 1f else .22f), CircleShape), contentAlignment = Alignment.Center) {
                                Text(if (left == 0) "✓" else "$n", color = if (left == 0) desk.ink else onColour(colour), fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(if (left == 0) " " else "$left", color = desk.ink, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
                    }
                }
            } }
            val tools: @Composable () -> Unit = {
                Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", desk.ink) {
                    if (painting.undo() != null) { if (painting.left(chosen) == 0) (1..kinds).firstOrNull { painting.left(it) > 0 }?.let { chosen = it }; version++; save(painting.log); sound.tok(.18f) }
                }
                Tool(Icons.Outlined.Lightbulb, "한 칸 칠해 주기", desk.ink) { painting.help(chosen)?.let { cell -> chosen = picture.cells[cell]; spread(cell); save(painting.log) } }
            }
            if (low) Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) { chips(Modifier.weight(1f)); tools() }
            else {
                chips(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    // The words stay for the whole picture: a bar that grew lower at the first cell painted would move the picture under the finger.
                    Text(if (picture.number == 1) "아래에서 색을 고르고, 같은 번호 칸을 누르거나 문질러 칠해요" else if (picture.number == 2) "다른 번호 칸을 누르면 그 색이 골라져요" else "",
                        Modifier.weight(1f).padding(start = 4.dp), color = desk.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    tools()
                }
            }
        }
        // The panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (h / px >= 320) (top / px).dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(desk.ground.copy(alpha = .94f)).padding(24.dp)) {
                Text("${picture.name}\n다 칠했어요", color = desk.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("칸 ${total}개를 ${kinds}가지 색으로 채웠어요. " + WORDS[picture.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = desk.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(desk.ink, desk.ground)) { Text("다음 그림으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Desk, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 칠한 그림이\n없어요" else "다 칠한 그림\n${done}장", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Picture, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Picture(i).let { it to portrait(it) } } }
            val light = card?.first?.desk ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 그림" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text(card?.first?.let { "${i}번째 · ${it.name}" } ?: "${i}번째", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Desk) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
