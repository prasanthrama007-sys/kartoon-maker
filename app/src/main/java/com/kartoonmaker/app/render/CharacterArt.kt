package com.kartoonmaker.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.kartoonmaker.app.model.BodyKind
import com.kartoonmaker.app.model.CharacterStyle
import com.kartoonmaker.app.model.Eyes
import com.kartoonmaker.app.model.HairStyle
import com.kartoonmaker.app.model.Mouth
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.Rig

/** Original cartoon puppets built from image parts (cut-out style). */
object CharacterArt {

    private const val INK = 0xFF2A1E2E.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private val path = Path()

    fun darken(c: Int, f: Float = 0.72f): Int =
        Color.argb(Color.alpha(c), (Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    fun lighten(c: Int, f: Float = 0.35f): Int =
        Color.argb(Color.alpha(c), (Color.red(c) + (255 - Color.red(c)) * f).toInt(),
            (Color.green(c) + (255 - Color.green(c)) * f).toInt(), (Color.blue(c) + (255 - Color.blue(c)) * f).toInt())

    private fun limb(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int) {
        line.color = darken(color, 0.55f); line.strokeWidth = w + 3.5f
        c.drawLine(x1, y1, x2, y2, line)
        line.color = color; line.strokeWidth = w
        c.drawLine(x1, y1, x2, y2, line)
    }

    private fun disc(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fill.color = darken(color, 0.55f); c.drawCircle(x, y, r + 1.75f, fill)
        fill.color = color; c.drawCircle(x, y, r, fill)
    }

    private fun oval(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int, outline: Boolean = true) {
        if (outline) {
            fill.color = darken(color, 0.55f); rect.set(l - 1.75f, t - 1.75f, r + 1.75f, b + 1.75f); c.drawOval(rect, fill)
        }
        fill.color = color; rect.set(l, t, r, b); c.drawOval(rect, fill)
    }


    // ======================================================================
    //  Cut-out puppet: every body part is painted once into a bitmap and
    //  then pinned to its bone and rotated, like paper cut-out animation.
    // ======================================================================

    /** One image part. (left, top) is where the bitmap's corner sits in the part's own frame. */
    class Part(val bmp: Bitmap, val left: Float, val top: Float)

    class PartSet(
        val parts: Array<Part?>,      // indexed by bone (torso, neck, head base, limbs…)
        val hairBack: Part?,
        val headTop: Part,
        val eyes: Map<Eyes, Part>,
        val mouths: Map<Mouth, Part>,
    )

    /** Pixels per rig unit inside part bitmaps (characters stay sharp when zoomed). */
    private const val RES = 4f
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cache = object : LinkedHashMap<String, PartSet>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PartSet>?): Boolean = size > 24
    }

    private fun makePart(l: Float, t: Float, r: Float, b: Float, paint: (Canvas) -> Unit): Part {
        val w = ((r - l) * RES).toInt().coerceAtLeast(1)
        val h = ((b - t) * RES).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(RES, RES)
        c.translate(-l, -t)
        paint(c)
        return Part(bmp, l, t)
    }

    private fun drawPart(c: Canvas, part: Part?, x: Float, y: Float, angle: Float) {
        if (part == null) return
        c.save()
        c.translate(x, y)
        c.rotate(angle)
        c.translate(part.left, part.top)
        c.scale(1f / RES, 1f / RES)
        c.drawBitmap(part.bmp, 0f, 0f, bmpPaint)
        c.restore()
    }

    fun parts(s: CharacterStyle): PartSet = synchronized(cache) {
        cache.getOrPut(s.toString()) { buildParts(s) }
    }

    /** Drop cached images (e.g. after the look of a character changes a lot). */
    fun clearCache() = synchronized(cache) { cache.clear() }

    private fun buildParts(s: CharacterStyle): PartSet = synchronized(this) {
        val lens = Rig.lengths(s)
        val w = s.width
        val robot = s.kind == BodyKind.ROBOT
        val arr = arrayOfNulls<Part>(Rig.COUNT)
        // Limbs are painted lying along +x from the joint (0,0) to the next joint (len,0).
        fun limbPart(bone: Int, width: Float, color: Int, end: ((Canvas, Float) -> Unit)? = null): Part {
            val len = lens[bone]
            val pad = width / 2 + 26f
            return makePart(-pad, -pad, len + pad, pad) { c ->
                limb(c, 0f, 0f, len, 0f, width, color)
                end?.invoke(c, len)
            }
        }
        for (back in listOf(true, false)) {
            val shade = if (back) 0.85f else 1f
            val up = if (back) Rig.UARM_B else Rig.UARM_F
            val lo = if (back) Rig.FARM_B else Rig.FARM_F
            val skin = darken(if (robot) s.skin else s.skin, shade)
            arr[up] = limbPart(up, 13f * w, darken(s.shirt, shade))
            arr[lo] = limbPart(lo, 10f * w, skin) { c, len -> disc(c, len, 0f, 6.5f * w, if (robot) darken(s.shoes, shade) else skin) }
            val th = if (back) Rig.THIGH_B else Rig.THIGH_F
            val sh = if (back) Rig.SHIN_B else Rig.SHIN_F
            val pants = darken(s.pants, shade)
            arr[th] = limbPart(th, 16f * w, pants)
            arr[sh] = limbPart(sh, 14f * w, pants) { c, len ->
                c.save(); c.translate(len, 0f); c.rotate(-90f)
                oval(c, -9f, -5f, 19f, 7f, darken(s.shoes, shade)); c.restore()
            }
        }
        arr[Rig.NECK] = limbPart(Rig.NECK, if (robot) 7f else 10f, if (robot) darken(s.skin, 0.8f) else s.skin)
        // Torso is painted upright (head end at -y); drawn rotated by bone angle + 90.
        val tl = lens[Rig.TORSO]
        val hw = 18f * w
        arr[Rig.TORSO] = makePart(-hw - 8f, -tl - 10f, hw + 8f, 16f) { c -> paintTorso(c, s, tl, hw, robot) }
        // Head layers share the head frame (neck tip at 0,0, top of head at -y).
        val hairBack = when {
            robot -> null
            s.hairStyle == HairStyle.LONG -> makePart(-30f, -52f, 22f, 22f) { c ->
                fill.color = darken(s.hair, 0.55f); rect.set(-27f, -49f, 18f, 18f); c.drawRoundRect(rect, 18f, 18f, fill)
                fill.color = s.hair; rect.set(-25.5f, -47.5f, 16.5f, 16.5f); c.drawRoundRect(rect, 17f, 17f, fill)
            }
            s.hairStyle == HairStyle.BUN -> makePart(-33f, -57f, -7f, -31f) { c -> disc(c, -20f, -44f, 10f, s.hair) }
            else -> null
        }
        arr[Rig.HEAD] = makePart(-30f, -66f, 30f, 12f) { c -> if (robot) paintRobotBase(c, s) else paintFace(c, s) }
        val headTop = makePart(-30f, -66f, 38f, 4f) { c -> if (!robot) paintHeadTop(c, s) }
        val eyes = Eyes.entries.associateWith { e ->
            makePart(-14f, -42f, 26f, -14f) { c -> if (robot) robotEyes(c, e) else drawEyes(c, e, s) }
        }
        val mouths = Mouth.entries.associateWith { m ->
            makePart(-12f, -22f, 26f, 2f) { c -> if (robot) robotMouth(c, m) else drawMouth(c, m, s) }
        }
        PartSet(arr, hairBack, headTop, eyes, mouths)
    }

    fun draw(c: Canvas, st: ObjState, style: CharacterStyle, lens: FloatArray = Rig.lengths(style)) {
        val ps = parts(style)
        val j = Rig.solve(st.angles, st.rot, lens, Rig.Joints(Rig.COUNT))
        c.save()
        c.translate(st.x, st.y)
        c.scale(if (st.flip) -st.scale else st.scale, st.scale)
        fun bone(b: Int) = drawPart(c, ps.parts[b], j.sx[b], j.sy[b], j.abs[b])
        // back arm, back leg, torso, front leg, neck, head, front arm
        bone(Rig.UARM_B); bone(Rig.FARM_B)
        bone(Rig.THIGH_B); bone(Rig.SHIN_B)
        drawPart(c, ps.parts[Rig.TORSO], j.sx[Rig.TORSO], j.sy[Rig.TORSO], j.abs[Rig.TORSO] + 90f)
        bone(Rig.THIGH_F); bone(Rig.SHIN_F)
        bone(Rig.NECK)
        val hx = j.ex[Rig.NECK]
        val hy = j.ey[Rig.NECK]
        val ha = j.abs[Rig.HEAD] + 90f
        drawPart(c, ps.hairBack, hx, hy, ha)
        drawPart(c, ps.parts[Rig.HEAD], hx, hy, ha)
        drawPart(c, ps.eyes[st.eyes], hx, hy, ha)
        drawPart(c, ps.mouths[st.mouth], hx, hy, ha)
        drawPart(c, ps.headTop, hx, hy, ha)
        bone(Rig.UARM_F); bone(Rig.FARM_F)
        c.restore()
    }

    private fun paintTorso(c: Canvas, s: CharacterStyle, len: Float, hw: Float, robot: Boolean) {
        fill.color = darken(s.pants, 0.55f); rect.set(-hw - 1.5f, -8f, hw + 1.5f, 12f); c.drawRoundRect(rect, 9f, 9f, fill)
        fill.color = s.pants; rect.set(-hw, -6.5f, hw, 10.5f); c.drawRoundRect(rect, 8f, 8f, fill)
        val r = if (robot) 5f else 13f
        fill.color = darken(s.shirt, 0.55f); rect.set(-hw - 1.75f, -len - 5.75f, hw + 1.75f, 3.75f); c.drawRoundRect(rect, r, r, fill)
        fill.color = s.shirt; rect.set(-hw, -len - 4f, hw, 2f); c.drawRoundRect(rect, r, r, fill)
        if (robot) {
            fill.color = darken(s.shirt, 0.8f); rect.set(-hw * 0.6f, -len * 0.75f, hw * 0.6f, -len * 0.3f); c.drawRoundRect(rect, 4f, 4f, fill)
            fill.color = s.hair; c.drawCircle(-hw * 0.25f, -len * 0.52f, 3.5f, fill)
            fill.color = 0xFF4DD0E1.toInt(); c.drawCircle(hw * 0.25f, -len * 0.52f, 3.5f, fill)
        } else {
            fill.color = lighten(s.shirt, 0.18f); rect.set(-hw * 0.2f, -len - 2f, hw * 0.75f, -len * 0.25f); c.drawRoundRect(rect, 8f, 8f, fill)
            line.color = darken(s.shirt, 0.6f); line.strokeWidth = 2.5f
            c.drawLine(-6f, -len - 3f, 1f, -len + 5f, line)
            c.drawLine(8f, -len - 3f, 1f, -len + 5f, line)
            fill.color = darken(s.pants, 0.6f); rect.set(-hw, -4f, hw, 0f); c.drawRect(rect, fill)
        }
    }

    private fun paintFace(c: Canvas, s: CharacterStyle) {
        disc(c, -6f, -21f, 5.5f, s.skin)
        oval(c, -21f, -47f, 22f, 1f, s.skin)
        fill.color = lighten(s.skin, 0.12f); rect.set(-4f, -42f, 18f, -12f); c.drawOval(rect, fill)
        disc(c, -6f, -21f, 4.5f, s.skin)
        fill.color = Color.argb(60, 255, 90, 90); c.drawCircle(13f, -14f, 4f, fill)
        line.color = darken(s.skin, 0.65f); line.strokeWidth = 2.2f
        c.drawLine(21f, -22f, 23.5f, -16f, line); c.drawLine(23.5f, -16f, 20f, -15f, line)
        if (s.beard) {
            fill.color = s.hair
            path.reset(); path.moveTo(-12f, -16f); path.quadTo(-6f, 8f, 10f, 4f); path.quadTo(22f, 0f, 22f, -10f)
            path.lineTo(19f, -12f); path.quadTo(11f, -6f, 4f, -12f); path.quadTo(-4f, -14f, -12f, -16f); path.close()
            c.drawPath(path, fill)
        }
    }

    private fun paintHeadTop(c: Canvas, s: CharacterStyle) {
        drawHairTop(c, s)
        if (s.glasses) {
            line.color = INK; line.strokeWidth = 2f
            c.drawCircle(4f, -24f, 6.5f, line); c.drawCircle(17f, -24f, 6.5f, line)
            c.drawLine(-2.5f, -25f, -8f, -27f, line)
        }
    }

    private fun drawHairTop(c: Canvas, s: CharacterStyle) {
        val h = s.hair
        when (s.hairStyle) {
            HairStyle.BALD -> {
                fill.color = h; rect.set(-22f, -30f, -10f, -14f); c.drawRoundRect(rect, 5f, 5f, fill)
            }
            HairStyle.CAP -> {
                val cap = 0xFF3B4A6B.toInt()
                fill.color = darken(cap, 0.55f); rect.set(-23f, -51f, 23f, -17f); c.drawArc(rect, 180f, 180f, true, fill)
                fill.color = cap; rect.set(-21.5f, -49.5f, 21.5f, -18.5f); c.drawArc(rect, 180f, 180f, true, fill)
                fill.color = darken(cap, 0.75f); rect.set(4f, -37f, 34f, -32f); c.drawRoundRect(rect, 3f, 3f, fill)
                fill.color = 0xFFFFD54F.toInt(); c.drawCircle(4f, -42f, 3f, fill)
                fill.color = h; rect.set(-22f, -32f, -11f, -18f); c.drawRoundRect(rect, 4f, 4f, fill)
            }
            else -> {
                fill.color = darken(h, 0.55f); rect.set(-23.5f, -50f, 23.5f, -8f); c.drawArc(rect, 180f, 180f, true, fill)
                fill.color = h; rect.set(-22f, -48.5f, 22f, -9.5f); c.drawArc(rect, 180f, 180f, true, fill)
                // fringe and back of head
                path.reset(); path.moveTo(-22f, -29f); path.lineTo(-22f, -12f); path.lineTo(-11f, -16f); path.lineTo(-9f, -29f); path.close()
                c.drawPath(path, fill)
                path.reset(); path.moveTo(-4f, -30f); path.quadTo(8f, -26f, 21f, -31f); path.lineTo(21f, -33f); path.close()
                c.drawPath(path, fill)
                if (s.hairStyle == HairStyle.SPIKY) {
                    path.reset()
                    path.moveTo(-20f, -40f); path.lineTo(-24f, -56f); path.lineTo(-10f, -46f); path.lineTo(-6f, -60f)
                    path.lineTo(2f, -48f); path.lineTo(10f, -58f); path.lineTo(12f, -45f); path.lineTo(24f, -50f); path.lineTo(20f, -36f); path.close()
                    c.drawPath(path, fill)
                }
                fill.color = lighten(h, 0.25f); rect.set(-6f, -46f, 10f, -42f); c.drawRoundRect(rect, 2f, 2f, fill)
            }
        }
    }

    private fun drawEyes(c: Canvas, e: Eyes, s: CharacterStyle) {
        val xs = floatArrayOf(4f, 16f)
        val y = -24f
        line.color = INK; line.strokeWidth = 2.4f
        // brows
        for ((i, x) in xs.withIndex()) {
            val inner = if (i == 0) 1 else -1 // which side points toward the nose bridge
            when (e) {
                Eyes.ANGRY -> c.drawLine(x - 4.5f, y - 10f + inner * 2.5f, x + 4.5f, y - 10f - inner * 2.5f, line)
                Eyes.SAD -> c.drawLine(x - 4.5f, y - 9f - inner * 2.5f, x + 4.5f, y - 9f + inner * 2.5f, line)
                Eyes.SURPRISED -> c.drawLine(x - 4f, y - 13f, x + 4f, y - 13f, line)
                else -> c.drawLine(x - 4f, y - 9.5f, x + 4f, y - 10f, line)
            }
        }
        for (x in xs) {
            when (e) {
                Eyes.BLINK -> { line.strokeWidth = 2.4f; c.drawLine(x - 4f, y + 1f, x + 4f, y + 1f, line) }
                Eyes.HAPPY -> { line.strokeWidth = 2.6f; rect.set(x - 4.5f, y - 3f, x + 4.5f, y + 5f); c.drawArc(rect, 200f, 140f, false, line) }
                else -> {
                    val big = if (e == Eyes.SURPRISED) 1.3f else 1f
                    fill.color = INK; rect.set(x - 4.8f * big, y - 6f * big, x + 4.8f * big, y + 6f * big); c.drawOval(rect, fill)
                    fill.color = Color.WHITE; rect.set(x - 3.8f * big, y - 5f * big, x + 3.8f * big, y + 5f * big); c.drawOval(rect, fill)
                    val px = when (e) { Eyes.LOOK_LEFT -> -1.6f; else -> 1.3f }
                    val py = if (e == Eyes.SAD) 1.5f else 0.5f
                    val pr = if (e == Eyes.SURPRISED) 1.8f else 2.6f
                    fill.color = INK; c.drawCircle(x + px, y + py, pr, fill)
                    fill.color = Color.WHITE; c.drawCircle(x + px + 0.9f, y + py - 1f, 0.8f, fill)
                }
            }
        }
    }

    private fun drawMouth(c: Canvas, m: Mouth, s: CharacterStyle) {
        val cx = 12f
        val cy = -10f
        val lipColor = if (s.lipstick) 0xFFC2185B.toInt() else INK
        line.color = lipColor; line.strokeWidth = 2.3f
        when (m) {
            Mouth.REST -> c.drawLine(cx - 4f, cy, cx + 4f, cy - 0.5f, line)
            Mouth.M -> { line.strokeWidth = 3.2f; c.drawLine(cx - 4.5f, cy, cx + 4.5f, cy, line) }
            Mouth.SMILE -> { rect.set(cx - 6f, cy - 6f, cx + 6f, cy + 3f); c.drawArc(rect, 20f, 140f, false, line) }
            Mouth.SAD -> { rect.set(cx - 5f, cy - 1f, cx + 5f, cy + 6f); c.drawArc(rect, 200f, 140f, false, line) }
            else -> {
                val (hw, hh) = when (m) {
                    Mouth.E -> 6f to 2.6f
                    Mouth.A -> 5f to 5.5f
                    Mouth.O -> 3.4f to 4.2f
                    else -> 6.5f to 4.5f // GRIN
                }
                fill.color = lipColor; rect.set(cx - hw - 1.2f, cy - hh - 1.2f, cx + hw + 1.2f, cy + hh + 1.2f)
                if (m == Mouth.GRIN) c.drawArc(rect, 0f, 180f, true, fill) else c.drawOval(rect, fill)
                fill.color = 0xFF5A1A24.toInt(); rect.set(cx - hw, cy - hh, cx + hw, cy + hh)
                if (m == Mouth.GRIN) c.drawArc(rect, 0f, 180f, true, fill) else c.drawOval(rect, fill)
                if (m == Mouth.A || m == Mouth.GRIN) {
                    fill.color = 0xFFE57373.toInt(); rect.set(cx - hw * 0.6f, cy + hh * 0.2f, cx + hw * 0.6f, cy + hh); c.drawOval(rect, fill)
                }
                if (m == Mouth.GRIN || m == Mouth.E) {
                    fill.color = Color.WHITE; rect.set(cx - hw + 1f, cy - (if (m == Mouth.GRIN) 0.5f else hh), cx + hw - 1f, cy + (if (m == Mouth.GRIN) 2f else -hh * 0.2f)); c.drawRect(rect, fill)
                }
            }
        }
    }

    private fun paintRobotBase(c: Canvas, s: CharacterStyle) {
        line.color = darken(s.skin, 0.5f); line.strokeWidth = 3f
        c.drawLine(0f, -46f, 0f, -58f, line)
        disc(c, 0f, -60f, 4.5f, s.hair)
        fill.color = darken(s.skin, 0.55f); rect.set(-23f, -49f, 23f, 2f); c.drawRoundRect(rect, 10f, 10f, fill)
        fill.color = s.skin; rect.set(-21f, -47f, 21f, 0f); c.drawRoundRect(rect, 9f, 9f, fill)
        fill.color = 0xFF263238.toInt(); rect.set(-14f, -37f, 21f, -17f); c.drawRoundRect(rect, 6f, 6f, fill)
    }

    private fun robotEyes(c: Canvas, e: Eyes) {
        val glow = 0xFF4DD0E1.toInt()
        for (x in floatArrayOf(-4f, 11f)) {
            when (e) {
                Eyes.BLINK -> { fill.color = glow; rect.set(x - 4f, -27f, x + 4f, -25f); c.drawRect(rect, fill) }
                Eyes.HAPPY -> { line.color = glow; line.strokeWidth = 2.5f; rect.set(x - 4f, -30f, x + 4f, -22f); c.drawArc(rect, 200f, 140f, false, line) }
                Eyes.ANGRY -> { fill.color = 0xFFFF5252.toInt(); c.drawCircle(x, -27f, 4f, fill) }
                else -> { fill.color = glow; c.drawCircle(x + if (e == Eyes.LOOK_LEFT) -1.5f else 0f, -27f, if (e == Eyes.SURPRISED) 5f else 4f, fill) }
            }
        }
    }

    private fun robotMouth(c: Canvas, m: Mouth) {
        val open = when (m) { Mouth.A, Mouth.GRIN -> 5f; Mouth.O -> 4f; Mouth.E -> 2.5f; else -> 1f }
        fill.color = 0xFF263238.toInt()
        for (i in 0 until 5) {
            val x = -6f + i * 5f
            rect.set(x, -9f - open, x + 3f, -7f + open); c.drawRoundRect(rect, 1.5f, 1.5f, fill)
        }
    }
}
