package helium314.keyboard.latin.vibevoice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.KeyboardAccent
import helium314.keyboard.latin.settings.KeyboardPreset
import helium314.keyboard.latin.settings.KeyboardPresets
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SystemAccent
import helium314.keyboard.latin.utils.prefs
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The waves wear the accent the user picked, else the system's: not the theme's gesture trail, not the preset's palette.
 * Draws the real [VoiceWaveView] and samples its pixels; writes PNGs to $STRIP_SHOT_DIR when set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-night-600dpi")
class VoiceWaveColorTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private class FakeSession(override val currentLevel: Float) : VoiceSession {
        override val isLinkDegraded = false
        override fun startStreaming() {}
        override fun stopStreaming() {}
        override fun cancel() {}
    }

    /** Draws the running waves a few frames in, over [background] (transparent for sampling), at a speech level. */
    private fun draw(background: Int): Bitmap {
        val view = VoiceWaveView(context)
        view.start(FakeSession(0.8f))
        view.measure(View.MeasureSpec.makeMeasureSpec(1182, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1182, 420)
        val bmp = Bitmap.createBitmap(1182, 420, Bitmap.Config.ARGB_8888)
        repeat(12) { // the level eases in over a few frames
            bmp.eraseColor(background)
            view.draw(Canvas(bmp))
        }
        view.stop()
        return bmp
    }

    /** The colour of the most opaque wave pixel: the line's own colour, where the anti-aliasing does not blend it. */
    private fun waveColor(bmp: Bitmap): Pair<Int, Int> {
        var bestAlpha = 0
        var best = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            val c = bmp.getPixel(x, y)
            if (Color.alpha(c) > bestAlpha) { bestAlpha = Color.alpha(c); best = c }
        }
        return best and 0xFFFFFF to bestAlpha
    }

    private fun save(name: String, bmp: Bitmap) {
        System.getenv("STRIP_SHOT_DIR")?.let {
            File(it).mkdirs()
            File(it, "$name.png").outputStream().use { o -> bmp.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
    }

    @Test
    fun wavesWearThePickedAccentElseTheSystemColour() {
        val system = { SystemAccent.recordingColor(context, night = true) }
        for ((name, setup, want) in listOf<Triple<String, () -> Unit, () -> Int>>(
            Triple("own_unset", {}, system),
            Triple("own_auto", { KeyboardPresets.setAccent(context, KeyboardAccent.AUTO) }, system),
            Triple("samsung_orange", { KeyboardPresets.apply(context, KeyboardPreset.SAMSUNG); KeyboardPresets.setAccent(context, KeyboardAccent.ORANGE) },
                { KeyboardAccent.ORANGE.color }),
            Triple("gboard_custom_navy", { KeyboardPresets.apply(context, KeyboardPreset.GBOARD); KeyboardPresets.setCustomAccent(context, 0xFF1E3A8A.toInt()) },
                { 0xFF1E3A8A.toInt() }),
        )) {
            context.prefs().edit(commit = true) { clear() }
            setup()
            val (rgb, alpha) = waveColor(draw(Color.TRANSPARENT))
            val expected = want()
            assertTrue("$name: most opaque wave pixel only had alpha $alpha", alpha >= 150)
            assertTrue("$name: #%06X is not #%06X".format(rgb, expected and 0xFFFFFF),
                Math.abs(Color.red(rgb) - Color.red(expected)) <= 4 && Math.abs(Color.green(rgb) - Color.green(expected)) <= 4
                    && Math.abs(Color.blue(rgb) - Color.blue(expected)) <= 4)
            save("wave_${name}_dark", draw(0xFF16141A.toInt()))
            save("wave_${name}_light", draw(0xFFECE8F0.toInt()))
        }
    }

    @Test
    fun glowAndFloatingMarkShareTheWaveColour() {
        assertEquals(SystemAccent.recordingColor(context), VoiceOverlay(context).barColor)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w384dp-h832dp-night-600dpi")
    fun beforeAndroid12TheWavesFallBackToTheBlueTurquoise() {
        context.prefs().edit(commit = true) { clear() }
        val (rgb, _) = waveColor(draw(Color.TRANSPARENT))
        println("WAVECOLOR sdk30 rgb=#%06X".format(rgb))
        val want = VoiceGlow.RECORDING_COLOR
        assertTrue("#%06X".format(rgb), Math.abs(Color.red(rgb) - Color.red(want)) <= 4 && Math.abs(Color.green(rgb) - Color.green(want)) <= 4 && Math.abs(Color.blue(rgb) - Color.blue(want)) <= 4)
        assertEquals(VoiceGlow.RECORDING_COLOR, VoiceOverlay(context).barColor)
    }
}
