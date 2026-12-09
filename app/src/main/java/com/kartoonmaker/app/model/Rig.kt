package com.kartoonmaker.app.model

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A simple 11-bone 2D skeleton. Root sits at the hip. Angles are degrees,
 * 0 = pointing right (+x), 90 = pointing down (+y, screen space).
 * Each bone's local angle is added to its parent's absolute angle.
 */
object Rig {
    const val TORSO = 0
    const val NECK = 1
    const val HEAD = 2
    const val UARM_B = 3
    const val FARM_B = 4
    const val UARM_F = 5
    const val FARM_F = 6
    const val THIGH_B = 7
    const val SHIN_B = 8
    const val THIGH_F = 9
    const val SHIN_F = 10
    const val COUNT = 11

    val parent = intArrayOf(-1, TORSO, NECK, TORSO, UARM_B, TORSO, UARM_F, -1, THIGH_B, -1, THIGH_F)
    private val baseLen = floatArrayOf(62f, 10f, 44f, 36f, 34f, 36f, 34f, 46f, 44f, 46f, 44f)
    private val rest = floatArrayOf(-90f, 0f, 0f, 185f, -12f, 170f, -18f, 95f, 2f, 84f, 4f)

    /** Distance from hip down to the sole at rest, unscaled. */
    const val HIP_TO_FOOT = 94f

    fun restAngles(): FloatArray = rest.copyOf()

    fun lengths(style: CharacterStyle?): FloatArray {
        val h = style?.height ?: 1f
        return FloatArray(COUNT) { i ->
            when (i) {
                HEAD, NECK -> baseLen[i]
                else -> baseLen[i] * h
            }
        }
    }

    class Joints(n: Int) {
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        val ex = FloatArray(n)
        val ey = FloatArray(n)
        val abs = FloatArray(n)
    }

    /** Forward kinematics in character-local space (root at 0,0, before flip/scale). */
    fun solve(angles: FloatArray, rootRot: Float, lens: FloatArray, out: Joints = Joints(COUNT)): Joints {
        for (i in 0 until COUNT) {
            val p = parent[i]
            val parentAbs = if (p >= 0) out.abs[p] else rootRot
            val a = parentAbs + angles[i]
            out.abs[i] = a
            val sx = if (p >= 0) out.ex[p] else 0f
            val sy = if (p >= 0) out.ey[p] else 0f
            out.sx[i] = sx
            out.sy[i] = sy
            val r = Math.toRadians(a.toDouble())
            out.ex[i] = sx + lens[i] * cos(r).toFloat()
            out.ey[i] = sy + lens[i] * sin(r).toFloat()
        }
        return out
    }

    fun norm(a: Float): Float {
        var v = a % 360f
        if (v > 180f) v -= 360f
        if (v < -180f) v += 360f
        return v
    }

    /** Keep a new angle continuous with the previous value so tweens never spin the long way. */
    fun unwrap(prev: Float, next: Float): Float = prev + norm(next - prev)

    private fun deg(y: Float, x: Float): Float = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat()

    /** Rotate [bone] so its tip points at the local target. */
    fun pointBone(angles: FloatArray, rootRot: Float, lens: FloatArray, bone: Int, tx: Float, ty: Float) {
        val j = solve(angles, rootRot, lens)
        val p = parent[bone]
        val parentAbs = if (p >= 0) j.abs[p] else rootRot
        val want = deg(ty - j.sy[bone], tx - j.sx[bone])
        angles[bone] = unwrap(angles[bone], want - parentAbs)
    }

    /** Two-bone IK: place the tip of [lower] at the local target, keeping the current bend direction. */
    fun ik2(angles: FloatArray, rootRot: Float, lens: FloatArray, upper: Int, lower: Int, tx: Float, ty: Float) {
        val j = solve(angles, rootRot, lens)
        val sx = j.sx[upper]
        val sy = j.sy[upper]
        val l1 = lens[upper]
        val l2 = lens[lower]
        var dx = tx - sx
        var dy = ty - sy
        var d = hypot(dx, dy)
        val maxD = (l1 + l2) * 0.999f
        val minD = abs(l1 - l2) + 0.5f
        if (d < 0.0001f) { dx = 0f; dy = 1f; d = 1f }
        val dc = d.coerceIn(minD, maxD)
        val base = deg(dy, dx)
        val cosA = ((l1 * l1 + dc * dc - l2 * l2) / (2 * l1 * dc)).coerceIn(-1f, 1f)
        val alpha = Math.toDegrees(acos(cosA.toDouble())).toFloat()
        val currentBend = norm(angles[lower])
        val wantSign = if (abs(currentBend) < 1f) (if (upper == THIGH_B || upper == THIGH_F) 1f else -1f) else Math.signum(currentBend)
        val p = parent[upper]
        val parentAbs = if (p >= 0) j.abs[p] else rootRot
        var bestUpper = 0f
        var bestLower = 0f
        var found = false
        for (s in floatArrayOf(1f, -1f)) {
            val upAbs = base + s * alpha
            val r = Math.toRadians(upAbs.toDouble())
            val elx = sx + l1 * cos(r).toFloat()
            val ely = sy + l1 * sin(r).toFloat()
            // Aim the lower bone at the (clamped) target along the same direction.
            val cx = sx + dx / d * dc
            val cy = sy + dy / d * dc
            val loAbs = deg(cy - ely, cx - elx)
            val loLocal = norm(loAbs - upAbs)
            if (!found || Math.signum(loLocal) == wantSign) {
                bestUpper = upAbs
                bestLower = loLocal
                found = true
                if (Math.signum(loLocal) == wantSign) break
            }
        }
        angles[upper] = unwrap(angles[upper], bestUpper - parentAbs)
        angles[lower] = unwrap(angles[lower], bestLower)
    }

    // ---- world <-> local helpers ----
    fun toWorldX(st: ObjState, lx: Float): Float = st.x + st.scale * (if (st.flip) -lx else lx)
    fun toWorldY(st: ObjState, ly: Float): Float = st.y + st.scale * ly
    fun toLocalX(st: ObjState, wx: Float): Float = (wx - st.x) / st.scale * (if (st.flip) -1f else 1f)
    fun toLocalY(st: ObjState, wy: Float): Float = (wy - st.y) / st.scale
}

/** Ready-made original cast. */
object Cast {
    private fun c(hex: Long) = hex.toInt()

    val presets: List<CharacterStyle> get() = listOf(
        CharacterStyle("Arjun", skin = c(0xFFE0A77A), hair = c(0xFF2B1B12), hairStyle = HairStyle.SHORT,
            shirt = c(0xFF2F80ED), pants = c(0xFF2D3142), shoes = c(0xFF5C3B28)),
        CharacterStyle("Priya", skin = c(0xFFD99A6C), hair = c(0xFF1C120D), hairStyle = HairStyle.LONG,
            shirt = c(0xFFE84A7F), pants = c(0xFF3D348B), shoes = c(0xFF7A2E4A), lipstick = true, width = 0.92f),
        CharacterStyle("Dadaji", skin = c(0xFFC98B5E), hair = c(0xFFE8E8E8), hairStyle = HairStyle.BALD,
            shirt = c(0xFFF2E8CF), pants = c(0xFF8D6E63), shoes = c(0xFF4E342E), glasses = true, beard = true, width = 1.1f),
        CharacterStyle("Zoya", skin = c(0xFFF1C27D), hair = c(0xFF6D3A1E), hairStyle = HairStyle.BUN,
            shirt = c(0xFF27AE60), pants = c(0xFF1F3A5F), shoes = c(0xFF222222), width = 0.9f),
        CharacterStyle("Chintu", skin = c(0xFFE8B48A), hair = c(0xFF3A2418), hairStyle = HairStyle.SPIKY,
            shirt = c(0xFFF2C94C), pants = c(0xFF2F80ED), shoes = c(0xFFEB5757), height = 0.72f, width = 0.9f),
        CharacterStyle("Inspector Raj", skin = c(0xFFB97A50), hair = c(0xFF1A1A1A), hairStyle = HairStyle.CAP,
            shirt = c(0xFFC8A165), pants = c(0xFF8B6B3E), shoes = c(0xFF1A1A1A), width = 1.15f),
        CharacterStyle("Bolt-7", kind = BodyKind.ROBOT, skin = c(0xFFB0BEC5), hair = c(0xFFFF5252), hairStyle = HairStyle.BALD,
            shirt = c(0xFF78909C), pants = c(0xFF546E7A), shoes = c(0xFF37474F)),
    )

    val palette: List<Int> = listOf(
        0xFFFFE0BD, 0xFFF1C27D, 0xFFE0A77A, 0xFFC98B5E, 0xFF8D5524, 0xFF5A3825,
        0xFF1A1A1A, 0xFF6D3A1E, 0xFFE8E8E8, 0xFFFFD54F, 0xFFEB5757, 0xFFE84A7F,
        0xFF9B51E0, 0xFF3D348B, 0xFF2F80ED, 0xFF56CCF2, 0xFF27AE60, 0xFF1F3A5F,
        0xFFF2994A, 0xFFF2E8CF, 0xFF8B6B3E, 0xFF78909C, 0xFFFFFFFF, 0xFF2D3142,
    ).map { it.toInt() }
}
