package com.kartoonmaker.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import com.kartoonmaker.app.model.Mouth
import com.kartoonmaker.app.model.MouthKey
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.SAMPLE_RATE
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sqrt

object Pcm {
    fun read(f: File): ShortArray {
        if (!f.exists()) return ShortArray(0)
        val bytes = f.readBytes()
        val out = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    fun write(f: File, data: ShortArray, count: Int = data.size) {
        val bb = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.asShortBuffer().put(data, 0, count)
        f.writeBytes(bb.array())
    }

    /** Peak level (0..1) per animation frame, for drawing waveforms. */
    fun peaksPerFrame(pcm: ShortArray, fps: Int): FloatArray {
        val spf = SAMPLE_RATE / fps
        val n = (pcm.size + spf - 1) / spf
        return FloatArray(n) { i ->
            var m = 0
            val s = i * spf
            val e = minOf(pcm.size, s + spf)
            var k = s
            while (k < e) { val v = abs(pcm[k].toInt()); if (v > m) m = v; k += 4 }
            m / 32768f
        }
    }
}

/** Growable primitive float list (avoids boxing for long audio). */
class FloatList {
    private var data = FloatArray(1 shl 16)
    var size = 0
        private set
    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }
    fun get(i: Int): Float = data[i]
}

/** Decodes any audio file Android can read into 16-bit mono PCM at 44.1 kHz. */
object AudioDecoder {
    fun decode(context: Context, uri: Uri, out: File): Int {
        val ex = MediaExtractor()
        ex.setDataSource(context, uri, null)
        var track = -1
        for (i in 0 until ex.trackCount) {
            val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) { track = i; break }
        }
        require(track >= 0) { "No audio track found" }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()
        var srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var isFloat = false
        val mono = FloatList()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        while (!outputDone) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)!!
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, size, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, 10_000)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val of = codec.outputFormat
                srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (of.containsKey("pcm-encoding")) isFloat = of.getInteger("pcm-encoding") == AudioFormat.ENCODING_PCM_FLOAT
            } else if (outIdx >= 0) {
                val buf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.LITTLE_ENDIAN)
                buf.position(info.offset); buf.limit(info.offset + info.size)
                if (isFloat) {
                    val fb = buf.asFloatBuffer()
                    while (fb.remaining() >= channels) {
                        var s = 0f
                        repeat(channels) { s += fb.get() }
                        mono.add(s / channels)
                    }
                } else {
                    val sb = buf.asShortBuffer()
                    while (sb.remaining() >= channels) {
                        var s = 0f
                        repeat(channels) { s += sb.get() / 32768f }
                        mono.add(s / channels)
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        codec.stop(); codec.release(); ex.release()
        if (mono.size == 0) { Pcm.write(out, ShortArray(0)); return 0 }
        // Linear resample to 44.1 kHz.
        val ratio = srcRate.toDouble() / SAMPLE_RATE
        val n = (mono.size / ratio).toInt()
        val pcm = ShortArray(n)
        for (i in 0 until n) {
            val pos = i * ratio
            val a = pos.toInt()
            val t = (pos - a).toFloat()
            val v0 = mono.get(a.coerceAtMost(mono.size - 1))
            val v1 = mono.get((a + 1).coerceAtMost(mono.size - 1))
            pcm[i] = ((v0 + (v1 - v0) * t).coerceIn(-1f, 1f) * 32767).toInt().toShort()
        }
        Pcm.write(out, pcm)
        return n
    }
}

/** Mixes every clip of a project into one mono track covering the whole timeline. */
object Mixer {
    fun mix(p: Project, fileOf: (String) -> File): ShortArray {
        val total = (p.durationFrames.toLong() * SAMPLE_RATE / p.fps).toInt()
        val acc = FloatArray(total)
        for (clip in p.audio) {
            val data = Pcm.read(fileOf(clip.pcmFile))
            val start = (clip.startFrame.toLong() * SAMPLE_RATE / p.fps).toInt()
            for (i in data.indices) {
                val k = start + i
                if (k < 0) continue
                if (k >= total) break
                acc[k] += data[i] * clip.volume
            }
        }
        return ShortArray(total) { acc[it].coerceIn(-32768f, 32767f).toInt().toShort() }
    }
}

/** Streams a mixed track and reports the exact playback position. */
class Player {
    private var track: AudioTrack? = null
    @Volatile private var running = false
    private var startSample = 0

    fun play(mix: ShortArray, fromSample: Int) {
        stop()
        if (mix.isEmpty() || fromSample >= mix.size) return
        val minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        startSample = fromSample
        running = true
        t.play()
        thread(name = "kartoon-audio") {
            var pos = fromSample
            val chunk = 2048
            while (running && pos < mix.size) {
                val n = minOf(chunk, mix.size - pos)
                val w = t.write(mix, pos, n)
                if (w <= 0) break
                pos += w
            }
        }
    }

    /** Current playback position in samples, or -1 when not playing. */
    fun positionSamples(): Int {
        val t = track ?: return -1
        return try { startSample + t.playbackHeadPosition } catch (e: Exception) { -1 }
    }

    fun stop() {
        running = false
        track?.let { try { it.pause(); it.flush(); it.release() } catch (_: Exception) {} }
        track = null
    }
}

/** Records the microphone into raw PCM. */
class MicRecorder {
    @Volatile var level = 0f
        private set
    @Volatile private var running = false
    private var worker: Thread? = null
    private var samples = 0

    @SuppressLint("MissingPermission")
    fun start(out: File) {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
        running = true
        samples = 0
        rec.startRecording()
        worker = thread(name = "kartoon-mic") {
            val buf = ShortArray(2048)
            val bb = ByteBuffer.allocate(buf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            BufferedOutputStream(FileOutputStream(out)).use { os ->
                while (running) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    var m = 0
                    bb.clear()
                    for (i in 0 until n) { bb.putShort(buf[i]); m = maxOf(m, abs(buf[i].toInt())) }
                    os.write(bb.array(), 0, n * 2)
                    samples += n
                    level = m / 32768f
                }
            }
            rec.stop(); rec.release()
        }
    }

    /** Stops and returns the number of samples written. */
    fun stop(): Int {
        running = false
        worker?.join(2000)
        worker = null
        level = 0f
        return samples
    }
}

/**
 * Amplitude-and-brightness lip-sync: loud frames open the mouth, bright (hissy)
 * sounds get a wide "E", dull loud sounds an "O", silence closes the mouth.
 */
object LipSync {
    fun generate(pcm: ShortArray, fps: Int, startFrame: Int): List<MouthKey> {
        val spf = SAMPLE_RATE / fps
        val frames = pcm.size / spf
        if (frames == 0) return emptyList()
        val rms = FloatArray(frames)
        val zcr = FloatArray(frames)
        for (f in 0 until frames) {
            var sum = 0.0
            var zc = 0
            val s = f * spf
            for (i in s until s + spf) {
                val v = pcm[i] / 32768.0
                sum += v * v
                if (i > s && (pcm[i] >= 0) != (pcm[i - 1] >= 0)) zc++
            }
            rms[f] = sqrt(sum / spf).toFloat()
            zcr[f] = zc.toFloat() / spf
        }
        val sorted = rms.sortedArray()
        val loud = sorted[(sorted.size * 0.95f).toInt().coerceAtMost(sorted.size - 1)].coerceAtLeast(0.02f)
        val quiet = sorted[(sorted.size * 0.2f).toInt()]
        val gate = maxOf(quiet * 1.6f, loud * 0.12f)
        val out = ArrayList<MouthKey>()
        var last: Mouth? = null
        for (f in 0 until frames) {
            val level = ((rms[f] - gate) / (loud - gate)).coerceIn(0f, 1f)
            val m = when {
                rms[f] < gate -> if (last == Mouth.REST || last == Mouth.M || last == null) Mouth.REST else Mouth.M
                zcr[f] > 0.18f -> Mouth.E
                level > 0.6f -> if (zcr[f] < 0.05f) Mouth.O else Mouth.A
                level > 0.25f -> Mouth.A
                else -> Mouth.E
            }
            if (m != last) { out.add(MouthKey(startFrame + f, m)); last = m }
        }
        out.add(MouthKey(startFrame + frames, Mouth.REST))
        return out
    }
}
