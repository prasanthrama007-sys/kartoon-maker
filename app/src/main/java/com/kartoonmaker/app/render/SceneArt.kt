package com.kartoonmaker.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.kartoonmaker.app.model.BackgroundKind
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.PropKind
import com.kartoonmaker.app.model.PropObj
import com.kartoonmaker.app.model.STAGE_H
import com.kartoonmaker.app.model.STAGE_W
import com.kartoonmaker.app.render.CharacterArt.darken
import com.kartoonmaker.app.render.CharacterArt.lighten

object PropArt {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF222222.toInt(); textSize = 26f; isFakeBoldText = true }
    private val r = RectF()
    private val p = Path()

    fun defaultColor(k: PropKind): Int = when (k) {
        PropKind.TREE -> 0xFF43A047; PropKind.BUSH -> 0xFF388E3C; PropKind.HOUSE -> 0xFFEF8354
        PropKind.CAR -> 0xFFE53935; PropKind.TABLE -> 0xFF8D6E63; PropKind.CHAIR -> 0xFFA1887F
        PropKind.BALL -> 0xFF1E88E5; PropKind.CLOUD -> 0xFFFFFFFF; PropKind.SUN -> 0xFFFFC107
        PropKind.LAMP -> 0xFF455A64; PropKind.BOOK -> 0xFF8E24AA; PropKind.PHONE -> 0xFF263238
        PropKind.BUBBLE -> 0xFFFFFFFF; PropKind.SIGN -> 0xFF6D4C41
    }.toInt()

    /** Local bounds (anchor = bottom centre at 0,0). */
    fun bounds(k: PropKind, out: RectF): RectF = when (k) {
        PropKind.TREE -> out.apply { set(-130f, -400f, 130f, 0f) }
        PropKind.BUSH -> out.apply { set(-110f, -110f, 110f, 0f) }
        PropKind.HOUSE -> out.apply { set(-200f, -380f, 200f, 0f) }
        PropKind.CAR -> out.apply { set(-170f, -130f, 170f, 0f) }
        PropKind.TABLE -> out.apply { set(-120f, -110f, 120f, 0f) }
        PropKind.CHAIR -> out.apply { set(-45f, -170f, 45f, 0f) }
        PropKind.BALL -> out.apply { set(-32f, -64f, 32f, 0f) }
        PropKind.CLOUD -> out.apply { set(-150f, -110f, 150f, 0f) }
        PropKind.SUN -> out.apply { set(-110f, -220f, 110f, 0f) }
        PropKind.LAMP -> out.apply { set(-50f, -420f, 70f, 0f) }
        PropKind.BOOK -> out.apply { set(-32f, -26f, 32f, 0f) }
        PropKind.PHONE -> out.apply { set(-14f, -50f, 14f, 0f) }
        PropKind.BUBBLE -> out.apply { set(-170f, -190f, 170f, 0f) }
        PropKind.SIGN -> out.apply { set(-120f, -260f, 120f, 0f) }
    }

    private fun ink(c: Int) = darken(c, 0.5f)

    private fun shape(c: Canvas, color: Int, draw: (Paint) -> Unit) {
        line.color = ink(color); line.strokeWidth = 5f; draw(line)
        fill.color = color; fill.style = Paint.Style.FILL; draw(fill)
    }

    fun draw(c: Canvas, o: PropObj, st: ObjState) {
        c.save()
        c.translate(st.x, st.y)
        c.rotate(st.rot)
        c.scale(st.scale, st.scale)
        val col = o.color
        if (o.kind == PropKind.BUBBLE) { drawBubble(c, o, st.flip); c.restore(); return }
        if (o.kind == PropKind.SIGN) { drawSign(c, o, st.flip); c.restore(); return }
        if (st.flip) c.scale(-1f, 1f)
        when (o.kind) {
            PropKind.TREE -> {
                val trunk = 0xFF795548.toInt()
                shape(c, trunk) { pt -> r.set(-22f, -190f, 22f, 0f); c.drawRoundRect(r, 8f, 8f, pt) }
                shape(c, col) { pt -> c.drawCircle(-60f, -230f, 75f, pt); c.drawCircle(60f, -235f, 75f, pt); c.drawCircle(0f, -310f, 90f, pt) }
                fill.color = lighten(col, 0.2f); c.drawCircle(-20f, -330f, 35f, fill); c.drawCircle(50f, -260f, 25f, fill)
            }
            PropKind.BUSH -> {
                shape(c, col) { pt -> c.drawCircle(-55f, -45f, 50f, pt); c.drawCircle(50f, -45f, 52f, pt); c.drawCircle(0f, -65f, 58f, pt); r.set(-100f, -50f, 100f, 0f); c.drawRect(r, pt) }
                fill.color = 0xFFE91E63.toInt(); c.drawCircle(-30f, -80f, 7f, fill); c.drawCircle(35f, -60f, 7f, fill); c.drawCircle(5f, -30f, 7f, fill)
            }
            PropKind.HOUSE -> {
                shape(c, col) { pt -> r.set(-170f, -240f, 170f, 0f); c.drawRect(r, pt) }
                shape(c, 0xFF8E3B2E.toInt()) { pt -> p.reset(); p.moveTo(-200f, -230f); p.lineTo(0f, -380f); p.lineTo(200f, -230f); p.close(); c.drawPath(p, pt) }
                shape(c, 0xFF5D4037.toInt()) { pt -> r.set(-35f, -130f, 35f, 0f); c.drawRect(r, pt) }
                shape(c, 0xFFB3E5FC.toInt()) { pt -> r.set(-140f, -190f, -70f, -120f); c.drawRect(r, pt); r.set(70f, -190f, 140f, -120f); c.drawRect(r, pt) }
                line.color = ink(col); line.strokeWidth = 4f
                c.drawLine(-105f, -190f, -105f, -120f, line); c.drawLine(105f, -190f, 105f, -120f, line)
                fill.color = 0xFFFFD54F.toInt(); c.drawCircle(22f, -65f, 5f, fill)
            }
            PropKind.CAR -> {
                shape(c, col) { pt ->
                    p.reset(); p.moveTo(-165f, -40f); p.lineTo(-160f, -85f); p.lineTo(-90f, -90f); p.lineTo(-50f, -130f)
                    p.lineTo(60f, -130f); p.lineTo(105f, -90f); p.lineTo(160f, -80f); p.lineTo(165f, -40f); p.close(); c.drawPath(p, pt)
                }
                shape(c, 0xFFB3E5FC.toInt()) { pt ->
                    p.reset(); p.moveTo(-75f, -92f); p.lineTo(-43f, -120f); p.lineTo(0f, -120f); p.lineTo(0f, -92f); p.close(); c.drawPath(p, pt)
                    p.reset(); p.moveTo(10f, -92f); p.lineTo(10f, -120f); p.lineTo(55f, -120f); p.lineTo(88f, -92f); p.close(); c.drawPath(p, pt)
                }
                fill.color = 0xFFFFEB3B.toInt(); c.drawCircle(155f, -65f, 9f, fill)
                for (x in floatArrayOf(-95f, 95f)) {
                    shape(c, 0xFF263238.toInt()) { pt -> c.drawCircle(x, -32f, 32f, pt) }
                    fill.color = 0xFFB0BEC5.toInt(); c.drawCircle(x, -32f, 13f, fill)
                }
            }
            PropKind.TABLE -> {
                shape(c, darken(col, 0.85f)) { pt -> r.set(-100f, -100f, -82f, 0f); c.drawRect(r, pt); r.set(82f, -100f, 100f, 0f); c.drawRect(r, pt) }
                shape(c, col) { pt -> r.set(-120f, -110f, 120f, -88f); c.drawRoundRect(r, 6f, 6f, pt) }
            }
            PropKind.CHAIR -> {
                shape(c, col) { pt ->
                    r.set(-40f, -170f, -26f, 0f); c.drawRect(r, pt); r.set(30f, -85f, 44f, 0f); c.drawRect(r, pt)
                    r.set(-45f, -90f, 45f, -74f); c.drawRoundRect(r, 4f, 4f, pt); r.set(-40f, -170f, -20f, -90f); c.drawRect(r, pt)
                }
            }
            PropKind.BALL -> {
                shape(c, col) { pt -> c.drawCircle(0f, -32f, 32f, pt) }
                line.color = Color.WHITE; line.strokeWidth = 6f; r.set(-32f, -64f, 32f, 0f); c.drawArc(r, 200f, 90f, false, line)
                fill.color = Color.argb(140, 255, 255, 255); c.drawCircle(-10f, -45f, 8f, fill)
            }
            PropKind.CLOUD -> {
                fill.color = Color.argb(240, Color.red(col), Color.green(col), Color.blue(col))
                c.drawCircle(-80f, -40f, 45f, fill); c.drawCircle(-20f, -65f, 60f, fill); c.drawCircle(55f, -55f, 50f, fill); c.drawCircle(100f, -35f, 35f, fill)
                r.set(-120f, -45f, 130f, 0f); c.drawRoundRect(r, 25f, 25f, fill)
            }
            PropKind.SUN -> {
                line.color = col; line.strokeWidth = 10f
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    c.drawLine((Math.cos(a) * 80).toFloat(), (-110 + Math.sin(a) * 80).toFloat(), (Math.cos(a) * 108).toFloat(), (-110 + Math.sin(a) * 108).toFloat(), line)
                }
                fill.shader = RadialGradient(-15f, -125f, 75f, lighten(col, 0.5f), col, Shader.TileMode.CLAMP)
                c.drawCircle(0f, -110f, 68f, fill); fill.shader = null
            }
            PropKind.LAMP -> {
                shape(c, col) { pt -> r.set(-8f, -400f, 8f, 0f); c.drawRect(r, pt); r.set(-30f, -14f, 30f, 0f); c.drawRoundRect(r, 6f, 6f, pt)
                    r.set(-4f, -410f, 60f, -396f); c.drawRect(r, pt) }
                fill.color = Color.argb(70, 255, 236, 140); c.drawCircle(55f, -370f, 45f, fill)
                shape(c, 0xFFFFE082.toInt()) { pt -> r.set(40f, -396f, 70f, -372f); c.drawOval(r, pt) }
            }
            PropKind.BOOK -> {
                shape(c, col) { pt -> r.set(-32f, -26f, 32f, 0f); c.drawRoundRect(r, 4f, 4f, pt) }
                fill.color = Color.WHITE; r.set(-28f, -8f, 28f, -3f); c.drawRect(r, fill)
            }
            PropKind.PHONE -> {
                shape(c, col) { pt -> r.set(-14f, -50f, 14f, 0f); c.drawRoundRect(r, 5f, 5f, pt) }
                fill.color = 0xFF64B5F6.toInt(); r.set(-11f, -46f, 11f, -6f); c.drawRect(r, fill)
            }
            else -> {}
        }
        c.restore()
    }

    private fun wrapped(t: String, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(t, 0, t.length, text, width).setAlignment(Layout.Alignment.ALIGN_CENTER).build()

    private fun drawBubble(c: Canvas, o: PropObj, flip: Boolean) {
        val s = if (flip) -1f else 1f
        shape(c, o.color) { pt ->
            r.set(-170f, -190f, 170f, -50f); c.drawRoundRect(r, 50f, 50f, pt)
            p.reset(); p.moveTo(s * -40f, -60f); p.lineTo(s * -90f, 0f); p.lineTo(s * 10f, -58f); p.close(); c.drawPath(p, pt)
        }
        fill.color = o.color; r.set(-165f, -185f, 165f, -55f); c.drawRoundRect(r, 46f, 46f, fill)
        val t = o.text.ifBlank { "Hello!" }
        text.textSize = 30f
        val lay = wrapped(t, 290)
        c.save(); c.translate(-145f, -120f - lay.height / 2f); lay.draw(c); c.restore()
    }

    private fun drawSign(c: Canvas, o: PropObj, flip: Boolean) {
        shape(c, darken(o.color, 0.9f)) { pt -> r.set(-10f, -160f, 10f, 0f); c.drawRect(r, pt) }
        shape(c, o.color) { pt -> r.set(-120f, -260f, 120f, -150f); c.drawRoundRect(r, 10f, 10f, pt) }
        fill.color = lighten(o.color, 0.75f); r.set(-108f, -248f, 108f, -162f); c.drawRoundRect(r, 6f, 6f, fill)
        text.textSize = 28f
        val lay = wrapped(o.text.ifBlank { "Welcome" }, 200)
        c.save(); c.translate(-100f, -205f - lay.height / 2f); lay.draw(c); c.restore()
    }
}

object BackgroundArt {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val p = Path()
    private val W = STAGE_W
    private val H = STAGE_H

    private fun grad(top: Int, bottom: Int, y0: Float, y1: Float) {
        fill.shader = LinearGradient(0f, y0, 0f, y1, top, bottom, Shader.TileMode.CLAMP)
    }

    private fun rect(c: Canvas, l: Float, t: Float, rr: Float, b: Float, color: Int) {
        fill.shader = null; fill.color = color; r.set(l, t, rr, b); c.drawRect(r, fill)
    }

    fun draw(c: Canvas, kind: BackgroundKind, color: Int, image: Bitmap?) {
        fill.shader = null
        when (kind) {
            BackgroundKind.PLAIN -> rect(c, 0f, 0f, W, H, color)
            BackgroundKind.GREEN_SCREEN -> rect(c, 0f, 0f, W, H, 0xFF00B140.toInt())
            BackgroundKind.IMAGE -> {
                rect(c, 0f, 0f, W, H, 0xFF222222.toInt())
                if (image != null) {
                    val s = maxOf(W / image.width, H / image.height)
                    val dw = image.width * s
                    val dh = image.height * s
                    r.set((W - dw) / 2, (H - dh) / 2, (W + dw) / 2, (H + dh) / 2)
                    c.drawBitmap(image, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
            BackgroundKind.PARK -> park(c)
            BackgroundKind.CLASSROOM -> classroom(c)
            BackgroundKind.CITY_NIGHT -> city(c)
            BackgroundKind.BEDROOM -> bedroom(c)
            BackgroundKind.ROAD -> road(c)
            BackgroundKind.BEACH -> beach(c)
        }
        fill.shader = null
    }

    private fun park(c: Canvas) {
        grad(0xFF6EC6FF.toInt(), 0xFFD6F1FF.toInt(), 0f, 760f); r.set(0f, 0f, W, H); c.drawRect(r, fill)
        fill.shader = null
        fill.color = 0xFF8BC34A.toInt(); c.drawCircle(350f, 1150f, 650f, fill)
        fill.color = 0xFF7CB342.toInt(); c.drawCircle(1500f, 1250f, 800f, fill)
        grad(0xFF66BB6A.toInt(), 0xFF2E7D32.toInt(), 800f, H); r.set(0f, 800f, W, H); c.drawRect(r, fill)
        fill.shader = null
        fill.color = 0xFFBCAAA4.toInt()
        p.reset(); p.moveTo(820f, 800f); p.lineTo(1100f, 800f); p.lineTo(1350f, H); p.lineTo(600f, H); p.close(); c.drawPath(p, fill)
        fill.color = Color.WHITE
        c.drawCircle(300f, 160f, 50f, fill); c.drawCircle(370f, 140f, 65f, fill); c.drawCircle(440f, 170f, 45f, fill)
        c.drawCircle(1400f, 220f, 40f, fill); c.drawCircle(1460f, 200f, 55f, fill); c.drawCircle(1520f, 225f, 38f, fill)
        fill.color = 0xFF2E7D32.toInt()
        for (i in 0 until 9) { val x = 80f + i * 230f; c.drawCircle(x, 790f, 55f, fill) }
    }

    private fun classroom(c: Canvas) {
        rect(c, 0f, 0f, W, H, 0xFFF3E5AB.toInt())
        rect(c, 0f, 820f, W, H, 0xFFB08968.toInt())
        rect(c, 0f, 805f, W, 825f, 0xFF7F5539.toInt())
        rect(c, 440f, 150f, 1480f, 600f, 0xFF6D4C41.toInt())
        rect(c, 460f, 170f, 1460f, 580f, 0xFF2E5E4E.toInt())
        fill.color = Color.argb(200, 255, 255, 255); fill.strokeWidth = 6f
        fill.style = Paint.Style.STROKE
        c.drawLine(520f, 250f, 700f, 250f, fill); c.drawLine(520f, 320f, 820f, 320f, fill); c.drawLine(1050f, 260f, 1150f, 420f, fill)
        c.drawCircle(1250f, 330f, 70f, fill)
        fill.style = Paint.Style.FILL
        rect(c, 90f, 180f, 330f, 520f, 0xFF90CAF9.toInt())
        rect(c, 205f, 180f, 215f, 520f, 0xFFFFFFFF.toInt()); rect(c, 90f, 345f, 330f, 355f, 0xFFFFFFFF.toInt())
        fill.color = 0xFF5D4037.toInt(); c.drawCircle(1700f, 230f, 70f, fill)
        fill.color = Color.WHITE; c.drawCircle(1700f, 230f, 60f, fill)
        fill.color = 0xFF333333.toInt(); fill.strokeWidth = 5f; fill.style = Paint.Style.STROKE
        c.drawLine(1700f, 230f, 1700f, 190f, fill); c.drawLine(1700f, 230f, 1730f, 240f, fill); fill.style = Paint.Style.FILL
    }

    private fun city(c: Canvas) {
        grad(0xFF0D1B3E.toInt(), 0xFF3A2C6B.toInt(), 0f, 850f); r.set(0f, 0f, W, H); c.drawRect(r, fill); fill.shader = null
        fill.color = 0xFFFFF8E1.toInt(); c.drawCircle(1600f, 170f, 70f, fill)
        fill.color = 0xFF0D1B3E.toInt(); c.drawCircle(1630f, 150f, 62f, fill)
        fill.color = Color.WHITE
        val rnd = java.util.Random(7)
        repeat(60) { c.drawCircle(rnd.nextFloat() * W, rnd.nextFloat() * 500f, 1.5f + rnd.nextFloat() * 2f, fill) }
        var x = 0f
        val rb = java.util.Random(11)
        while (x < W) {
            val bw = 120f + rb.nextFloat() * 140f
            val bh = 250f + rb.nextFloat() * 400f
            rect(c, x, 860f - bh, x + bw - 8f, 860f, if (rb.nextBoolean()) 0xFF1E2A4A.toInt() else 0xFF26355C.toInt())
            var wy = 860f - bh + 25f
            while (wy < 830f) {
                var wx = x + 15f
                while (wx < x + bw - 35f) {
                    if (rb.nextFloat() < 0.55f) rect(c, wx, wy, wx + 16f, wy + 22f, 0xFFFFD54F.toInt())
                    wx += 30f
                }
                wy += 40f
            }
            x += bw
        }
        rect(c, 0f, 860f, W, H, 0xFF37474F.toInt())
        for (i in 0 until 10) rect(c, i * 200f + 40f, 960f, i * 200f + 150f, 972f, 0xFFFFFFFF.toInt())
    }

    private fun bedroom(c: Canvas) {
        rect(c, 0f, 0f, W, H, 0xFFB39DDB.toInt())
        rect(c, 0f, 830f, W, H, 0xFF8D6E63.toInt())
        rect(c, 0f, 815f, W, 835f, 0xFFF5F5F5.toInt())
        // window
        rect(c, 1250f, 170f, 1650f, 520f, 0xFFFFFFFF.toInt()); rect(c, 1265f, 185f, 1635f, 505f, 0xFF81D4FA.toInt())
        rect(c, 1445f, 185f, 1455f, 505f, 0xFFFFFFFF.toInt())
        rect(c, 1210f, 150f, 1290f, 560f, 0xFFE57373.toInt()); rect(c, 1610f, 150f, 1690f, 560f, 0xFFE57373.toInt())
        // bed
        rect(c, 120f, 560f, 160f, 830f, 0xFF6D4C41.toInt())
        rect(c, 150f, 660f, 800f, 760f, 0xFF90CAF9.toInt()); rect(c, 150f, 760f, 800f, 830f, 0xFF6D4C41.toInt())
        rect(c, 170f, 620f, 330f, 670f, 0xFFFFFFFF.toInt())
        // poster
        rect(c, 600f, 200f, 860f, 420f, 0xFFFFF59D.toInt())
        fill.color = 0xFFFF7043.toInt(); c.drawCircle(730f, 310f, 60f, fill)
    }

    private fun road(c: Canvas) {
        grad(0xFFFFCC80.toInt(), 0xFFFFF3E0.toInt(), 0f, 700f); r.set(0f, 0f, W, H); c.drawRect(r, fill); fill.shader = null
        fill.color = 0xFFA1887F.toInt()
        p.reset(); p.moveTo(0f, 720f); p.lineTo(300f, 520f); p.lineTo(620f, 700f); p.lineTo(1000f, 480f); p.lineTo(1400f, 700f); p.lineTo(1700f, 560f); p.lineTo(W, 720f); p.close(); c.drawPath(p, fill)
        rect(c, 0f, 700f, W, H, 0xFFC5E1A5.toInt())
        rect(c, 0f, 840f, W, 1000f, 0xFFD7B98E.toInt())
        rect(c, 0f, 1000f, W, H, 0xFF9CCC65.toInt())
        fill.color = 0xFF689F38.toInt()
        for (i in 0 until 7) { val x = 120f + i * 300f; rect(c, x - 10f, 620f, x + 10f, 700f, 0xFF6D4C41.toInt()); fill.color = 0xFF558B2F.toInt(); c.drawCircle(x, 600f, 60f, fill) }
    }

    private fun beach(c: Canvas) {
        grad(0xFF4FC3F7.toInt(), 0xFFE1F5FE.toInt(), 0f, 600f); r.set(0f, 0f, W, H); c.drawRect(r, fill); fill.shader = null
        fill.color = 0xFFFFEE58.toInt(); c.drawCircle(1600f, 180f, 80f, fill)
        grad(0xFF0288D1.toInt(), 0xFF4FC3F7.toInt(), 560f, 800f); r.set(0f, 560f, W, 800f); c.drawRect(r, fill); fill.shader = null
        fill.color = Color.argb(150, 255, 255, 255)
        for (i in 0 until 12) { r.set(i * 170f, 640f + (i % 3) * 40f, i * 170f + 90f, 648f + (i % 3) * 40f); c.drawRoundRect(r, 4f, 4f, fill) }
        fill.color = 0xFFFFE0B2.toInt()
        p.reset(); p.moveTo(0f, 800f); p.quadTo(W / 2, 740f, W, 800f); p.lineTo(W, H); p.lineTo(0f, H); p.close(); c.drawPath(p, fill)
        // palm
        fill.color = 0xFF8D6E63.toInt(); p.reset(); p.moveTo(200f, 900f); p.quadTo(230f, 650f, 320f, 420f); p.lineTo(345f, 430f); p.quadTo(260f, 660f, 240f, 900f); p.close(); c.drawPath(p, fill)
        fill.color = 0xFF388E3C.toInt()
        for (a in listOf(-160, -120, -60, -20, 20)) {
            c.save(); c.translate(330f, 425f); c.rotate(a.toFloat()); r.set(0f, -18f, 170f, 18f); c.drawOval(r, fill); c.restore()
        }
    }
}
