package com.kartoonmaker.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kartoonmaker.app.anim.Animator
import com.kartoonmaker.app.anim.Cam
import com.kartoonmaker.app.audio.AudioDecoder
import com.kartoonmaker.app.audio.LipSync
import com.kartoonmaker.app.audio.MicRecorder
import com.kartoonmaker.app.audio.Mixer
import com.kartoonmaker.app.audio.Pcm
import com.kartoonmaker.app.audio.Player
import com.kartoonmaker.app.data.ProjectJson
import com.kartoonmaker.app.data.ProjectRepository
import com.kartoonmaker.app.data.ProjectSummary
import com.kartoonmaker.app.export.VideoExporter
import com.kartoonmaker.app.model.AudioClip
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.CharacterStyle
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.PropKind
import com.kartoonmaker.app.model.PropObj
import com.kartoonmaker.app.model.Rig
import com.kartoonmaker.app.model.SAMPLE_RATE
import com.kartoonmaker.app.model.STAGE_H
import com.kartoonmaker.app.model.STAGE_W
import com.kartoonmaker.app.model.SceneObject
import com.kartoonmaker.app.model.newId
import com.kartoonmaker.app.render.PropArt
import com.kartoonmaker.app.render.Renderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

enum class Tool(val label: String) { POSE("Pose"), MOVE("Move"), CAMERA("Camera") }

sealed class ExportState {
    data object Idle : ExportState()
    data class Running(val progress: Float) : ExportState()
    data class Done(val uri: Uri?, val file: File) : ExportState()
    data class Failed(val message: String) : ExportState()
}

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data object UpToDate : UpdateState()
    data class Available(val latest: com.kartoonmaker.app.data.ReleaseInfo) : UpdateState()
    data class Downloading(val progress: Float) : UpdateState()
    data class Ready(val apk: File) : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

class EditorVM(app: Application) : AndroidViewModel(app) {

    val repo = ProjectRepository(app)
    private val bitmaps = HashMap<String, Bitmap?>()
    val renderer = Renderer { name -> imageFor(name) }

    var projects by mutableStateOf<List<ProjectSummary>>(emptyList())
        private set
    var project by mutableStateOf<Project?>(null)
        private set
    /** Bumped on every change so composables redraw. */
    var rev by mutableIntStateOf(0)
        private set
    var frame by mutableFloatStateOf(0f)
    var selectedId by mutableStateOf<String?>(null)
    var tool by mutableStateOf(Tool.POSE)
    var playing by mutableStateOf(false)
        private set
    var loop by mutableStateOf(false)
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var exportState by mutableStateOf<ExportState>(ExportState.Idle)
        private set
    var recording by mutableStateOf(false)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    val waveforms = mutableStateMapOf<String, FloatArray>()
    var clipboardPose: ObjState? = null
        private set

    private val undo = ArrayDeque<String>()
    private val redo = ArrayDeque<String>()
    private var editStart: String? = null
    private val player = Player()
    private val mic = MicRecorder()
    private var recordFile: String? = null
    private var exportJob: Job? = null
    @Volatile private var exportCancelled = false

    // ---------------- app updates ----------------
    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    var releases by mutableStateOf<List<com.kartoonmaker.app.data.ReleaseInfo>>(emptyList())
        private set

    fun checkUpdates() {
        if (updateState is UpdateState.Checking || updateState is UpdateState.Downloading) return
        updateState = UpdateState.Checking
        viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { com.kartoonmaker.app.data.Updater.releases() }
                releases = list
                val newest = list.firstOrNull { it.apkUrl != null }
                updateState = if (newest != null && newest.build > com.kartoonmaker.app.data.Updater.currentBuild)
                    UpdateState.Available(newest) else UpdateState.UpToDate
            } catch (e: Exception) {
                updateState = UpdateState.Failed("Couldn't reach GitHub. Check your internet connection.")
            }
        }
    }

    fun downloadUpdate() {
        val st = updateState as? UpdateState.Available ?: return
        updateState = UpdateState.Downloading(0f)
        viewModelScope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    com.kartoonmaker.app.data.Updater.download(getApplication(), st.latest) { pr -> updateState = UpdateState.Downloading(pr) }
                }
                updateState = UpdateState.Ready(f)
            } catch (e: Exception) {
                updateState = UpdateState.Failed(e.message ?: "Download failed")
            }
        }
    }

    init {
        refreshList()
        checkUpdates()
    }

    val p: Project get() = project!!
    val frameInt: Int get() = frame.roundToInt()
    val selected: SceneObject? get() = project?.objects?.firstOrNull { it.id == selectedId }

    fun touch() { rev++ }

    private fun imageFor(name: String): Bitmap? {
        val pr = project ?: return null
        return bitmaps.getOrPut(name) {
            val f = repo.file(pr.id, name)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        }
    }

    // ---------------- projects ----------------
    fun refreshList() {
        viewModelScope.launch { projects = withContext(Dispatchers.IO) { repo.list() } }
    }

    fun newProject(name: String) {
        val pr = Project(name = name.ifBlank { "My cartoon" })
        val a = addCharacterTo(pr, com.kartoonmaker.app.model.Cast.presets[0], STAGE_W * 0.35f)
        addCharacterTo(pr, com.kartoonmaker.app.model.Cast.presets[1], STAGE_W * 0.65f).base.flip = true
        repo.save(pr)
        open(pr.id)
        selectedId = a.id
    }

    fun open(id: String) {
        val pr = repo.load(id) ?: run { message = "Could not open project"; return }
        bitmaps.clear(); waveforms.clear(); undo.clear(); redo.clear()
        project = pr
        frame = 0f
        selectedId = null
        updateUndoFlags()
        pr.audio.forEach { loadWaveform(it) }
        touch()
    }

    fun close() {
        stop()
        project?.let { save(it, thumbnail = true) }
        project = null
        refreshList()
    }

    fun deleteProject(id: String) { repo.delete(id); refreshList() }
    fun duplicateProject(id: String) { repo.duplicate(id); refreshList() }
    fun renameProject(id: String, name: String) {
        val pr = repo.load(id) ?: return
        pr.name = name; repo.save(pr); refreshList()
    }

    private fun save(pr: Project, thumbnail: Boolean = false) {
        val json = ProjectJson.toJson(pr)
        val thumb = if (thumbnail) renderer.frameBitmap(pr, frame, 384, 216) else null
        viewModelScope.launch(Dispatchers.IO) {
            val d = repo.dir(pr.id)
            File(d, "project.json").writeText(json)
            thumb?.let { b -> File(d, "thumb.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
        }
    }

    // ---------------- undo / editing ----------------
    fun beginEdit() { if (editStart == null) editStart = ProjectJson.toJson(p) }

    fun endEdit() {
        val before = editStart ?: return
        editStart = null
        val now = ProjectJson.toJson(p)
        if (now == before) return
        undo.addLast(before)
        if (undo.size > 50) undo.removeFirst()
        redo.clear()
        updateUndoFlags()
        p.updatedAt = System.currentTimeMillis()
        save(p)
    }

    inline fun edit(block: () -> Unit) {
        beginEdit(); block(); endEdit(); touch()
    }

    fun undo() {
        val prev = undo.removeLastOrNull() ?: return
        redo.addLast(ProjectJson.toJson(p))
        restore(prev)
    }

    fun redo() {
        val next = redo.removeLastOrNull() ?: return
        undo.addLast(ProjectJson.toJson(p))
        restore(next)
    }

    private fun restore(json: String) {
        project = ProjectJson.fromJson(json)
        if (selected == null) selectedId = null
        updateUndoFlags()
        save(p)
        touch()
    }

    private fun updateUndoFlags() { canUndo = undo.isNotEmpty(); canRedo = redo.isNotEmpty() }

    // ---------------- objects ----------------
    private fun addCharacterTo(pr: Project, style: CharacterStyle, x: Float): CharacterObj {
        val c = CharacterObj(style = style.copy())
        val scale = 2.1f
        c.base = ObjState(x = x, y = STAGE_H * 0.93f - Rig.HIP_TO_FOOT * scale * style.height, scale = scale)
        pr.objects.add(c)
        return c
    }

    fun addCharacter(style: CharacterStyle) = edit {
        val c = addCharacterTo(p, style, STAGE_W / 2 + (p.objects.size % 5 - 2) * 140f)
        selectedId = c.id
    }

    fun addProp(kind: PropKind) = edit {
        val o = PropObj(kind = kind, color = PropArt.defaultColor(kind))
        o.base = when (kind) {
            PropKind.SUN -> ObjState(x = 1650f, y = 320f, scale = 1f)
            PropKind.CLOUD -> ObjState(x = 500f, y = 260f, scale = 1f)
            PropKind.BUBBLE -> ObjState(x = STAGE_W / 2, y = 380f, scale = 1.2f)
            PropKind.BALL, PropKind.BOOK, PropKind.PHONE -> ObjState(x = STAGE_W / 2, y = STAGE_H * 0.93f, scale = 1.6f)
            else -> ObjState(x = STAGE_W / 2, y = STAGE_H * 0.93f, scale = 1f)
        }
        p.objects.add(o)
        selectedId = o.id
    }

    fun deleteSelected() = edit {
        p.objects.removeAll { it.id == selectedId }
        selectedId = null
    }

    fun duplicateSelected() = edit {
        val o = selected ?: return@edit
        val json = org.json.JSONObject(ProjectJson.toJson(Project(name = "tmp").also { it.objects.add(o) }))
        val arr = json.getJSONArray("objects")
        arr.getJSONObject(0).put("id", newId())
        val copy = ProjectJson.fromJson(json.toString()).objects.first()
        copy.base.x += 80f
        copy.keys.forEach { it.state.x += 80f }
        p.objects.add(copy)
        selectedId = copy.id
    }

    fun moveLayer(up: Boolean) = edit {
        val i = p.objects.indexOfFirst { it.id == selectedId }
        if (i < 0) return@edit
        val j = if (up) i + 1 else i - 1
        if (j !in p.objects.indices) return@edit
        val tmp = p.objects[i]; p.objects[i] = p.objects[j]; p.objects[j] = tmp
    }

    /** Applies a change to the selected object's state at the current frame and keys it. */
    fun modifyState(block: (ObjState) -> Unit) = edit {
        val o = selected ?: return@edit
        val st = Animator.keyedState(o, frameInt.toFloat())
        block(st)
        Animator.upsertKey(o, frameInt, st)
    }

    fun deleteKeyAtFrame() = edit {
        selected?.keys?.removeAll { it.frame == frameInt }
    }

    fun clearKeys() = edit {
        val o = selected ?: return@edit
        o.base = Animator.keyedState(o, frameInt.toFloat())
        o.keys.clear()
    }

    fun cycleEasing() = edit {
        val k = selected?.keys?.lastOrNull { it.frame <= frameInt } ?: return@edit
        k.easing = com.kartoonmaker.app.model.Easing.entries[(k.easing.ordinal + 1) % com.kartoonmaker.app.model.Easing.entries.size]
        message = "Motion after this key: ${k.easing.name.lowercase()}"
    }

    fun copyPose() {
        val o = selected ?: return
        clipboardPose = Animator.keyedState(o, frameInt.toFloat())
        message = "Pose copied"
    }

    fun pastePose() {
        val src = clipboardPose ?: return
        modifyState { st -> st.angles = src.angles.copyOf(); st.eyes = src.eyes; st.mouth = src.mouth }
    }

    /** Move the playhead by whole frames. */
    fun step(delta: Int) {
        stop()
        frame = (frameInt + delta).coerceIn(0, p.durationFrames).toFloat()
    }

    /** Insert an empty frame at the playhead: every posed frame of the selected row from here on moves right. */
    fun insertFrame() = edit {
        val o = selected ?: return@edit
        val f = frameInt
        o.keys.filter { it.frame >= f }.forEach { it.frame += 1 }
        if (o is CharacterObj) o.lipSync.filter { it.frame >= f }.forEach { it.frame += 1 }
        val last = o.keys.maxOfOrNull { it.frame } ?: 0
        if (last > p.durationFrames) p.durationFrames = last
    }

    /** Remove the frame at the playhead from the selected row; later frames move left. */
    fun deleteFrame() = edit {
        val o = selected ?: return@edit
        val f = frameInt
        o.keys.removeAll { it.frame == f }
        o.keys.filter { it.frame > f }.forEach { it.frame -= 1 }
        if (o is CharacterObj) {
            o.lipSync.removeAll { it.frame == f }
            o.lipSync.filter { it.frame > f }.forEach { it.frame -= 1 }
        }
    }

    private var frameClipboard: Pair<String, ObjState>? = null

    fun copyFrame() {
        val o = selected ?: return
        frameClipboard = o.id to Animator.keyedState(o, frameInt.toFloat())
        message = "Frame ${frameInt + 1} copied"
    }

    fun pasteFrame() {
        val (id, st) = frameClipboard ?: return
        val o = selected ?: return
        if (o.id != id && (o is CharacterObj) != (p.objects.firstOrNull { it.id == id } is CharacterObj)) {
            message = "Paste onto the same kind of object"; return
        }
        edit { Animator.upsertKey(o, frameInt, st.copy()) }
    }

    fun keyFrames(): List<Int> = selected?.keys?.map { it.frame } ?: emptyList()

    fun jumpKey(next: Boolean) {
        val frames = (keyFrames() + p.cameraKeys.map { it.frame }).distinct().sorted()
        val f = frameInt
        val target = if (next) frames.firstOrNull { it > f } else frames.lastOrNull { it < f }
        if (target != null) frame = target.toFloat()
    }

    fun setDurationSeconds(sec: Int) = edit {
        p.durationFrames = (sec.coerceIn(1, 600) * p.fps)
        if (frame > p.durationFrames) frame = p.durationFrames.toFloat()
    }

    // ---------------- camera ----------------
    fun camera(): Cam = Animator.cameraAt(p, frame)

    fun setCamera(c: Cam) {
        val z = c.zoom.coerceIn(0.6f, 4f)
        Animator.upsertCamera(p, frameInt, Cam(c.cx.coerceIn(0f, STAGE_W), c.cy.coerceIn(0f, STAGE_H), z))
        touch()
    }

    fun resetCamera() = edit { p.cameraKeys.removeAll { it.frame == frameInt } }

    fun clearCamera() = edit { p.cameraKeys.clear() }

    // ---------------- background ----------------
    fun setBackground(kind: com.kartoonmaker.app.model.BackgroundKind, color: Int? = null) = edit {
        p.background = kind
        if (color != null) p.bgColor = color
    }

    fun importBackground(uri: Uri) {
        val pr = project ?: return
        viewModelScope.launch {
            busy = "Importing image…"
            val name = withContext(Dispatchers.IO) { repo.importImage(pr.id, uri) }
            busy = null
            if (name == null) { message = "Couldn't read that image"; return@launch }
            edit { p.bgImage = name; p.background = com.kartoonmaker.app.model.BackgroundKind.IMAGE }
        }
    }

    // ---------------- audio ----------------
    private fun loadWaveform(c: AudioClip) {
        val pr = project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val peaks = Pcm.peaksPerFrame(Pcm.read(repo.file(pr.id, c.pcmFile)), pr.fps)
            waveforms[c.id] = peaks
        }
    }

    private fun fitDurationTo(c: AudioClip) {
        val end = c.startFrame + (c.lengthSamples.toLong() * p.fps / SAMPLE_RATE).toInt() + 1
        if (end > p.durationFrames) p.durationFrames = end
    }

    fun importAudio(uri: Uri, name: String) {
        val pr = project ?: return
        viewModelScope.launch {
            busy = "Decoding audio…"
            val file = "audio_${newId()}.pcm"
            val n = try {
                withContext(Dispatchers.IO) { AudioDecoder.decode(getApplication(), uri, repo.file(pr.id, file)) }
            } catch (e: Exception) { -1 }
            busy = null
            if (n <= 0) { message = "This audio file couldn't be decoded"; return@launch }
            val clip = AudioClip(name = name, pcmFile = file, startFrame = frameInt, lengthSamples = n)
            edit { p.audio.add(clip); fitDurationTo(clip) }
            loadWaveform(clip)
        }
    }

    fun startRecording() {
        val pr = project ?: return
        stop()
        val file = "voice_${newId()}.pcm"
        recordFile = file
        mic.start(repo.file(pr.id, file))
        recording = true
    }

    fun micLevel(): Float = mic.level

    fun stopRecording() {
        if (!recording) return
        val n = mic.stop()
        recording = false
        val file = recordFile ?: return
        recordFile = null
        if (n < SAMPLE_RATE / 10) { message = "Recording too short"; return }
        val clip = AudioClip(name = "Voice ${p.audio.size + 1}", pcmFile = file, startFrame = frameInt, lengthSamples = n)
        edit { p.audio.add(clip); fitDurationTo(clip) }
        loadWaveform(clip)
    }

    fun removeClip(id: String) = edit {
        p.audio.removeAll { it.id == id }
        waveforms.remove(id)
    }

    fun lipSync(clipId: String, characterId: String) {
        val pr = project ?: return
        val clip = pr.audio.firstOrNull { it.id == clipId } ?: return
        val ch = pr.objects.firstOrNull { it.id == characterId } as? CharacterObj ?: return
        viewModelScope.launch {
            busy = "Matching mouth shapes…"
            val keys = withContext(Dispatchers.Default) {
                LipSync.generate(Pcm.read(repo.file(pr.id, clip.pcmFile)), pr.fps, clip.startFrame)
            }
            busy = null
            if (keys.isEmpty()) { message = "No speech found in this clip"; return@launch }
            edit {
                val s = keys.first().frame
                val e = keys.last().frame
                ch.lipSync.removeAll { it.frame in s..e }
                ch.lipSync.addAll(keys)
                ch.lipSync.sortBy { it.frame }
            }
            message = "Lip-sync added to ${ch.style.name}"
        }
    }

    fun clearLipSync() = edit { (selected as? CharacterObj)?.lipSync?.clear() }

    // ---------------- playback ----------------
    fun togglePlay() { if (playing) stop() else play() }

    fun play() {
        val pr = project ?: return
        if (recording) return
        if (frame >= pr.durationFrames - 1) frame = 0f
        playing = true
        viewModelScope.launch {
            val mix = withContext(Dispatchers.IO) { Mixer.mix(pr, { repo.file(pr.id, it) }) }
            if (!playing) return@launch
            if (pr.audio.isNotEmpty()) player.play(mix, (frame * SAMPLE_RATE / pr.fps).toInt())
            playStartFrame = frame
            playStartNanos = System.nanoTime()
        }
    }

    private var playStartFrame = 0f
    private var playStartNanos = 0L

    /** Called every display frame while playing. */
    fun tick() {
        if (!playing || playStartNanos == 0L) return
        val pr = project ?: return
        val pos = player.positionSamples()
        val f = if (pos >= 0) pos.toFloat() * pr.fps / SAMPLE_RATE
        else playStartFrame + (System.nanoTime() - playStartNanos) / 1e9f * pr.fps
        if (f >= pr.durationFrames) {
            if (loop) { stop(); frame = 0f; play() } else { stop(); frame = pr.durationFrames.toFloat() }
            return
        }
        frame = f
    }

    fun stop() {
        player.stop()
        playing = false
        playStartNanos = 0L
        frame = frame.roundToInt().toFloat()
    }

    // ---------------- export ----------------
    fun export(width: Int, height: Int) {
        val pr = project ?: return
        stop()
        exportCancelled = false
        exportState = ExportState.Running(0f)
        val snapshot = ProjectJson.fromJson(ProjectJson.toJson(pr))
        exportJob = viewModelScope.launch {
            try {
                val out = File(getApplication<Application>().cacheDir, "exports/kartoon.mp4")
                val uri = withContext(Dispatchers.Default) {
                    val mix = Mixer.mix(snapshot) { repo.file(snapshot.id, it) }
                    VideoExporter(Renderer { name -> imageFor(name) }).export(snapshot, mix, out, width, height,
                        cancelled = { exportCancelled },
                        progress = { pr2 -> exportState = ExportState.Running(pr2) })
                    VideoExporter.publishToGallery(getApplication(), out, snapshot.name)
                }
                exportState = ExportState.Done(uri, out)
            } catch (e: InterruptedException) {
                exportState = ExportState.Idle
            } catch (e: Exception) {
                exportState = ExportState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun cancelExport() { exportCancelled = true }
    fun dismissExport() { exportState = ExportState.Idle }

    override fun onCleared() {
        player.stop()
        if (recording) mic.stop()
        super.onCleared()
    }
}
