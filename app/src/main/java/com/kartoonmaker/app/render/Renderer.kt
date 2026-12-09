package com.kartoonmaker.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.kartoonmaker.app.anim.Animator
import com.kartoonmaker.app.anim.Cam
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.PropObj
import com.kartoonmaker.app.model.Rig
import com.kartoonmaker.app.model.STAGE_H
import com.kartoonmaker.app.model.STAGE_W
import com.kartoonmaker.app.model.SceneObject
import kotlin.math.hypot
import kotlin.math.min

/** Maps stage (world) coordinates to a view of size w x h through the camera. */
class ViewXf(val w: Float, val h: Float, val cam: Cam) {
    val base = min(w / STAGE_W, h / STAGE_H)
    val s = base * cam.zoom
    val ox = w / 2 - cam.cx * s
    val oy = h / 2 - cam.cy * s
    val frameL = (w - STAGE_W * base) / 2
    val frameT = (h - STAGE_H * base) / 2
    val frameR = frameL + STAGE_W * base
    val frameB = frameT + STAGE_H * base
    fun sx(wx: Float) = ox + wx * s
    fun sy(wy: Float) = oy + wy * s
    fun wx(sx: Float) = (sx - ox) / s
    fun wy(sy: Float) = (sy - oy) / s
}

enum class Handle(val bone: Int, val ik: Boolean) {
    ROOT(-1, false), CHEST(Rig.TORSO, false), HEAD(Rig.HEAD, false),
    ELBOW_B(Rig.UARM_B, false), HAND_B(Rig.FARM_B, true),
    ELBOW_F(Rig.UARM_F, false), HAND_F(Rig.FARM_F, true),
    KNEE_B(Rig.THIGH_B, false), FOOT_B(Rig.SHIN_B, true),
    KNEE_F(Rig.THIGH_F, false), FOOT_F(Rig.SHIN_F, true),
}

class Overlay(
    val selectedId: String?,
    val showHandles: Boolean,
    val activeHandle: Handle?,
    val showSafeFrame: Boolean = true,
)

class Renderer(private val image: (String) -> Bitmap?) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tmpRect = RectF()

    fun render(c: Canvas, w: Float, h: Float, p: Project, frame: Float, cam: Cam = Animator.cameraAt(p, frame), overlay: Overlay? = null) {
        val v = ViewXf(w, h, cam)
        c.drawColor(0xFF15111F.toInt())
        c.save()
        c.clipRect(v.frameL, v.frameT, v.frameR, v.frameB)
        c.drawColor(0xFF2A2438.toInt())
        c.translate(v.ox, v.oy)
        c.scale(v.s, v.s)
        BackgroundArt.draw(c, p.background, p.bgColor, p.bgImage?.let { image(it) })
        for (o in p.objects) {
            if (!o.visible) continue
            val st = Animator.stateAt(o, frame, p.fps)
            drawObject(c, o, st)
        }
        c.restore()
        if (overlay != null) drawOverlay(c, v, p, frame, overlay)
    }

    fun drawObject(c: Canvas, o: SceneObject, st: ObjState) {
        when (o) {
            is CharacterObj -> CharacterArt.draw(c, st, o.style)
            is PropObj -> PropArt.draw(c, o, st)
        }
    }

    // ---------- geometry for editing ----------

    fun handlePos(o: CharacterObj, st: ObjState, h: Handle): Pair<Float, Float> {
        val j = Rig.solve(st.angles, st.rot, Rig.lengths(o.style))
        val (lx, ly) = when (h) {
            Handle.ROOT -> 0f to 0f
            else -> j.ex[h.bone] to j.ey[h.bone]
        }
        return Rig.toWorldX(st, lx) to Rig.toWorldY(st, ly)
    }

    /** World-space bounding box of an object. */
    fun bounds(o: SceneObject, st: ObjState, out: RectF): RectF {
        when (o) {
            is CharacterObj -> {
                val j = Rig.solve(st.angles, st.rot, Rig.lengths(o.style))
                var l = 0f; var t = 0f; var r = 0f; var b = 0f
                for (i in 0 until Rig.COUNT) {
                    l = minOf(l, j.ex[i], j.sx[i]); r = maxOf(r, j.ex[i], j.sx[i])
                    t = minOf(t, j.ey[i], j.sy[i]); b = maxOf(b, j.ey[i], j.sy[i])
                }
                val pad = 26f
                val x1 = Rig.toWorldX(st, l - pad); val x2 = Rig.toWorldX(st, r + pad)
                out.set(minOf(x1, x2), Rig.toWorldY(st, t - 30f), maxOf(x1, x2), Rig.toWorldY(st, b + 10f))
            }
            is PropObj -> {
                PropArt.bounds(o.kind, tmpRect)
                out.set(st.x + tmpRect.left * st.scale, st.y + tmpRect.top * st.scale, st.x + tmpRect.right * st.scale, st.y + tmpRect.bottom * st.scale)
            }
        }
        return out
    }

    fun hitObject(p: Project, frame: Float, wx: Float, wy: Float): SceneObject? {
        val r = RectF()
        for (o in p.objects.asReversed()) {
            if (!o.visible) continue
            val st = Animator.stateAt(o, frame, p.fps)
            if (bounds(o, st, r).contains(wx, wy)) return o
        }
        return null
    }

    fun hitHandle(o: CharacterObj, st: ObjState, v: ViewXf, sx: Float, sy: Float, radiusPx: Float): Handle? {
        var best: Handle? = null
        var bestD = radiusPx
        // Prefer limb ends over the root when they overlap.
        for (h in Handle.entries.reversed()) {
            val (wx, wy) = handlePos(o, st, h)
            val d = hypot(v.sx(wx) - sx, v.sy(wy) - sy)
            if (d < bestD) { bestD = d; best = h }
        }
        return best
    }

    private fun drawOverlay(c: Canvas, v: ViewXf, p: Project, frame: Float, ov: Overlay) {
        if (ov.showSafeFrame) {
            stroke.color = Color.argb(90, 255, 255, 255); stroke.strokeWidth = 1.5f
            c.drawRect(v.frameL, v.frameT, v.frameR, v.frameB, stroke)
        }
        val o = p.objects.firstOrNull { it.id == ov.selectedId } ?: return
        val st = Animator.stateAt(o, frame, p.fps)
        val b = bounds(o, st, RectF())
        stroke.color = 0xCCFFC857.toInt(); stroke.strokeWidth = 2.5f
        stroke.pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 8f), 0f)
        c.drawRect(v.sx(b.left), v.sy(b.top), v.sx(b.right), v.sy(b.bottom), stroke)
        stroke.pathEffect = null
        if (o is CharacterObj && ov.showHandles) {
            val rad = 11f
            for (h in Handle.entries) {
                val (wx, wy) = handlePos(o, st, h)
                val x = v.sx(wx); val y = v.sy(wy)
                paint.color = when {
                    h == ov.activeHandle -> 0xFFFFFFFF.toInt()
                    h == Handle.ROOT -> 0xFF4CD964.toInt()
                    h.ik -> 0xFFFF7A45.toInt()
                    else -> 0xFF45C8FF.toInt()
                }
                val r = if (h == Handle.ROOT) rad * 1.35f else rad
                paint.alpha = 220
                c.drawCircle(x, y, r, paint)
                stroke.color = 0xFF15111F.toInt(); stroke.strokeWidth = 2.5f
                c.drawCircle(x, y, r, stroke)
            }
        }
    }

    /** Render a single frame to a new bitmap (used for thumbnails and export). */
    fun frameBitmap(p: Project, frame: Float, w: Int, h: Int, reuse: Bitmap? = null): Bitmap {
        val bmp = reuse ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        render(c, w.toFloat(), h.toFloat(), p, frame)
        return bmp
    }
}
