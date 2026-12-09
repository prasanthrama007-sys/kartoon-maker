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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kartoonmaker.app.model.AudioClip
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.Easing
import com.kartoonmaker.app.model.Mouth
import com.kartoonmaker.app.model.SAMPLE_RATE
import com.kartoonmaker.app.model.SceneObject
import kotlin.math.abs
import kotlin.math.floor

private const val RULER_DP = 18f
private const val ROW_DP = 26f
private const val LABEL_DP = 86f

/** One horizontal row of frame cells. */
private sealed class TRow {
    data object Camera : TRow()
    class Obj(val o: SceneObject) : TRow()
    class Audio(val clip: AudioClip) : TRow()
}

private fun rows(vm: EditorVM): List<TRow> {
    val p = vm.project ?: return emptyList()
    return listOf<TRow>(TRow.Camera) + p.objects.asReversed().map { TRow.Obj(it) } + p.audio.map { TRow.Audio(it) }
}

private fun timeLabel(frame: Int, fps: Int): String {
    val s = frame / fps
    return "%02d:%02d.%02d".format(s / 60, s % 60, frame % fps)
}

@Composable
fun Timeline(vm: EditorVM, modifier: Modifier) {
    var cellDp by remember { mutableFloatStateOf(16f) }
    // 0 = transport only, 1 = 3 rows, 2 = 6 rows
    var rowsMode by remember { mutableIntStateOf(1) }
    val pr = vm.project ?: return
    @Suppress("UNUSED_VARIABLE") val r = vm.rev
    val sel = vm.selected
    Column(modifier.background(Panel)) {
        // ---- transport ----
        Row(Modifier.fillMaxWidth().height(40.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SmallBtn("⏮") { vm.stop(); vm.frame = 0f }
            SmallBtn("|◀") { vm.step(-1) }
            SmallBtn(if (vm.playing) "❚❚" else "▶", active = vm.playing) { vm.togglePlay() }
            SmallBtn("▶|") { vm.step(1) }
            SmallBtn("🔁", active = vm.loop) { vm.loop = !vm.loop }
            Spacer(Modifier.width(8.dp))
            Column {
                Text("Frame ${vm.frameInt + 1} / ${pr.durationFrames}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                Text(timeLabel(vm.frameInt, pr.fps) + " · ${pr.fps} fps", color = TextDim, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            }
            Spacer(Modifier.width(10.dp))
            if (sel != null) {
                val posed = sel.keys.any { it.frame == vm.frameInt }
                SmallBtn("◆", active = posed) { vm.modifyState { } }
                SmallBtn("◇", enabled = posed) { vm.deleteKeyAtFrame() }
                SmallBtn("+▯") { vm.insertFrame() }
                SmallBtn("−▯") { vm.deleteFrame() }
                SmallBtn("⧉") { vm.copyFrame() }
                SmallBtn("📋") { vm.pasteFrame() }
                SmallBtn("〰") { vm.cycleEasing() }
                Spacer(Modifier.width(6.dp))
            }
            SmallBtn("−s") { vm.setDurationSeconds(pr.durationFrames / pr.fps - 1) }
            SmallBtn("+s") { vm.setDurationSeconds(pr.durationFrames / pr.fps + 1) }
            SmallBtn(if (rowsMode == 2) "▾" else "▴") { rowsMode = (rowsMode + 1) % 3 }
            SmallBtn("🔍−") { cellDp = (cellDp / 1.35f).coerceAtLeast(4f) }
            SmallBtn("🔍+") { cellDp = (cellDp * 1.35f).coerceAtMost(48f) }
        }

        if (rowsMode == 0) return@Column
        val density = LocalDensity.current
        val cell = with(density) { cellDp.dp.toPx() }
        val labelW = with(density) { LABEL_DP.dp.toPx() }
        val hs = rememberScrollState()
        val totalW = with(density) { (pr.durationFrames * cell + labelW + 60f).toDp() }

        // Keep the playhead visible while playing or stepping.
        LaunchedEffect(vm.frameInt) {
            val x = (vm.frameInt * cell + labelW).toInt()
            val vw = hs.viewportSize
            if (vw > 0 && (x + cell > hs.value + vw - 20 || x < hs.value + labelW)) {
                hs.scrollTo((x - labelW.toInt() - vw / 3).coerceAtLeast(0))
            }
        }

        // ---- ruler (drag to scrub) ----
        Canvas(Modifier.fillMaxWidth().height(RULER_DP.dp).horizontalScroll(hs).width(totalW)
            .pointerInput(cell) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val p = vm.project ?: return@awaitEachGesture
                    vm.stop()
                    fun frameAt(x: Float) = floor((x - labelW) / cell).toInt().coerceIn(0, p.durationFrames - 1)
                    vm.frame = frameAt(down.position.x).toFloat(); down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        vm.frame = frameAt(ch.position.x).toFloat(); ch.consume()
                    }
                }
            }) {
            drawRuler(vm, cell, labelW, hs.value.toFloat(), hs.viewportSize.toFloat())
        }

        // ---- rows of frame cells ----
        val rowList = rows(vm)
        val rowsH = with(density) { (rowList.size * ROW_DP).dp }
        Box(Modifier.fillMaxWidth().height((ROW_DP * (if (rowsMode == 2) 6 else 3)).dp).verticalScroll(rememberScrollState())) {
            Canvas(Modifier.horizontalScroll(hs).width(totalW).height(rowsH)
                .pointerInput(cell, rowList.size) { cellGestures(vm, cell, labelW, hs, density.density) }) {
                @Suppress("UNUSED_VARIABLE") val rr = vm.rev
                drawRows(vm, rows(vm), cell, labelW, hs.value.toFloat(), hs.viewportSize.toFloat())
            }
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.cellGestures(
    vm: EditorVM, cell: Float, labelW: Float, hs: ScrollState, d: Float,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val p = vm.project ?: return@awaitEachGesture
        val list = rows(vm)
        val row = list.getOrNull((down.position.y / (ROW_DP * d)).toInt()) ?: return@awaitEachGesture
        val onLabel = down.position.x < hs.value + labelW
        fun frameAt(x: Float) = floor((x - labelW) / cell).toInt().coerceIn(0, p.durationFrames - 1)
        val f0 = frameAt(down.position.x)

        // What can be dragged under the finger?
        val key = (row as? TRow.Obj)?.o?.keys?.firstOrNull { it.frame == f0 }.takeIf { !onLabel }
        val camKey = if (row is TRow.Camera && !onLabel) p.cameraKeys.firstOrNull { it.frame == f0 } else null
        val clip = (row as? TRow.Audio)?.clip?.takeIf { c ->
            val len = (c.lengthSamples.toLong() * p.fps / SAMPLE_RATE).toInt()
            !onLabel && f0 in c.startFrame..(c.startFrame + len)
        }
        if (key != null || camKey != null || clip != null) {
            vm.stop()
            down.consume()
            if (row is TRow.Obj) vm.selectedId = row.o.id
            vm.frame = f0.toFloat()
            vm.beginEdit()
            val clipStart0 = clip?.startFrame ?: 0
            while (true) {
                val ev = awaitPointerEvent()
                val ch = ev.changes.firstOrNull() ?: break
                if (!ch.pressed) break
                val f = frameAt(ch.position.x)
                when {
                    key != null && row is TRow.Obj -> if (row.o.keys.none { it !== key && it.frame == f }) {
                        key.frame = f; row.o.keys.sortBy { it.frame }; vm.frame = f.toFloat()
                    }
                    camKey != null -> if (p.cameraKeys.none { it !== camKey && it.frame == f }) {
                        camKey.frame = f; p.cameraKeys.sortBy { it.frame }; vm.frame = f.toFloat()
                    }
                    clip != null -> clip.startFrame = (clipStart0 + f - f0).coerceAtLeast(0)
                }
                vm.touch()
                ch.consume()
            }
            vm.endEdit()
            vm.touch()
            return@awaitEachGesture
        }

        // Otherwise: a tap selects the row and jumps to that frame; a drag scrolls the timeline.
        val slop = viewConfiguration.touchSlop
        var moved = 0f
        while (true) {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull() ?: return@awaitEachGesture
            if (!ch.pressed) break
            moved += abs(ch.position.x - ch.previousPosition.x) + abs(ch.position.y - ch.previousPosition.y)
            if (moved > slop) return@awaitEachGesture
        }
        vm.stop()
        when (row) {
            is TRow.Obj -> vm.selectedId = row.o.id
            is TRow.Camera -> vm.tool = Tool.CAMERA
            is TRow.Audio -> {}
        }
        if (!onLabel) vm.frame = f0.toFloat()
        vm.touch()
    }
}

private fun DrawScope.drawRuler(vm: EditorVM, cell: Float, labelW: Float, scrollX: Float, viewW: Float) {
    val p = vm.project ?: return
    val d = density
    drawRect(Color(0xFF1F1934), Offset.Zero, size)
    val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9B2D3.toInt(); textSize = 10f * d }
    val every = when {
        cell >= 22 * d -> 1
        cell >= 11 * d -> 2
        cell >= 6 * d -> 5
        else -> p.fps
    }
    val first = ((scrollX - labelW) / cell).toInt().coerceAtLeast(0)
    val last = ((scrollX + viewW) / cell).toInt().coerceAtMost(p.durationFrames - 1)
    drawIntoCanvas { c ->
        for (f in first..last) {
            val x = labelW + f * cell
            val sec = f % p.fps == 0
            if (f % every == 0 || sec) {
                drawLine(Color(if (sec) 0xFF8A82AA else 0xFF4A4266), Offset(x, if (sec) 2 * d else size.height * 0.55f), Offset(x, size.height), d)
                if (f % every == 0) c.nativeCanvas.drawText("${f + 1}", x + 2 * d, size.height - 7 * d, text)
            }
        }
    }
    // playhead marker
    val px = labelW + vm.frameInt * cell
    drawRect(Color(0x66FF4D6D), Offset(px, 0f), Size(cell, size.height))
    drawRect(Color(0xFF1F1934), Offset(scrollX, 0f), Size(labelW, size.height))
    drawIntoCanvas { it.nativeCanvas.drawText("Frame", scrollX + 6 * d, size.height - 7 * d, text) }
}

private fun DrawScope.drawRows(vm: EditorVM, list: List<TRow>, cell: Float, labelW: Float, scrollX: Float, viewW: Float) {
    val p = vm.project ?: return
    val d = density
    val rowH = ROW_DP * d
    val first = ((scrollX - labelW) / cell).toInt().coerceAtLeast(0)
    val last = ((scrollX + viewW) / cell).toInt().coerceAtMost(p.durationFrames - 1)
    val gridLines = cell >= 6 * d
    val cur = vm.frameInt

    list.forEachIndexed { i, row ->
        val top = i * rowH
        val selected = row is TRow.Obj && row.o.id == vm.selectedId
        drawRect(if (selected) Color(0xFF3A2F5E) else if (i % 2 == 0) Color(0xFF2A2342) else Color(0xFF261F3C),
            Offset(labelW, top), Size(p.durationFrames * cell, rowH))
        // empty cell grid
        if (gridLines) for (f in first..last) {
            val x = labelW + f * cell
            drawRect(Color(if (f % p.fps == 0) 0xFF4A4266 else 0xFF342C50), Offset(x, top + 2 * d), Size(1f, rowH - 4 * d))
        }
        when (row) {
            is TRow.Obj -> {
                val keys = row.o.keys
                val color = if (row.o is CharacterObj) Accent else Color(0xFF4CD964)
                // tween / hold spans between posed frames
                for (k in 0 until keys.size - 1) {
                    val a = keys[k]; val b = keys[k + 1]
                    val x0 = labelW + (a.frame + 1) * cell
                    val x1 = labelW + b.frame * cell
                    if (x1 > x0) {
                        val tint = if (a.easing == Easing.STEP) Color(0x557C7896) else color.copy(alpha = 0.28f)
                        drawRect(tint, Offset(x0, top + rowH * 0.38f), Size(x1 - x0, rowH * 0.24f))
                    }
                }
                // posed frames
                for (k in keys) {
                    if (k.frame < first - 1 || k.frame > last + 1) continue
                    val x = labelW + k.frame * cell
                    drawRoundRect(if (k.frame == cur && selected) Color.White else color,
                        Offset(x + 1.5f * d, top + 4 * d), Size((cell - 3 * d).coerceAtLeast(2f), rowH - 8 * d), CornerRadius(3 * d))
                }
                // lip-sync strip along the bottom of character rows
                (row.o as? CharacterObj)?.lipSync?.let { ls ->
                    for (k in ls.indices) {
                        val m = ls[k]
                        if (m.mouth == Mouth.REST || m.mouth == Mouth.M) continue
                        val end = if (k + 1 < ls.size) ls[k + 1].frame else m.frame + 1
                        val col = when (m.mouth) { Mouth.A -> Color(0xFFFFC857); Mouth.O -> Color(0xFFFF7A45); Mouth.E -> Color(0xFF4CD964); else -> Color(0xFF45C8FF) }
                        drawRect(col, Offset(labelW + m.frame * cell, top + rowH - 5 * d), Size((end - m.frame) * cell, 3 * d))
                    }
                }
            }
            is TRow.Camera -> {
                val keys = p.cameraKeys
                for (k in 0 until keys.size - 1) {
                    val x0 = labelW + (keys[k].frame + 1) * cell
                    val x1 = labelW + keys[k + 1].frame * cell
                    if (x1 > x0) drawRect(Color(0x4445C8FF), Offset(x0, top + rowH * 0.38f), Size(x1 - x0, rowH * 0.24f))
                }
                for (k in keys) {
                    val x = labelW + k.frame * cell
                    drawRoundRect(Color(0xFF45C8FF), Offset(x + 1.5f * d, top + 4 * d), Size((cell - 3 * d).coerceAtLeast(2f), rowH - 8 * d), CornerRadius(3 * d))
                }
            }
            is TRow.Audio -> {
                val clip = row.clip
                val lenF = clip.lengthSamples.toFloat() * p.fps / SAMPLE_RATE
                val x0 = labelW + clip.startFrame * cell
                drawRoundRect(Color(0xFF3B6EA8), Offset(x0, top + 3 * d), Size(lenF * cell, rowH - 6 * d), CornerRadius(4 * d))
                vm.waveforms[clip.id]?.let { peaks ->
                    val mid = top + rowH / 2
                    val h = rowH - 10 * d
                    for (k in peaks.indices) {
                        val f = clip.startFrame + k
                        if (f < first || f > last) continue
                        val a = (peaks[k] * clip.volume).coerceAtMost(1f) * h * 0.5f
                        val x = labelW + f * cell + cell / 2
                        drawLine(Color(0xFFBFE3FF), Offset(x, mid - a), Offset(x, mid + a), (cell * 0.6f).coerceIn(1f, 6f * d))
                    }
                }
            }
        }
    }
    // current frame column
    val px = labelW + cur * cell
    drawRect(Color(0x33FF4D6D), Offset(px, 0f), Size(cell, size.height))
    drawRect(Color(0xFFFF4D6D), Offset(px, 0f), Size(cell, size.height), style = Stroke(1.5f * d))

    // sticky row labels
    drawRect(Color(0xFF1F1934), Offset(scrollX, 0f), Size(labelW, size.height))
    val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * d }
    drawIntoCanvas { c ->
        list.forEachIndexed { i, row ->
            val (name, color) = when (row) {
                is TRow.Camera -> "🎥 Camera" to 0xFF45C8FF.toInt()
                is TRow.Obj -> (if (row.o is CharacterObj) "🧍 " else "📦 ") + row.o.displayName to
                    (if (row.o.id == vm.selectedId) 0xFFFFFFFF.toInt() else 0xFFB9B2D3.toInt())
                is TRow.Audio -> "🔊 " + row.clip.name to 0xFFBFE3FF.toInt()
            }
            text.color = color
            val t = if (name.length > 12) name.take(11) + "…" else name
            c.nativeCanvas.drawText(t, scrollX + 6 * d, i * rowH + rowH / 2 + 4 * d, text)
        }
    }
    val sep = Path().apply { moveTo(scrollX + labelW, 0f); lineTo(scrollX + labelW, size.height) }
    drawPath(sep, Color(0xFF4A4266), style = Stroke(d))
}
