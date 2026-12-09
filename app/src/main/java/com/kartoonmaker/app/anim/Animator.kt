package com.kartoonmaker.app.anim

import com.kartoonmaker.app.model.CameraKey
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.Easing
import com.kartoonmaker.app.model.Eyes
import com.kartoonmaker.app.model.Keyframe
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.STAGE_H
import com.kartoonmaker.app.model.STAGE_W
import com.kartoonmaker.app.model.SceneObject
import kotlin.math.abs

data class Cam(val cx: Float, val cy: Float, val zoom: Float)

object Animator {

    private fun ease(t: Float, e: Easing): Float = when (e) {
        Easing.LINEAR -> t
        Easing.STEP -> 0f
        Easing.EASE -> t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Index of the last key with frame <= f, or -1. Keys are kept sorted. */
    private fun <T> floorIndex(list: List<T>, f: Int, frameOf: (T) -> Int): Int {
        var lo = 0
        var hi = list.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (frameOf(list[mid]) <= f) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }

    fun keyedState(obj: SceneObject, frame: Float): ObjState {
        val keys = obj.keys
        if (keys.isEmpty()) return obj.base.copy()
        val i = floorIndex(keys, frame.toInt()) { it.frame }
        if (i < 0) return keys[0].state.copy()
        if (i >= keys.size - 1) return keys[i].state.copy()
        val a = keys[i]
        val b = keys[i + 1]
        val span = (b.frame - a.frame).coerceAtLeast(1)
        val t = ease(((frame - a.frame) / span).coerceIn(0f, 1f), a.easing)
        val sa = a.state
        val sb = b.state
        val angles = FloatArray(sa.angles.size) { k -> lerp(sa.angles[k], sb.angles.getOrElse(k) { sa.angles[k] }, t) }
        return ObjState(
            x = lerp(sa.x, sb.x, t),
            y = lerp(sa.y, sb.y, t),
            rot = lerp(sa.rot, sb.rot, t),
            scale = lerp(sa.scale, sb.scale, t),
            flip = if (t < 1f) sa.flip else sb.flip,
            angles = angles,
            eyes = if (t < 1f) sa.eyes else sb.eyes,
            mouth = if (t < 1f) sa.mouth else sb.mouth,
        )
    }

    /** Final state including lip-sync and automatic blinking. */
    fun stateAt(obj: SceneObject, frame: Float, fps: Int): ObjState {
        val st = keyedState(obj, frame)
        if (obj is CharacterObj) {
            val f = frame.toInt()
            val ls = obj.lipSync
            if (ls.isNotEmpty() && f >= ls.first().frame && f <= ls.last().frame) {
                val i = floorIndex(ls, f) { it.frame }
                if (i >= 0) st.mouth = ls[i].mouth
            }
            if (obj.autoBlink && st.eyes == Eyes.OPEN) {
                val h = abs(obj.id.hashCode())
                val cycle = (fps * 3.4f).toInt() + h % (fps + 1)
                val phase = (f + h) % cycle
                if (phase < (fps / 8).coerceAtLeast(2)) st.eyes = Eyes.BLINK
            }
        }
        return st
    }

    fun cameraAt(p: Project, frame: Float): Cam {
        val keys = p.cameraKeys
        if (keys.isEmpty()) return Cam(STAGE_W / 2, STAGE_H / 2, 1f)
        val i = floorIndex(keys, frame.toInt()) { it.frame }
        if (i < 0) return keys[0].let { Cam(it.cx, it.cy, it.zoom) }
        if (i >= keys.size - 1) return keys[i].let { Cam(it.cx, it.cy, it.zoom) }
        val a = keys[i]
        val b = keys[i + 1]
        val span = (b.frame - a.frame).coerceAtLeast(1)
        val t = ease(((frame - a.frame) / span).coerceIn(0f, 1f), a.easing)
        return Cam(lerp(a.cx, b.cx, t), lerp(a.cy, b.cy, t), lerp(a.zoom, b.zoom, t))
    }

    /** Insert or replace the key at [frame], keeping the list sorted. */
    fun upsertKey(obj: SceneObject, frame: Int, state: ObjState) {
        val existing = obj.keys.indexOfFirst { it.frame == frame }
        if (existing >= 0) {
            obj.keys[existing].state = state
        } else {
            val easing = obj.keys.lastOrNull { it.frame < frame }?.easing ?: Easing.EASE
            obj.keys.add(Keyframe(frame, state, easing))
            obj.keys.sortBy { it.frame }
        }
    }

    fun upsertCamera(p: Project, frame: Int, cam: Cam) {
        val existing = p.cameraKeys.indexOfFirst { it.frame == frame }
        if (existing >= 0) {
            p.cameraKeys[existing].apply { cx = cam.cx; cy = cam.cy; zoom = cam.zoom }
        } else {
            p.cameraKeys.add(CameraKey(frame, cam.cx, cam.cy, cam.zoom))
            p.cameraKeys.sortBy { it.frame }
        }
    }
}
