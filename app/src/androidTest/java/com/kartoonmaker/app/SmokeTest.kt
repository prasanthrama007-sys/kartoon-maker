package com.kartoonmaker.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kartoonmaker.app.audio.LipSync
import com.kartoonmaker.app.model.Cast
import com.kartoonmaker.app.model.CharacterObj
import com.kartoonmaker.app.model.Project
import com.kartoonmaker.app.model.PropKind
import com.kartoonmaker.app.model.PropObj
import com.kartoonmaker.app.model.BackgroundKind
import com.kartoonmaker.app.render.PropArt
import com.kartoonmaker.app.render.Renderer
import com.kartoonmaker.app.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class RenderTest {
    @Test
    fun everyCharacterPropAndBackgroundRenders() {
        val p = Project(name = "render")
        Cast.presets.forEachIndexed { i, s -> p.objects.add(CharacterObj(style = s).apply { base.x = 200f + i * 250f; base.scale = 2f }) }
        PropKind.entries.forEach { k -> p.objects.add(PropObj(kind = k, color = PropArt.defaultColor(k))) }
        val r = Renderer { null }
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        for (bg in BackgroundKind.entries) {
            p.background = bg
            r.render(Canvas(bmp), 640f, 360f, p, 0f)
        }
        // centre pixel must not be empty
        assertTrue(bmp.getPixel(320, 180) != 0)
    }

    @Test
    fun lipSyncFindsSpeech() {
        val pcm = ShortArray(44100) { i -> if (i in 10000..30000) (sin(i * 0.05) * 12000).toInt().toShort() else 0 }
        val keys = LipSync.generate(pcm, 24, 0)
        assertTrue(keys.size > 2)
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EditorSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun click(text: String) {
        try {
            rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            throw AssertionError("Could not find \"$text\". Screen now shows:\n" + rule.onRoot().printToString(maxDepth = 30), e)
        }
        rule.onAllNodesWithText(text).onFirst().performClick()
        rule.waitForIdle()
    }

    @Test
    fun makeACartoonAndExportIt() {
        click("New cartoon")
        click("OK")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Pose").fetchSemanticsNodes().isNotEmpty() }

        // Select the first character through Layers, then pose: drag its front hand (IK) and body.
        click("Layers"); click("Arjun")
        click("◆")
        rule.onNodeWithTag("stage").performTouchInput {
            val base = minOf(width / 1920f, height / 1080f)
            val left = (width - 1920f * base) / 2f
            val top = (height - 1080f * base) / 2f
            fun at(wx: Float, wy: Float) = Offset(left + wx * base, top + wy * base)
            // hip of Arjun is at world (672, ~808); chest ~130 units above
            swipe(at(672f, 700f), at(760f, 640f), 400)
        }
        click("▶|"); click("▶|"); click("▶|")
        click("◆")
        click("Wave")
        click("▶|"); click("▶|")
        click("Walk A")
        click("+▯"); click("−▯"); click("⧉"); click("📋"); click("〰")
        click("|◀")

        // Add a character and a prop, change scene.
        click("Cast"); click("Zoya")
        click("Props"); click("Speech bubble")
        click("Scene"); click("Beach"); click("Close")
        click("Camera")
        rule.onNodeWithTag("stage").performTouchInput { swipe(Offset(width * 0.5f, height * 0.5f), Offset(width * 0.4f, height * 0.5f), 300) }
        click("Pose")

        // Play briefly.
        click("▶")
        Thread.sleep(1500)
        rule.waitForIdle()
        if (rule.onAllNodesWithText("❚❚").fetchSemanticsNodes().isNotEmpty()) click("❚❚")

        // Look editor and layers.
        click("Layers"); click("Close")

        // Shorten to 2 seconds and export.
        repeat(8) { click("−s") }
        click("Export")
        click("HD 720p")
        rule.waitUntil(240_000) {
            rule.onAllNodesWithText("Saved to Movies/KartoonMaker ✅").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodes(hasText("Export failed", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Saved to Movies/KartoonMaker ✅").assertExists()
        click("Close")
        click("Home")
        click("Updates & what's new")
        Thread.sleep(3000)
        rule.waitForIdle()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(ctx.packageName.isNotEmpty())
    }
}
