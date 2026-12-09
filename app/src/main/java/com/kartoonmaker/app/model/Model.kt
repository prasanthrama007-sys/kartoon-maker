package com.kartoonmaker.app.model

import java.util.UUID

const val STAGE_W = 1920f
const val STAGE_H = 1080f

enum class Easing { LINEAR, EASE, STEP }

enum class Eyes { OPEN, BLINK, HAPPY, ANGRY, SAD, SURPRISED, LOOK_LEFT }

enum class Mouth { REST, SMILE, M, E, A, O, SAD, GRIN }

enum class HairStyle { SHORT, LONG, BUN, SPIKY, BALD, CAP }

enum class BodyKind { HUMAN, ROBOT }

enum class PropKind(val label: String) {
    TREE("Tree"), BUSH("Bush"), HOUSE("House"), CAR("Car"), TABLE("Table"), CHAIR("Chair"),
    BALL("Ball"), CLOUD("Cloud"), SUN("Sun"), LAMP("Street lamp"), BOOK("Book"), PHONE("Phone"),
    BUBBLE("Speech bubble"), SIGN("Sign board")
}

enum class BackgroundKind(val label: String) {
    PARK("Park"), CLASSROOM("Classroom"), CITY_NIGHT("City night"), BEDROOM("Bedroom"),
    ROAD("Village road"), BEACH("Beach"), PLAIN("Plain colour"), GREEN_SCREEN("Green screen"), IMAGE("My image")
}

/** Look of a rigged character. Colours are ARGB ints. */
data class CharacterStyle(
    var name: String,
    var kind: BodyKind = BodyKind.HUMAN,
    var skin: Int,
    var hair: Int,
    var hairStyle: HairStyle,
    var shirt: Int,
    var pants: Int,
    var shoes: Int,
    var width: Float = 1f,
    var height: Float = 1f,
    var glasses: Boolean = false,
    var beard: Boolean = false,
    var lipstick: Boolean = false,
)

/** Animatable state of an object at one moment. */
class ObjState(
    var x: Float = STAGE_W / 2,
    var y: Float = STAGE_H * 0.8f,
    var rot: Float = 0f,
    var scale: Float = 1f,
    var flip: Boolean = false,
    var angles: FloatArray = Rig.restAngles(),
    var eyes: Eyes = Eyes.OPEN,
    var mouth: Mouth = Mouth.REST,
) {
    fun copy(): ObjState = ObjState(x, y, rot, scale, flip, angles.copyOf(), eyes, mouth)
}

class Keyframe(var frame: Int, var state: ObjState, var easing: Easing = Easing.EASE)

class MouthKey(var frame: Int, var mouth: Mouth)

sealed class SceneObject(val id: String) {
    val keys: MutableList<Keyframe> = mutableListOf()
    var base: ObjState = ObjState()
    var visible: Boolean = true
    abstract val displayName: String
}

class CharacterObj(id: String = newId(), var style: CharacterStyle) : SceneObject(id) {
    /** Auto lip-sync track; overrides keyed mouth when present at a frame. */
    val lipSync: MutableList<MouthKey> = mutableListOf()
    var autoBlink: Boolean = true
    override val displayName: String get() = style.name
}

class PropObj(id: String = newId(), var kind: PropKind, var color: Int, var text: String = "") : SceneObject(id) {
    override val displayName: String get() = kind.label
}

class CameraKey(var frame: Int, var cx: Float, var cy: Float, var zoom: Float, var easing: Easing = Easing.EASE)

class AudioClip(
    val id: String = newId(),
    var name: String,
    /** File name of 16-bit mono PCM at [SAMPLE_RATE] inside the project folder. */
    var pcmFile: String,
    var startFrame: Int = 0,
    var lengthSamples: Int = 0,
    var volume: Float = 1f,
)

class Project(
    val id: String = newId(),
    var name: String,
    var fps: Int = 24,
    var durationFrames: Int = 240,
    var background: BackgroundKind = BackgroundKind.PARK,
    var bgColor: Int = 0xFF9AD0F5.toInt(),
    var bgImage: String? = null,
    var updatedAt: Long = System.currentTimeMillis(),
) {
    val objects: MutableList<SceneObject> = mutableListOf()
    val cameraKeys: MutableList<CameraKey> = mutableListOf()
    val audio: MutableList<AudioClip> = mutableListOf()
}

const val SAMPLE_RATE = 44100

fun newId(): String = UUID.randomUUID().toString().substring(0, 12)
