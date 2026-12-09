package com.kartoonmaker.app.anim

import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.Easing
import com.kartoonmaker.app.model.Keyframe
import com.kartoonmaker.app.model.Rig

/** Angle order: torso, neck, head, back upper arm, back forearm, front upper arm, front forearm, back thigh, back shin, front thigh, front shin. */
object Poses {
    val presets: List<Pair<String, FloatArray>> = listOf(
        "Stand" to Rig.restAngles(),
        "Wave" to floatArrayOf(-90f, 0f, 0f, 185f, -12f, 50f, -60f, 95f, 2f, 84f, 4f),
        "Point" to floatArrayOf(-90f, 0f, 0f, 185f, -12f, 92f, -4f, 95f, 2f, 84f, 4f),
        "Hips" to floatArrayOf(-90f, 0f, 0f, 215f, -120f, 145f, 120f, 95f, 2f, 84f, 4f),
        "Think" to floatArrayOf(-90f, 0f, 10f, 185f, -12f, 140f, -150f, 95f, 2f, 84f, 4f),
        "Shrug" to floatArrayOf(-90f, -4f, -6f, 235f, -110f, 125f, 110f, 95f, 2f, 84f, 4f),
        "Cheer" to floatArrayOf(-90f, 0f, -8f, -25f, -15f, 25f, -15f, 98f, 2f, 82f, 4f),
        "Sit" to floatArrayOf(-92f, 0f, 0f, 175f, -40f, 160f, -50f, 5f, 85f, -5f, 90f),
        "Walk A" to floatArrayOf(-88f, 0f, 0f, 160f, -20f, 205f, -10f, 115f, 25f, 65f, 10f),
        "Walk B" to floatArrayOf(-88f, 0f, 0f, 205f, -10f, 160f, -20f, 65f, 10f, 115f, 25f),
        "Run" to floatArrayOf(-75f, -5f, -5f, 140f, -90f, 225f, -80f, 125f, 70f, 45f, 20f),
        "Jump" to floatArrayOf(-90f, 0f, -5f, -20f, -10f, 20f, -10f, 60f, 70f, 40f, 80f),
    )

    /** Adds a walk cycle starting at [startFrame] lasting [frames], moving the character forward. */
    fun autoWalk(c: CharacterObj, startFrame: Int, frames: Int, fps: Int) {
        val start = Animator.keyedState(c, startFrame.toFloat())
        val dir = if (start.flip) -1f else 1f
        val step = (fps / 4).coerceAtLeast(3) // frames per contact pose
        val stride = 34f * start.scale * c.style.height
        val walkA = presets.first { it.first == "Walk A" }.second
        val walkB = presets.first { it.first == "Walk B" }.second
        val pass = Rig.restAngles().also { it[Rig.SHIN_B] = 25f; it[Rig.SHIN_F] = 4f }
        val endFrame = startFrame + frames
        c.keys.removeAll { it.frame in startFrame..endFrame }
        var f = startFrame
        var i = 0
        while (f <= endFrame) {
            val st = start.copy()
            st.x = start.x + dir * stride * (f - startFrame) / step
            val pose = when (i % 4) { 0 -> walkA; 1 -> pass; 2 -> walkB; else -> pass }
            st.angles = pose.copyOf()
            st.y = start.y + if (i % 2 == 1) -3f * start.scale else 0f
            c.keys.add(Keyframe(f, st, Easing.LINEAR))
            f += step
            i++
        }
        // settle into a standing pose at the end
        val last = c.keys.filter { it.frame <= endFrame }.maxByOrNull { it.frame }
        if (last != null) {
            val st = last.state.copy(); st.angles = Rig.restAngles(); st.y = start.y
            c.keys.removeAll { it.frame == last.frame + step }
            c.keys.add(Keyframe(last.frame + step, st, Easing.EASE))
        }
        c.keys.sortBy { it.frame }
    }
}
