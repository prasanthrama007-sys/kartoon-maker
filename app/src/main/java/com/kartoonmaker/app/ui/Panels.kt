package com.kartoonmaker.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.kartoonmaker.app.anim.Animator
import com.kartoonmaker.app.anim.Poses
import com.kartoonmaker.app.model.BackgroundKind
import com.kartoonmaker.app.model.BodyKind
import com.kartoonmaker.app.model.Cast
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.CharacterStyle
import com.kartoonmaker.app.model.Eyes
import com.kartoonmaker.app.model.HairStyle
import com.kartoonmaker.app.model.Mouth
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.PropKind
import com.kartoonmaker.app.model.PropObj
import com.kartoonmaker.app.model.SAMPLE_RATE
import com.kartoonmaker.app.model.STAGE_H
import com.kartoonmaker.app.model.STAGE_W
import com.kartoonmaker.app.render.BackgroundArt
import com.kartoonmaker.app.render.CharacterArt
import com.kartoonmaker.app.render.PropArt

// ---------------------------------------------------------------- previews

fun characterPreview(style: CharacterStyle, st: ObjState? = null): ImageBitmap {
    val b = Bitmap.createBitmap(160, 240, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    val s = st?.copy()?.apply { x = 80f; y = 140f; scale = 0.95f; rot = 0f } ?: ObjState(x = 80f, y = 140f, scale = 0.95f)
    s.y = 230f - com.kartoonmaker.app.model.Rig.HIP_TO_FOOT * s.scale * style.height
    CharacterArt.draw(c, s, style)
    return b.asImageBitmap()
}

fun propPreview(kind: PropKind): ImageBitmap {
    val b = Bitmap.createBitmap(160, 130, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    val r = PropArt.bounds(kind, android.graphics.RectF())
    val s = minOf(140f / r.width(), 115f / r.height())
    val o = PropObj(kind = kind, color = PropArt.defaultColor(kind), text = if (kind == PropKind.BUBBLE) "Hi!" else "")
    PropArt.draw(c, o, ObjState(x = 80f - (r.centerX()) * s, y = 122f, scale = s))
    return b.asImageBitmap()
}

fun backgroundPreview(kind: BackgroundKind, color: Int): ImageBitmap {
    val b = Bitmap.createBitmap(192, 108, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    c.scale(192f / STAGE_W, 108f / STAGE_H)
    BackgroundArt.draw(c, kind, color, null)
    return b.asImageBitmap()
}

// ---------------------------------------------------------------- shared bits

@Composable
fun PanelDialog(title: String, onDismiss: () -> Unit, widthDp: Int = 620, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(widthDp.dp).fillMaxHeight(0.92f).clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Close") }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { content() }
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    Text(label, color = if (selected) Color.White else TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(2.dp).clip(RoundedCornerShape(14.dp))
            .background(if (selected) Accent else PanelHi).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp))
}

@Composable
fun Section(title: String) {
    Text(title.uppercase(), color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Palette(selected: Int, onPick: (Int) -> Unit) {
    FlowRow {
        for (col in Cast.palette) {
            Box(Modifier.padding(3.dp).size(26.dp).clip(CircleShape).background(Color(col))
                .border(if (col == selected) 3.dp else 1.dp, if (col == selected) Color.White else Color(0x55FFFFFF), CircleShape)
                .clickable { onPick(col) })
        }
    }
}

// ---------------------------------------------------------------- inspector

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Inspector(vm: EditorVM, onEditLook: () -> Unit, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val r = vm.rev
    val o = vm.selected ?: return
    val st = Animator.keyedState(o, vm.frameInt.toFloat())
    Column(modifier.background(Panel).verticalScroll(rememberScrollState()).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(o.displayName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("✕", color = TextDim, modifier = Modifier.clickable { vm.selectedId = null }.padding(6.dp))
        }
        FlowRow {
            Chip("Flip", st.flip) { vm.modifyState { it.flip = !it.flip } }
            Chip("Copy") { vm.duplicateSelected() }
            Chip("Delete") { vm.deleteSelected() }
            Chip("Front") { vm.moveLayer(true) }
            Chip("Back") { vm.moveLayer(false) }
        }
        Section("Size & turn")
        FlowRow {
            Chip("−") { vm.modifyState { it.scale = (it.scale / 1.1f).coerceAtLeast(0.15f) } }
            Chip("+") { vm.modifyState { it.scale = (it.scale * 1.1f).coerceAtMost(10f) } }
            Chip("⟲") { vm.modifyState { it.rot -= 5f } }
            Chip("⟳") { vm.modifyState { it.rot += 5f } }
            Chip("Upright") { vm.modifyState { it.rot = 0f } }
        }
        if (o is CharacterObj) {
            Section("Eyes")
            FlowRow { for (e in Eyes.entries) Chip(e.name.lowercase().replace('_', ' '), st.eyes == e) { vm.modifyState { it.eyes = e } } }
            Section("Mouth")
            FlowRow { for (m in Mouth.entries) Chip(m.name.lowercase(), st.mouth == m) { vm.modifyState { it.mouth = m } } }
            Section("Poses")
            FlowRow {
                for ((name, angles) in Poses.presets) Chip(name) { vm.modifyState { it.angles = angles.copyOf() } }
            }
            FlowRow {
                Chip("Copy pose") { vm.copyPose() }
                Chip("Paste pose") { vm.pastePose() }
                Chip("Auto walk 2s") { vm.edit { Poses.autoWalk(o, vm.frameInt, vm.p.fps * 2, vm.p.fps) } }
            }
            Section("Character")
            FlowRow {
                Chip("Edit look") { onEditLook() }
                Chip("Clear lip-sync") { vm.clearLipSync() }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Auto blink", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Switch(checked = o.autoBlink, onCheckedChange = { v -> vm.edit { o.autoBlink = v } })
            }
        }
        if (o is PropObj) {
            Section("Colour")
            Palette(o.color) { c -> vm.edit { o.color = c } }
            if (o.kind == PropKind.BUBBLE || o.kind == PropKind.SIGN) {
                Section("Text")
                var text by remember(o.id) { mutableStateOf(o.text) }
                OutlinedTextField(value = text, onValueChange = { text = it; vm.edit { o.text = it } }, modifier = Modifier.fillMaxWidth())
            }
        }
        Section("Keyframes")
        Text("Change anything and a key is saved at the playhead. Move the playhead and change it again to animate.",
            color = TextDim, fontSize = 11.sp)
        FlowRow {
            Chip("Clear all keys") { vm.clearKeys() }
            Chip("Hide", !o.visible) { vm.edit { o.visible = !o.visible } }
        }
    }
}

// ---------------------------------------------------------------- dialogs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CastDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val previews = remember { Cast.presets.map { it to characterPreview(it) } }
    PanelDialog("Add a character", onDismiss) {
        FlowRow {
            for ((style, img) in previews) {
                Column(Modifier.padding(6.dp).width(110.dp).clip(RoundedCornerShape(12.dp)).background(PanelHi)
                    .clickable { vm.addCharacter(style); onDismiss() }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(img, style.name, Modifier.size(96.dp, 144.dp))
                    Text(style.name, color = Color.White, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        Text("Tip: after adding, use “Edit look” to change colours, hair and size.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(6.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PropsDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val previews = remember { PropKind.entries.map { it to propPreview(it) } }
    PanelDialog("Add a prop", onDismiss) {
        FlowRow {
            for ((k, img) in previews) {
                Column(Modifier.padding(6.dp).width(110.dp).clip(RoundedCornerShape(12.dp)).background(PanelHi)
                    .clickable { vm.addProp(k); onDismiss() }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(img, k.label, Modifier.size(96.dp, 78.dp))
                    Text(k.label, color = Color.White, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val p = vm.p
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) { vm.importBackground(uri); onDismiss() }
    }
    val previews = remember(p.bgColor) {
        BackgroundKind.entries.filter { it != BackgroundKind.IMAGE }.map { it to backgroundPreview(it, p.bgColor) }
    }
    PanelDialog("Background", onDismiss, widthDp = 680) {
        FlowRow {
            for ((k, img) in previews) {
                Column(Modifier.padding(6.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (p.background == k) Accent else PanelHi)
                    .clickable { vm.setBackground(k) }.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(img, k.label, Modifier.size(144.dp, 81.dp).clip(RoundedCornerShape(8.dp)))
                    Text(k.label, color = Color.White, fontSize = 12.sp)
                }
            }
        }
        Section("Plain colour")
        Palette(p.bgColor) { vm.setBackground(BackgroundKind.PLAIN, it) }
        Section("Your own picture")
        Button(onClick = { picker.launch("image/*") }) { Text("Choose image from phone") }
        Section("Camera")
        Text("Use the Camera tool at the top: drag to pan and pinch to zoom. Each change saves a camera key at the playhead.",
            color = TextDim, fontSize = 12.sp)
        Row { OutlinedButton(onClick = { vm.clearCamera() }) { Text("Reset all camera moves") } }
    }
}

@Composable
fun LayersDialog(vm: EditorVM, onDismiss: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val r = vm.rev
    PanelDialog("Layers (top is in front)", onDismiss, widthDp = 460) {
        if (vm.p.objects.isEmpty()) Text("Nothing on stage yet.", color = TextDim)
        for (o in vm.p.objects.asReversed()) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp))
                .background(if (o.id == vm.selectedId) Accent else PanelHi)
                .clickable { vm.selectedId = o.id; onDismiss() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (o is CharacterObj) "🧍" else "📦", fontSize = 18.sp)
                Spacer(Modifier.width(8.dp))
                Text(o.displayName, color = Color.White, modifier = Modifier.weight(1f))
                Text("${o.keys.size} keys", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Spacer(Modifier.width(10.dp))
                Text(if (o.visible) "👁" else "—", color = Color.White, modifier = Modifier.clickable { vm.edit { o.visible = !o.visible } }.padding(4.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LookDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val c = vm.selected as? CharacterObj ?: run { onDismiss(); return }
    @Suppress("UNUSED_VARIABLE") val r = vm.rev
    var part by remember { mutableStateOf(0) }
    val s = c.style
    val preview = remember(vm.rev) { characterPreview(s) }
    PanelDialog("Edit look", onDismiss, widthDp = 700) {
        Row {
            Image(preview, null, Modifier.size(120.dp, 180.dp).clip(RoundedCornerShape(12.dp)).background(PanelHi))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                var name by remember(c.id) { mutableStateOf(s.name) }
                OutlinedTextField(value = name, onValueChange = { name = it; vm.edit { s.name = it } }, label = { Text("Name") }, singleLine = true)
                Section("Type")
                FlowRow {
                    Chip("Human", s.kind == BodyKind.HUMAN) { vm.edit { s.kind = BodyKind.HUMAN } }
                    Chip("Robot", s.kind == BodyKind.ROBOT) { vm.edit { s.kind = BodyKind.ROBOT } }
                }
                Section("Hair")
                FlowRow { for (h in HairStyle.entries) Chip(h.name.lowercase(), s.hairStyle == h) { vm.edit { s.hairStyle = h } } }
                FlowRow {
                    Chip("Glasses", s.glasses) { vm.edit { s.glasses = !s.glasses } }
                    Chip("Beard", s.beard) { vm.edit { s.beard = !s.beard } }
                    Chip("Lipstick", s.lipstick) { vm.edit { s.lipstick = !s.lipstick } }
                }
            }
        }
        Section("Colours")
        val parts = listOf("Skin", "Hair", "Shirt", "Pants", "Shoes")
        FlowRow { parts.forEachIndexed { i, n -> Chip(n, part == i) { part = i } } }
        val current = when (part) { 0 -> s.skin; 1 -> s.hair; 2 -> s.shirt; 3 -> s.pants; else -> s.shoes }
        Palette(current) { col ->
            vm.edit { when (part) { 0 -> s.skin = col; 1 -> s.hair = col; 2 -> s.shirt = col; 3 -> s.pants = col; else -> s.shoes = col } }
        }
        Section("Height  ${"%.2f".format(s.height)}")
        Slider(value = s.height, valueRange = 0.6f..1.25f, onValueChange = { v -> s.height = v; vm.touch() },
            onValueChangeFinished = { vm.edit { } })
        Section("Build  ${"%.2f".format(s.width)}")
        Slider(value = s.width, valueRange = 0.75f..1.4f, onValueChange = { v -> s.width = v; vm.touch() },
            onValueChangeFinished = { vm.edit { } })
    }
}

private fun displayName(ctx: android.content.Context, uri: Uri): String {
    return try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0).substringBeforeLast('.') else null
        } ?: "Audio"
    } catch (e: Exception) { "Audio" }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val r = vm.rev
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) vm.importAudio(uri, displayName(ctx, uri))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startRecording() else vm.message = "Microphone permission is needed to record"
    }
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(vm.recording) {
        while (vm.recording) { level = vm.micLevel(); kotlinx.coroutines.delay(60) }
        level = 0f
    }
    val fps = vm.p.fps
    PanelDialog("Audio & lip-sync", { vm.stopRecording(); onDismiss() }, widthDp = 680) {
        Text("New audio is placed at the playhead (${vm.frameInt / fps}s). Drag clips on the timeline to move them.",
            color = TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { picker.launch("audio/*") }, enabled = !vm.recording) { Text("Import audio file") }
            Spacer(Modifier.width(10.dp))
            if (!vm.recording) {
                OutlinedButton(onClick = {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.startRecording()
                    else permission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("🎙 Record voice") }
            } else {
                Button(onClick = { vm.stopRecording() }) { Text("■ Stop recording") }
                Spacer(Modifier.width(10.dp))
                LinearProgressIndicator(progress = { level.coerceIn(0f, 1f) }, modifier = Modifier.width(140.dp))
            }
        }
        Section("Clips")
        if (vm.p.audio.isEmpty()) Text("No audio yet.", color = TextDim)
        val chars = vm.p.objects.filterIsInstance<CharacterObj>()
        for (clip in vm.p.audio.toList()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(PanelHi).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clip.name, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("starts %.1fs · %.1fs long".format(clip.startFrame / fps.toFloat(), clip.lengthSamples / SAMPLE_RATE.toFloat()),
                        color = TextDim, fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volume", color = TextDim, fontSize = 12.sp)
                    Slider(value = clip.volume, valueRange = 0f..2f, onValueChange = { clip.volume = it; vm.touch() },
                        onValueChangeFinished = { vm.edit { } }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    TextButton(onClick = { vm.edit { clip.startFrame = vm.frameInt } }) { Text("Move to playhead") }
                    TextButton(onClick = { vm.removeClip(clip.id) }) { Text("Delete") }
                }
                if (chars.isNotEmpty()) {
                    Text("Lip-sync this clip to:", color = TextDim, fontSize = 12.sp)
                    FlowRow { for (ch in chars) Chip(ch.style.name) { vm.lipSync(clip.id, ch.id) } }
                }
            }
        }
    }
}

@Composable
fun ExportDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val state = vm.exportState
    PanelDialog("Export video", { if (state !is ExportState.Running) { vm.dismissExport(); onDismiss() } }, widthDp = 520) {
        when (state) {
            is ExportState.Idle -> {
                Text("Saves an MP4 with all characters, camera moves and audio to Movies/KartoonMaker.", color = TextDim)
                Text("Length: %.1f s at %d fps".format(vm.p.durationFrames / vm.p.fps.toFloat(), vm.p.fps), color = Color.White,
                    modifier = Modifier.padding(vertical = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { vm.export(1280, 720) }) { Text("HD 720p") }
                    Button(onClick = { vm.export(1920, 1080) }) { Text("Full HD 1080p") }
                }
            }
            is ExportState.Running -> {
                Text("Rendering… ${(state.progress * 100).toInt()}%", color = Color.White)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { vm.cancelExport() }) { Text("Cancel") }
            }
            is ExportState.Done -> {
                Text("Saved to Movies/KartoonMaker ✅", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val uri = state.uri
                    Button(enabled = uri != null, onClick = {
                        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        try { ctx.startActivity(i) } catch (e: Exception) { vm.message = "No video player found" }
                    }) { Text("Play") }
                    Button(enabled = uri != null, onClick = {
                        val i = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(i, "Share cartoon"))
                    }) { Text("Share") }
                    OutlinedButton(onClick = { vm.dismissExport() }) { Text("Export again") }
                }
            }
            is ExportState.Failed -> {
                Text("Export failed: ${state.message}", color = Color(0xFFFF8A80))
                OutlinedButton(onClick = { vm.dismissExport() }) { Text("Try again") }
            }
        }
    }
}
