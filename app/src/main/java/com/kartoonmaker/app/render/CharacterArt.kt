package com.kartoonmaker.app.render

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

/** Draws an original, flat-shaded cartoon puppet from a rig pose. */
object CharacterArt {

    private const val INK = 0xFF2A1E2E.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private val path = Path()
    private val joints = Rig.Joints(Rig.COUNT)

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

    fun draw(c: Canvas, st: ObjState, style: CharacterStyle, lens: FloatArray = Rig.lengths(style)) {
        val j = Rig.solve(st.angles, st.rot, lens, joints)
        val w = style.width
        val robot = style.kind == BodyKind.ROBOT
        c.save()
        c.translate(st.x, st.y)
        c.scale(if (st.flip) -st.scale else st.scale, st.scale)

        // Back arm and leg are a shade darker for depth.
        drawArm(c, j, Rig.UARM_B, Rig.FARM_B, style, w, back = true)
        drawLeg(c, j, Rig.THIGH_B, Rig.SHIN_B, style, w, back = true)
        drawTorso(c, j, style, w, robot)
        drawLeg(c, j, Rig.THIGH_F, Rig.SHIN_F, style, w, back = false)
        // Neck
        limb(c, j.sx[Rig.NECK], j.sy[Rig.NECK], j.ex[Rig.NECK], j.ey[Rig.NECK], if (robot) 7f else 10f,
            if (robot) darken(style.skin, 0.8f) else style.skin)
        drawHead(c, j, st, style)
        drawArm(c, j, Rig.UARM_F, Rig.FARM_F, style, w, back = false)
        c.restore()
    }

    private fun drawArm(c: Canvas, j: Rig.Joints, up: Int, lo: Int, s: CharacterStyle, w: Float, back: Boolean) {
        val shade = if (back) 0.85f else 1f
        val sleeve = darken(s.shirt, shade)
        val skin = darken(if (s.kind == BodyKind.ROBOT) s.shirt else s.skin, shade)
        limb(c, j.sx[up], j.sy[up], j.ex[up], j.ey[up], 13f * w, sleeve)
        limb(c, j.sx[lo], j.sy[lo], j.ex[lo], j.ey[lo], 10f * w, if (s.kind == BodyKind.ROBOT) darken(s.skin, shade) else skin)
        disc(c, j.ex[lo], j.ey[lo], 6.5f * w, if (s.kind == BodyKind.ROBOT) darken(s.shoes, shade) else skin)
    }

    private fun drawLeg(c: Canvas, j: Rig.Joints, up: Int, lo: Int, s: CharacterStyle, w: Float, back: Boolean) {
        val shade = if (back) 0.85f else 1f
        val pants = darken(s.pants, shade)
        limb(c, j.sx[up], j.sy[up], j.ex[up], j.ey[up], 16f * w, pants)
        limb(c, j.sx[lo], j.sy[lo], j.ex[lo], j.ey[lo], 14f * w, pants)
        // Shoe follows shin direction, toe points forward (+x).
        c.save()
        c.translate(j.ex[lo], j.ey[lo])
        c.rotate(j.abs[lo] - 90f)
        oval(c, -9f, -5f, 19f, 7f, darken(s.shoes, shade))
        c.restore()
    }

    private fun drawTorso(c: Canvas, j: Rig.Joints, s: CharacterStyle, w: Float, robot: Boolean) {
        val len = j.let { kotlin.math.hypot(it.ex[Rig.TORSO] - it.sx[Rig.TORSO], it.ey[Rig.TORSO] - it.sy[Rig.TORSO]) }
        c.save()
        c.translate(j.sx[Rig.TORSO], j.sy[Rig.TORSO])
        c.rotate(j.abs[Rig.TORSO] + 90f)
        val hw = 18f * w
        // hips
        fill.color = darken(s.pants, 0.55f); rect.set(-hw - 1.5f, -8f, hw + 1.5f, 12f); c.drawRoundRect(rect, 9f, 9f, fill)
        fill.color = s.pants; rect.set(-hw, -6.5f, hw, 10.5f); c.drawRoundRect(rect, 8f, 8f, fill)
        // body
        val r = if (robot) 5f else 13f
        fill.color = darken(s.shirt, 0.55f); rect.set(-hw - 1.75f, -len - 5.75f, hw + 1.75f, 3.75f); c.drawRoundRect(rect, r, r, fill)
        fill.color = s.shirt; rect.set(-hw, -len - 4f, hw, 2f); c.drawRoundRect(rect, r, r, fill)
        if (robot) {
            fill.color = darken(s.shirt, 0.8f); rect.set(-hw * 0.6f, -len * 0.75f, hw * 0.6f, -len * 0.3f); c.drawRoundRect(rect, 4f, 4f, fill)
            fill.color = s.hair; c.drawCircle(-hw * 0.25f, -len * 0.52f, 3.5f, fill)
            fill.color = 0xFF4DD0E1.toInt(); c.drawCircle(hw * 0.25f, -len * 0.52f, 3.5f, fill)
        } else {
            // shirt highlight and collar
            fill.color = lighten(s.shirt, 0.18f); rect.set(-hw * 0.2f, -len - 2f, hw * 0.75f, -len * 0.25f); c.drawRoundRect(rect, 8f, 8f, fill)
            line.color = darken(s.shirt, 0.6f); line.strokeWidth = 2.5f
            c.drawLine(-6f, -len - 3f, 1f, -len + 5f, line)
            c.drawLine(8f, -len - 3f, 1f, -len + 5f, line)
            fill.color = darken(s.pants, 0.6f); rect.set(-hw, -4f, hw, 0f); c.drawRect(rect, fill)
        }
        c.restore()
    }

    private fun drawHead(c: Canvas, j: Rig.Joints, st: ObjState, s: CharacterStyle) {
        c.save()
        c.translate(j.ex[Rig.NECK], j.ey[Rig.NECK])
        c.rotate(j.abs[Rig.HEAD] + 90f)
        if (s.kind == BodyKind.ROBOT) {
            drawRobotHead(c, st, s)
            c.restore(); return
        }
        // Hair behind the head
        when (s.hairStyle) {
            HairStyle.LONG -> { fill.color = darken(s.hair, 0.55f); rect.set(-27f, -49f, 18f, 18f); c.drawRoundRect(rect, 18f, 18f, fill)
                fill.color = s.hair; rect.set(-25.5f, -47.5f, 16.5f, 16.5f); c.drawRoundRect(rect, 17f, 17f, fill) }
            HairStyle.BUN -> disc(c, -20f, -44f, 10f, s.hair)
            else -> {}
        }
        // Ear + face
        disc(c, -6f, -21f, 5.5f, s.skin)
        oval(c, -21f, -47f, 22f, 1f, s.skin)
        fill.color = lighten(s.skin, 0.12f); rect.set(-4f, -42f, 18f, -12f); c.drawOval(rect, fill)
        disc(c, -6f, -21f, 4.5f, s.skin)
        // cheek blush
        fill.color = Color.argb(60, 255, 90, 90); c.drawCircle(13f, -14f, 4f, fill)
        // nose
        line.color = darken(s.skin, 0.65f); line.strokeWidth = 2.2f
        c.drawLine(21f, -22f, 23.5f, -16f, line); c.drawLine(23.5f, -16f, 20f, -15f, line)
        if (s.beard) {
            fill.color = s.hair
            path.reset(); path.moveTo(-12f, -16f); path.quadTo(-6f, 8f, 10f, 4f); path.quadTo(22f, 0f, 22f, -10f)
            path.lineTo(19f, -12f); path.quadTo(11f, -6f, 4f, -12f); path.quadTo(-4f, -14f, -12f, -16f); path.close()
            c.drawPath(path, fill)
        }
        drawEyes(c, st.eyes, s)
        drawMouth(c, st.mouth, s)
        drawHairTop(c, s)
        if (s.glasses) {
            line.color = INK; line.strokeWidth = 2f
            c.drawCircle(4f, -24f, 6.5f, line); c.drawCircle(17f, -24f, 6.5f, line)
            c.drawLine(10.5f, -25f, 10.5f, -25f, line); c.drawLine(-2.5f, -25f, -8f, -27f, line)
        }
        c.restore()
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

    private fun drawRobotHead(c: Canvas, st: ObjState, s: CharacterStyle) {
        line.color = darken(s.skin, 0.5f); line.strokeWidth = 3f
        c.drawLine(0f, -46f, 0f, -58f, line)
        disc(c, 0f, -60f, 4.5f, s.hair)
        fill.color = darken(s.skin, 0.55f); rect.set(-23f, -49f, 23f, 2f); c.drawRoundRect(rect, 10f, 10f, fill)
        fill.color = s.skin; rect.set(-21f, -47f, 21f, 0f); c.drawRoundRect(rect, 9f, 9f, fill)
        fill.color = 0xFF263238.toInt(); rect.set(-14f, -37f, 21f, -17f); c.drawRoundRect(rect, 6f, 6f, fill)
        val glow = 0xFF4DD0E1.toInt()
        for (x in floatArrayOf(-4f, 11f)) {
            when (st.eyes) {
                Eyes.BLINK -> { fill.color = glow; rect.set(x - 4f, -27f, x + 4f, -25f); c.drawRect(rect, fill) }
                Eyes.HAPPY -> { line.color = glow; line.strokeWidth = 2.5f; rect.set(x - 4f, -30f, x + 4f, -22f); c.drawArc(rect, 200f, 140f, false, line) }
                Eyes.ANGRY -> { fill.color = 0xFFFF5252.toInt(); c.drawCircle(x, -27f, 4f, fill) }
                else -> { fill.color = glow; c.drawCircle(x + if (st.eyes == Eyes.LOOK_LEFT) -1.5f else 0f, -27f, if (st.eyes == Eyes.SURPRISED) 5f else 4f, fill) }
            }
        }
        // speaker grill mouth – bar height follows the mouth shape
        val open = when (st.mouth) { Mouth.A, Mouth.GRIN -> 5f; Mouth.O -> 4f; Mouth.E -> 2.5f; else -> 1f }
        fill.color = 0xFF263238.toInt()
        for (i in 0 until 5) {
            val x = -6f + i * 5f
            rect.set(x, -9f - open, x + 3f, -7f + open); c.drawRoundRect(rect, 1.5f, 1.5f, fill)
        }
    }
}
