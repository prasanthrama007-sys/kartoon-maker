package com.kartoonmaker.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kartoonmaker.app.anim.Animator
import com.kartoonmaker.app.anim.Cam
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.Rig
import com.kartoonmaker.app.model.SceneObject
import com.kartoonmaker.app.render.Handle
import com.kartoonmaker.app.render.Overlay
import com.kartoonmaker.app.render.ViewXf
import kotlinx.coroutines.delay

enum class Sheet { NONE, CAST, PROPS, SCENE, AUDIO, LAYERS, LOOK, EXPORT }

@Composable
fun EditorScreen(vm: EditorVM) {
    var sheet by remember { mutableStateOf(Sheet.NONE) }

    // Playback clock
    LaunchedEffect(vm.playing) {
        while (vm.playing) { withFrameNanos { vm.tick() } }
    }
    // Toast-like messages
    LaunchedEffect(vm.message) { if (vm.message != null) { delay(2200); vm.message = null } }

    Box(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.displayCutout)) {
        Row(Modifier.fillMaxSize()) {
            LeftRail(vm, onOpen = { sheet = it })
            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(vm, onExport = { sheet = Sheet.EXPORT })
                Stage(vm, Modifier.weight(1f).fillMaxWidth().testTag("stage"))
                Timeline(vm, Modifier.fillMaxWidth())
            }
            if (vm.selected != null && !vm.playing) {
                Inspector(vm, onEditLook = { sheet = Sheet.LOOK }, modifier = Modifier.width(210.dp).fillMaxHeight())
            }
        }
        vm.message?.let { msg ->
            Box(Modifier.align(Alignment.TopCenter).padding(top = 56.dp).clip(RoundedCornerShape(20.dp))
                .background(Color(0xEE000000)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(msg, color = Color.White, fontSize = 14.sp)
            }
        }
        vm.busy?.let { b ->
            Box(Modifier.fillMaxSize().background(Color(0x88000000)), contentAlignment = Alignment.Center) {
                Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.width(14.dp)); Text(b, color = Color.White)
                }
            }
        }
    }

    when (sheet) {
        Sheet.CAST -> CastDialog(vm) { sheet = Sheet.NONE }
        Sheet.PROPS -> PropsDialog(vm) { sheet = Sheet.NONE }
        Sheet.SCENE -> SceneDialog(vm) { sheet = Sheet.NONE }
        Sheet.AUDIO -> AudioDialog(vm) { sheet = Sheet.NONE }
        Sheet.LAYERS -> LayersDialog(vm) { sheet = Sheet.NONE }
        Sheet.LOOK -> LookDialog(vm) { sheet = Sheet.NONE }
        Sheet.EXPORT -> ExportDialog(vm) { sheet = Sheet.NONE }
        Sheet.NONE -> {}
    }
}

@Composable
private fun LeftRail(vm: EditorVM, onOpen: (Sheet) -> Unit) {
    Column(Modifier.width(64.dp).fillMaxHeight().background(Panel).verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        RailButton("←", "Home") { vm.close() }
        Spacer(Modifier.height(6.dp))
        RailButton("🧍", "Cast") { onOpen(Sheet.CAST) }
        RailButton("🌳", "Props") { onOpen(Sheet.PROPS) }
        RailButton("🏞", "Scene") { onOpen(Sheet.SCENE) }
        RailButton("🎙", "Audio") { onOpen(Sheet.AUDIO) }
        RailButton("📚", "Layers") { onOpen(Sheet.LAYERS) }
    }
}

@Composable
private fun RailButton(icon: String, label: String, onClick: () -> Unit) {
    Column(Modifier.width(60.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 19.sp, color = Color.White)
        Text(label, fontSize = 11.sp, color = TextDim)
    }
}

@Composable
private fun TopBar(vm: EditorVM, onExport: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(40.dp).background(Panel).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(vm.p.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Bg).padding(3.dp)) {
            for (t in Tool.entries) {
                val on = vm.tool == t
                Text(t.label, color = if (on) Color.White else TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) Accent else Color.Transparent)
                        .clickable { vm.tool = t }.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        SmallBtn("↶", enabled = vm.canUndo) { vm.undo() }
        SmallBtn("↷", enabled = vm.canRedo) { vm.redo() }
        Spacer(Modifier.width(8.dp))
        Text("Export", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Accent).clickable(onClick = onExport)
                .padding(horizontal = 14.dp, vertical = 8.dp))
    }
}

@Composable
fun SmallBtn(label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.padding(2.dp).size(34.dp).clip(RoundedCornerShape(9.dp))
        .background(if (active) Accent else PanelHi)
        .clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = if (enabled) Color.White else Color(0x55FFFFFF), fontSize = 17.sp)
    }
}

@Composable
private fun Stage(vm: EditorVM, modifier: Modifier) {
    var activeHandle by remember { mutableStateOf<Handle?>(null) }
    Canvas(modifier.pointerInput(vm.tool) { stageGestures(vm) { activeHandle = it } }) {
        // Reading these states inside the draw block redraws on every change.
        val f = vm.frame
        @Suppress("UNUSED_VARIABLE") val r = vm.rev
        val pr = vm.project ?: return@Canvas
        drawIntoCanvas { c ->
            vm.renderer.render(c.nativeCanvas, size.width, size.height, pr, f,
                overlay = if (vm.playing) null else Overlay(vm.selectedId, vm.tool == Tool.POSE, activeHandle))
        }
    }
}

private suspend fun PointerInputScope.stageGestures(vm: EditorVM, setHandle: (Handle?) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (vm.playing) vm.stop()
        val pr = vm.project ?: return@awaitEachGesture
        val cam0 = vm.camera()
        val v = ViewXf(size.width.toFloat(), size.height.toFloat(), cam0)
        val frame = vm.frameInt.toFloat()
        var mode = 0 // 0 nothing, 1 handle, 2 move object, 3 camera
        var handle: Handle? = null
        var target: SceneObject? = null
        if (vm.tool == Tool.CAMERA) {
            mode = 3
        } else {
            val sel = vm.selected
            if (vm.tool == Tool.POSE && sel is CharacterObj) {
                handle = vm.renderer.hitHandle(sel, Animator.keyedState(sel, frame), v, down.position.x, down.position.y, 30.dp.toPx())
            }
            if (handle != null) {
                mode = 1; target = sel
            } else {
                val hit = vm.renderer.hitObject(pr, frame, v.wx(down.position.x), v.wy(down.position.y))
                if (hit != null) { vm.selectedId = hit.id; target = hit; mode = 2 } else vm.selectedId = null
            }
        }
        setHandle(handle)
        vm.beginEdit()
        val ws: ObjState? = target?.let { Animator.keyedState(it, frame) }
        var camX = cam0.cx
        var camY = cam0.cy
        var camZ = cam0.zoom

        fun commitObj() {
            val t = target ?: return
            val s = ws ?: return
            Animator.upsertKey(t, vm.frameInt, s.copy())
            vm.touch()
        }

        while (true) {
            val ev = awaitPointerEvent()
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
                val zoom = ev.calculateZoom()
                val rot = ev.calculateRotation()
                val pan = ev.calculatePan()
                when (mode) {
                    3 -> {
                        camZ = (camZ * zoom).coerceIn(0.6f, 4f)
                        camX -= pan.x / (v.base * camZ); camY -= pan.y / (v.base * camZ)
                        vm.setCamera(Cam(camX, camY, camZ))
                    }
                    1, 2 -> ws?.let { s ->
                        s.scale = (s.scale * zoom).coerceIn(0.15f, 10f)
                        s.rot += rot
                        s.x += pan.x / v.s; s.y += pan.y / v.s
                        commitObj()
                    }
                }
                ev.changes.forEach { it.consume() }
            } else {
                val ch = pressed[0]
                val d: Offset = ch.position - ch.previousPosition
                if (d != Offset.Zero) {
                    when (mode) {
                        3 -> {
                            camX -= d.x / (v.base * camZ); camY -= d.y / (v.base * camZ)
                            vm.setCamera(Cam(camX, camY, camZ))
                        }
                        2 -> ws?.let { s -> s.x += d.x / v.s; s.y += d.y / v.s; commitObj() }
                        1 -> {
                            val s = ws ?: break
                            val c = target as? CharacterObj ?: break
                            applyHandle(c, s, handle!!, v.wx(ch.position.x), v.wy(ch.position.y), d.x / v.s, d.y / v.s)
                            commitObj()
                        }
                    }
                }
                ch.consume()
            }
        }
        setHandle(null)
        vm.endEdit()
        vm.touch()
    }
}

private fun applyHandle(c: CharacterObj, s: ObjState, h: Handle, wx: Float, wy: Float, dx: Float, dy: Float) {
    val lens = Rig.lengths(c.style)
    val lx = Rig.toLocalX(s, wx)
    val ly = Rig.toLocalY(s, wy)
    when (h) {
        Handle.ROOT -> { s.x += dx; s.y += dy }
        Handle.CHEST -> Rig.pointBone(s.angles, s.rot, lens, Rig.TORSO, lx, ly)
        Handle.HEAD -> Rig.pointBone(s.angles, s.rot, lens, Rig.HEAD, lx, ly)
        Handle.ELBOW_B -> Rig.pointBone(s.angles, s.rot, lens, Rig.UARM_B, lx, ly)
        Handle.ELBOW_F -> Rig.pointBone(s.angles, s.rot, lens, Rig.UARM_F, lx, ly)
        Handle.KNEE_B -> Rig.pointBone(s.angles, s.rot, lens, Rig.THIGH_B, lx, ly)
        Handle.KNEE_F -> Rig.pointBone(s.angles, s.rot, lens, Rig.THIGH_F, lx, ly)
        Handle.HAND_B -> Rig.ik2(s.angles, s.rot, lens, Rig.UARM_B, Rig.FARM_B, lx, ly)
        Handle.HAND_F -> Rig.ik2(s.angles, s.rot, lens, Rig.UARM_F, Rig.FARM_F, lx, ly)
        Handle.FOOT_B -> Rig.ik2(s.angles, s.rot, lens, Rig.THIGH_B, Rig.SHIN_B, lx, ly)
        Handle.FOOT_F -> Rig.ik2(s.angles, s.rot, lens, Rig.THIGH_F, Rig.SHIN_F, lx, ly)
    }
}
