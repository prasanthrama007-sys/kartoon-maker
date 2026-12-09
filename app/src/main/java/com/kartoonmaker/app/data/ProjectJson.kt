package com.kartoonmaker.app.data

import com.kartoonmaker.app.model.AudioClip
import com.kartoonmaker.app.model.BackgroundKind
import com.kartoonmaker.app.model.BodyKind
import com.kartoonmaker.app.model.CameraKey
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.CharacterStyle
import com.kartoonmaker.app.model.Easing
import com.kartoonmaker.app.model.Eyes
import com.kartoonmaker.app.model.HairStyle
import com.kartoonmaker.app.model.Keyframe
import com.kartoonmaker.app.model.Mouth
import com.kartoonmaker.app.model.MouthKey
import com.kartoonmaker.app.model.ObjState
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.PropKind
import com.kartoonmaker.app.model.PropObj
import com.kartoonmaker.app.model.Rig
import com.kartoonmaker.app.model.SceneObject
import org.json.JSONArray
import org.json.JSONObject

object ProjectJson {

    private inline fun <reified T : Enum<T>> enumOr(name: String?, def: T): T =
        try { if (name == null) def else enumValueOf<T>(name) } catch (e: Exception) { def }

    // ---------- write ----------
    private fun stateToJson(s: ObjState) = JSONObject().apply {
        put("x", s.x.toDouble()); put("y", s.y.toDouble()); put("r", s.rot.toDouble())
        put("s", s.scale.toDouble()); put("f", s.flip)
        put("a", JSONArray().apply { s.angles.forEach { put(it.toDouble()) } })
        put("e", s.eyes.name); put("m", s.mouth.name)
    }

    private fun styleToJson(s: CharacterStyle) = JSONObject().apply {
        put("name", s.name); put("kind", s.kind.name); put("skin", s.skin); put("hair", s.hair)
        put("hairStyle", s.hairStyle.name); put("shirt", s.shirt); put("pants", s.pants); put("shoes", s.shoes)
        put("w", s.width.toDouble()); put("h", s.height.toDouble())
        put("glasses", s.glasses); put("beard", s.beard); put("lipstick", s.lipstick)
    }

    private fun objToJson(o: SceneObject) = JSONObject().apply {
        put("id", o.id)
        put("visible", o.visible)
        put("base", stateToJson(o.base))
        put("keys", JSONArray().apply {
            o.keys.forEach { k -> put(JSONObject().apply { put("fr", k.frame); put("ez", k.easing.name); put("st", stateToJson(k.state)) }) }
        })
        when (o) {
            is CharacterObj -> {
                put("type", "char")
                put("style", styleToJson(o.style))
                put("blink", o.autoBlink)
                put("lip", JSONArray().apply { o.lipSync.forEach { put(JSONArray().put(it.frame).put(it.mouth.name)) } })
            }
            is PropObj -> {
                put("type", "prop"); put("kind", o.kind.name); put("color", o.color); put("text", o.text)
            }
        }
    }

    fun toJson(p: Project): String = JSONObject().apply {
        put("version", 1)
        put("id", p.id); put("name", p.name); put("fps", p.fps); put("dur", p.durationFrames)
        put("bg", p.background.name); put("bgColor", p.bgColor); put("bgImage", p.bgImage ?: JSONObject.NULL)
        put("updated", p.updatedAt)
        put("objects", JSONArray().apply { p.objects.forEach { put(objToJson(it)) } })
        put("camera", JSONArray().apply {
            p.cameraKeys.forEach { k ->
                put(JSONObject().apply {
                    put("fr", k.frame); put("cx", k.cx.toDouble()); put("cy", k.cy.toDouble())
                    put("z", k.zoom.toDouble()); put("ez", k.easing.name)
                })
            }
        })
        put("audio", JSONArray().apply {
            p.audio.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id); put("name", a.name); put("pcm", a.pcmFile); put("start", a.startFrame)
                    put("len", a.lengthSamples); put("vol", a.volume.toDouble())
                })
            }
        })
    }.toString()

    // ---------- read ----------
    private fun stateFrom(j: JSONObject): ObjState {
        val arr = j.optJSONArray("a")
        val angles = Rig.restAngles()
        if (arr != null) for (i in 0 until minOf(arr.length(), angles.size)) angles[i] = arr.getDouble(i).toFloat()
        return ObjState(
            x = j.optDouble("x", 960.0).toFloat(), y = j.optDouble("y", 800.0).toFloat(),
            rot = j.optDouble("r", 0.0).toFloat(), scale = j.optDouble("s", 1.0).toFloat(),
            flip = j.optBoolean("f", false), angles = angles,
            eyes = enumOr(j.optString("e"), Eyes.OPEN), mouth = enumOr(j.optString("m"), Mouth.REST),
        )
    }

    private fun styleFrom(j: JSONObject) = CharacterStyle(
        name = j.optString("name", "Character"),
        kind = enumOr(j.optString("kind"), BodyKind.HUMAN),
        skin = j.optInt("skin"), hair = j.optInt("hair"),
        hairStyle = enumOr(j.optString("hairStyle"), HairStyle.SHORT),
        shirt = j.optInt("shirt"), pants = j.optInt("pants"), shoes = j.optInt("shoes"),
        width = j.optDouble("w", 1.0).toFloat(), height = j.optDouble("h", 1.0).toFloat(),
        glasses = j.optBoolean("glasses"), beard = j.optBoolean("beard"), lipstick = j.optBoolean("lipstick"),
    )

    private fun objFrom(j: JSONObject): SceneObject? {
        val id = j.getString("id")
        val o: SceneObject = when (j.optString("type")) {
            "char" -> CharacterObj(id, styleFrom(j.getJSONObject("style"))).apply {
                autoBlink = j.optBoolean("blink", true)
                val lip = j.optJSONArray("lip")
                if (lip != null) for (i in 0 until lip.length()) {
                    val e = lip.getJSONArray(i)
                    lipSync.add(MouthKey(e.getInt(0), enumOr(e.getString(1), Mouth.REST)))
                }
            }
            "prop" -> PropObj(id, enumOr(j.optString("kind"), PropKind.TREE), j.optInt("color"), j.optString("text", ""))
            else -> return null
        }
        o.visible = j.optBoolean("visible", true)
        j.optJSONObject("base")?.let { o.base = stateFrom(it) }
        val keys = j.optJSONArray("keys")
        if (keys != null) for (i in 0 until keys.length()) {
            val k = keys.getJSONObject(i)
            o.keys.add(Keyframe(k.getInt("fr"), stateFrom(k.getJSONObject("st")), enumOr(k.optString("ez"), Easing.EASE)))
        }
        o.keys.sortBy { it.frame }
        return o
    }

    fun fromJson(text: String): Project {
        val j = JSONObject(text)
        val p = Project(
            id = j.getString("id"), name = j.optString("name", "Untitled"),
            fps = j.optInt("fps", 24), durationFrames = j.optInt("dur", 240),
            background = enumOr(j.optString("bg"), BackgroundKind.PARK),
            bgColor = j.optInt("bgColor", 0xFF9AD0F5.toInt()),
            bgImage = if (j.isNull("bgImage")) null else j.optString("bgImage"),
            updatedAt = j.optLong("updated", System.currentTimeMillis()),
        )
        j.optJSONArray("objects")?.let { arr -> for (i in 0 until arr.length()) objFrom(arr.getJSONObject(i))?.let { p.objects.add(it) } }
        j.optJSONArray("camera")?.let { arr ->
            for (i in 0 until arr.length()) {
                val k = arr.getJSONObject(i)
                p.cameraKeys.add(CameraKey(k.getInt("fr"), k.getDouble("cx").toFloat(), k.getDouble("cy").toFloat(),
                    k.getDouble("z").toFloat(), enumOr(k.optString("ez"), Easing.EASE)))
            }
        }
        j.optJSONArray("audio")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                p.audio.add(AudioClip(a.getString("id"), a.optString("name", "Audio"), a.getString("pcm"),
                    a.optInt("start", 0), a.optInt("len", 0), a.optDouble("vol", 1.0).toFloat()))
            }
        }
        return p
    }
}
