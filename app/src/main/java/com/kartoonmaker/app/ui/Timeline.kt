package com.kartoonmaker.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.Mouth
import com.kartoonmaker.app.model.SAMPLE_RATE
import kotlin.math.abs
import kotlin.math.roundToInt

private const val RULER = 22f
private const val LANE = 26f

private fun timeLabel(frame: Int, fps: Int): String {
    val s = frame / fps
    return "%02d:%02d.%02d".format(s / 60, s % 60, frame % fps)
}

@Composable
fun Timeline(vm: EditorVM, modifier: Modifier) {
    var ppfDp by remember { mutableFloatStateOf(9f) } // dp per frame
    val pr = vm.project ?: return
    @Suppress("UNUSED_VARIABLE") val r = vm.rev
    Column(modifier.background(Panel)) {
        // Transport row
        Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallBtn("⏮") { vm.stop(); vm.frame = 0f }
            SmallBtn("◀◆") { vm.stop(); vm.jumpKey(false) }
            SmallBtn(if (vm.playing) "❚❚" else "▶", active = vm.playing) { vm.togglePlay() }
            SmallBtn("◆▶") { vm.stop(); vm.jumpKey(true) }
            SmallBtn("🔁", active = vm.loop) { vm.loop = !vm.loop }
            Spacer(Modifier.width(8.dp))
            Text("${timeLabel(vm.frameInt, pr.fps)}  /  ${timeLabel(pr.durationFrames, pr.fps)}", color = Color.White,
                fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            val sel = vm.selected
            if (sel != null) {
                val hasKey = sel.keys.any { it.frame == vm.frameInt }
                SmallBtn("◆+", active = hasKey) { vm.modifyState { } }
                SmallBtn("◆✕", enabled = hasKey) { vm.deleteKeyAtFrame() }
                SmallBtn("〰") { vm.cycleEasing() }
            }
            Spacer(Modifier.width(6.dp))
            SmallBtn("−s") { vm.setDurationSeconds(pr.durationFrames / pr.fps - 1) }
            SmallBtn("+s") { vm.setDurationSeconds(pr.durationFrames / pr.fps + 1) }
            SmallBtn("🔍−") { ppfDp = (ppfDp / 1.4f).coerceAtLeast(2f) }
            SmallBtn("🔍+") { ppfDp = (ppfDp * 1.4f).coerceAtMost(40f) }
        }
        val density = LocalDensity.current
        val ppf = with(density) { ppfDp.dp.toPx() }
        val labelW = with(density) { 64.dp.toPx() }
        val scroll = rememberScrollState()
        val widthDp = with(density) { (pr.durationFrames * ppf + labelW + 40f).toDp() }

        // Keep the playhead in view while playing.
        LaunchedEffect(vm.frameInt, vm.playing) {
            if (vm.playing) {
                val x = (vm.frame * ppf + labelW).toInt()
                val vw = scroll.viewportSize
                if (vw > 0 && (x > scroll.value + vw - 60 || x < scroll.value)) scroll.scrollTo((x - vw / 4).coerceAtLeast(0))
            }
        }

        Box(Modifier.fillMaxWidth().fillMaxHeight().horizontalScroll(scroll)) {
            Canvas(Modifier.width(widthDp).fillMaxHeight().pointerInput(ppf) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val p = vm.project ?: return@awaitEachGesture
                    val d = density.density
                    val y = down.position.y / d
                    val frameAt = { x: Float -> ((x - labelW) / ppf).roundToInt().coerceIn(0, p.durationFrames) }
                    val f0 = frameAt(down.position.x)
                    // Lanes: ruler, keys, camera, lip-sync, audio clips...
                    val lane = if (y < RULER) -1 else ((y - RULER) / LANE).toInt()
                    vm.stop()
                    val sel = vm.selected
                    val keyHit = if (lane == 0 && sel != null) sel.keys.minByOrNull { abs(it.frame - f0) }?.takeIf { abs(it.frame - f0) * ppf < 22f } else null
                    val clipIndex = lane - 3
                    val clip = p.audio.getOrNull(clipIndex)?.takeIf { c ->
                        val len = (c.lengthSamples.toLong() * p.fps / SAMPLE_RATE).toInt()
                        f0 in c.startFrame..(c.startFrame + len)
                    }
                    if (lane > 2 && clip == null) return@awaitEachGesture // let the row scroll
                    down.consume()
                    vm.beginEdit()
                    if (keyHit == null && clip == null) vm.frame = f0.toFloat()
                    val clipStart0 = clip?.startFrame ?: 0
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        val f = frameAt(ch.position.x)
                        when {
                            keyHit != null -> {
                                if (sel != null && sel.keys.none { it !== keyHit && it.frame == f }) {
                                    keyHit.frame = f; sel.keys.sortBy { it.frame }; vm.frame = f.toFloat()
                                }
                            }
                            clip != null -> clip.startFrame = (clipStart0 + f - f0).coerceAtLeast(0)
                            else -> vm.frame = f.toFloat()
                        }
                        vm.touch()
                        ch.consume()
                    }
                    if (keyHit != null && clip == null && vm.frameInt == f0) vm.frame = keyHit.frame.toFloat()
                    vm.endEdit()
                }
            }) {
                @Suppress("UNUSED_VARIABLE") val rr = vm.rev
                drawTimeline(vm, ppf, labelW, scroll.value.toFloat())
            }
        }
    }
}

private fun DrawScope.drawTimeline(vm: EditorVM, ppf: Float, labelW: Float, scrollX: Float) {
    val p = vm.project ?: return
    val d = density
    val ruler = RULER * d
    val lane = LANE * d
    val fx = { f: Float -> labelW + f * ppf }
    val end = fx(p.durationFrames.toFloat())

    // Lane backgrounds
    val names = mutableListOf("Keys", "Camera", "Lip-sync")
    p.audio.forEach { names.add(it.name) }
    names.forEachIndexed { i, _ ->
        drawRect(if (i % 2 == 0) Color(0xFF2C2446) else Color(0xFF282040), Offset(labelW, ruler + i * lane), Size(end - labelW, lane))
    }
    // Ruler
    drawRect(Color(0xFF1F1934), Offset(0f, 0f), Size(size.width, ruler))
    val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9B2D3.toInt(); textSize = 10f * d }
    val step = when { ppf * p.fps < 60 * d -> p.fps * 2; else -> p.fps }
    drawIntoCanvas { c ->
        var f = 0
        while (f <= p.durationFrames) {
            val x = fx(f.toFloat())
            if (f % step == 0) c.nativeCanvas.drawText("${f / p.fps}s", x + 3 * d, ruler - 6 * d, text)
            f += p.fps
        }
    }
    var f = 0
    val tick = if (ppf < 4 * d) p.fps / 4 else 1
    while (f <= p.durationFrames) {
        val x = fx(f.toFloat())
        val big = f % p.fps == 0
        if (big || ppf >= 4 * d || f % tick == 0) {
            drawLine(Color(if (big) 0xFF8A82AA else 0xFF4A4266), Offset(x, if (big) 2 * d else ruler * 0.6f), Offset(x, ruler), 1f * d)
        }
        f += tick.coerceAtLeast(1)
    }

    // Keys lane
    val sel = vm.selected
    val ky = ruler + lane / 2
    sel?.keys?.forEach { k ->
        val x = fx(k.frame.toFloat())
        diamond(x, ky, 7 * d, if (k.frame == vm.frameInt) Color.White else Accent)
    }
    // Camera lane
    val cy = ruler + lane * 1.5f
    p.cameraKeys.forEach { k -> diamond(fx(k.frame.toFloat()), cy, 6 * d, Color(0xFF45C8FF)) }
    // Lip-sync lane
    (sel as? CharacterObj)?.lipSync?.let { ls ->
        val top = ruler + lane * 2 + 4 * d
        for (i in ls.indices) {
            val k = ls[i]
            if (k.mouth == Mouth.REST || k.mouth == Mouth.M) continue
            val nx = if (i + 1 < ls.size) fx(ls[i + 1].frame.toFloat()) else fx(k.frame + 1f)
            val col = when (k.mouth) { Mouth.A -> Color(0xFFFF7A45); Mouth.O -> Color(0xFFFFC857); Mouth.E -> Color(0xFF4CD964); else -> Color(0xFF45C8FF) }
            drawRect(col, Offset(fx(k.frame.toFloat()), top), Size((nx - fx(k.frame.toFloat())).coerceAtLeast(1f), lane - 8 * d))
        }
    }
    // Audio clips with waveforms
    p.audio.forEachIndexed { i, clip ->
        val top = ruler + lane * (3 + i) + 2 * d
        val h = lane - 4 * d
        val lenFrames = (clip.lengthSamples.toLong() * p.fps / SAMPLE_RATE).toFloat()
        val x0 = fx(clip.startFrame.toFloat())
        drawRoundRect(Color(0xFF3B6EA8), Offset(x0, top), Size(lenFrames * ppf, h), CornerRadius(5 * d))
        val peaks = vm.waveforms[clip.id]
        if (peaks != null) {
            val mid = top + h / 2
            val stride = (1f / ppf * 2).coerceAtLeast(1f).toInt()
            var k = 0
            while (k < peaks.size) {
                val x = x0 + k * ppf
                val a = (peaks[k] * clip.volume).coerceAtMost(1f) * h * 0.48f
                drawLine(Color(0xFFBFE3FF), Offset(x, mid - a), Offset(x, mid + a), (ppf * 0.7f).coerceIn(1f, 4f * d))
                k += stride
            }
        }
    }
    // Lane labels (stick to the left edge while scrolling)
    drawRect(Color(0xFF1F1934), Offset(scrollX, ruler), Size(labelW, names.size * lane))
    drawIntoCanvas { c ->
        names.forEachIndexed { i, n ->
            val t = if (n.length > 9) n.take(8) + "…" else n
            c.nativeCanvas.drawText(t, scrollX + 6 * d, ruler + i * lane + lane / 2 + 4 * d, text)
        }
    }
    // Playhead
    val px = fx(vm.frame)
    drawLine(Color(0xFFFF4D6D), Offset(px, 0f), Offset(px, size.height), 2f * d)
    val tri = Path().apply { moveTo(px - 6 * d, 0f); lineTo(px + 6 * d, 0f); lineTo(px, 8 * d); close() }
    drawPath(tri, Color(0xFFFF4D6D))
}

private fun DrawScope.diamond(x: Float, y: Float, r: Float, color: Color) {
    val path = Path().apply { moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close() }
    drawPath(path, Color(0xFF15111F))
    val inner = Path().apply { moveTo(x, y - r + 2f); lineTo(x + r - 2f, y); lineTo(x, y + r - 2f); lineTo(x - r + 2f, y); close() }
    drawPath(inner, color)
}
