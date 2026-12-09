package com.kartoonmaker.app.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.SAMPLE_RATE
import com.kartoonmaker.app.render.Renderer
import java.io.File
import java.nio.ByteBuffer

/**
 * Renders every frame with [Renderer] and encodes H.264 video + AAC audio into an MP4.
 */
class VideoExporter(private val renderer: Renderer) {

    private class Sample(val data: ByteArray, val ptsUs: Long, val flags: Int)

    fun export(
        p: Project,
        mix: ShortArray,
        out: File,
        width: Int,
        height: Int,
        cancelled: () -> Boolean,
        progress: (Float) -> Unit,
    ) {
        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()
        val hasAudio = mix.any { it.toInt() != 0 }
        val audioSamples = ArrayList<Sample>()
        var audioFormat: MediaFormat? = null
        if (hasAudio) {
            audioFormat = encodeAudio(mix, audioSamples)
        }
        progress(0.05f)

        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * p.fps * 0.22f).toInt().coerceAtLeast(2_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, p.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrack = -1
        var muxStarted = false
        val info = MediaCodec.BufferInfo()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val argb = IntArray(width * height)
        val total = p.durationFrames
        var frame = 0
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (cancelled()) throw InterruptedException("Export cancelled")
                if (!inputDone) {
                    val idx = enc.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val pts = frame * 1_000_000L / p.fps
                        if (frame >= total) {
                            enc.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            renderer.frameBitmap(p, frame.toFloat(), width, height, bmp)
                            bmp.getPixels(argb, 0, width, 0, 0, width, height)
                            val image = enc.getInputImage(idx)!!
                            writeYuv(argb, width, height, image)
                            enc.queueInputBuffer(idx, 0, width * height * 3 / 2, pts, 0)
                            frame++
                            progress(0.05f + 0.95f * frame / total)
                        }
                    }
                }
                val o = enc.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        videoTrack = muxer.addTrack(enc.outputFormat)
                        val aTrack = audioFormat?.let { muxer.addTrack(it) } ?: -1
                        muxer.start()
                        muxStarted = true
                        if (aTrack >= 0) {
                            val ai = MediaCodec.BufferInfo()
                            for (s in audioSamples) {
                                ai.set(0, s.data.size, s.ptsUs, s.flags)
                                muxer.writeSampleData(aTrack, ByteBuffer.wrap(s.data), ai)
                            }
                        }
                    }
                    o >= 0 -> {
                        val buf = enc.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxStarted) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            muxer.writeSampleData(videoTrack, buf, info)
                        }
                        enc.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
        } finally {
            try { enc.stop() } catch (_: Exception) {}
            enc.release()
            try { if (muxStarted) muxer.stop() } catch (_: Exception) {}
            muxer.release()
            bmp.recycle()
        }
    }

    /** ARGB -> YUV420 written through the encoder's Image planes (handles any stride layout). */
    private fun writeYuv(argb: IntArray, w: Int, h: Int, image: android.media.Image) {
        val planes = image.planes
        val yP = planes[0]; val uP = planes[1]; val vP = planes[2]
        val yBuf = yP.buffer; val uBuf = uP.buffer; val vBuf = vP.buffer
        val yRow = yP.rowStride; val yPix = yP.pixelStride
        val uRow = uP.rowStride; val uPix = uP.pixelStride
        val vRow = vP.rowStride; val vPix = vP.pixelStride
        for (j in 0 until h) {
            val rowOff = j * w
            for (i in 0 until w) {
                val c = argb[rowOff + i]
                val r = (c shr 16) and 0xff
                val g = (c shr 8) and 0xff
                val b = c and 0xff
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yBuf.put(j * yRow + i * yPix, y.coerceIn(0, 255).toByte())
                if (j and 1 == 0 && i and 1 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val cj = j shr 1; val ci = i shr 1
                    uBuf.put(cj * uRow + ci * uPix, u.coerceIn(0, 255).toByte())
                    vBuf.put(cj * vRow + ci * vPix, v.coerceIn(0, 255).toByte())
                }
            }
        }
    }

    private fun encodeAudio(mix: ShortArray, out: MutableList<Sample>): MediaFormat {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val info = MediaCodec.BufferInfo()
        var pos = 0
        var inputDone = false
        var outFormat: MediaFormat? = null
        var done = false
        while (!done) {
            if (!inputDone) {
                val idx = enc.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    val buf = enc.getInputBuffer(idx)!!
                    buf.clear()
                    val pts = pos * 1_000_000L / SAMPLE_RATE
                    val n = minOf(buf.capacity() / 2, mix.size - pos, 4096)
                    if (n <= 0) {
                        enc.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val sb = buf.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        sb.put(mix, pos, n)
                        enc.queueInputBuffer(idx, 0, n * 2, pts, 0)
                        pos += n
                    }
                }
            }
            val o = enc.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                outFormat = enc.outputFormat
            } else if (o >= 0) {
                val buf = enc.getOutputBuffer(o)!!
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                    val bytes = ByteArray(info.size)
                    buf.position(info.offset); buf.get(bytes)
                    out.add(Sample(bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()))
                }
                enc.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
            }
        }
        enc.stop(); enc.release()
        return outFormat ?: error("AAC encoder gave no format")
    }

    companion object {
        /** Copies the finished file into the phone's Movies/KartoonMaker folder. Returns a viewable Uri. */
        fun publishToGallery(context: Context, file: File, title: String): Uri? {
            val name = title.replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "Kartoon" } + "_" + System.currentTimeMillis() + ".mp4"
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/KartoonMaker")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { os -> file.inputStream().use { it.copyTo(os) } }
                values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "")
                dir.mkdirs()
                val dst = File(dir, name)
                file.copyTo(dst, overwrite = true)
                androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", dst)
            }
        }
    }
}
