// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.saveable.rememberSaveable
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import kotlin.test.Test
import kotlin.test.assertEquals

/** Turning the phone recreates the activity and may switch the wizard to its two-column layout. */
@RunWith(RobolectricTestRunner::class)
class WizardLayoutTest {
    private var made = 0

    private fun valueAfterRecreation(splitBefore: Boolean, splitAfter: Boolean): Int {
        var seen = 0
        fun ComponentActivity.show(split: Boolean) {
            setContent {
                WizardLayout(split = split, pinned = false, title = {}) {
                    seen = rememberSaveable { ++made }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
        }

        val first = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        first.get().show(splitBefore)
        val state = Bundle()
        first.saveInstanceState(state).pause().stop().destroy()

        val second = Robolectric.buildActivity(ComponentActivity::class.java)
            .create(state).start().restoreInstanceState(state).resume().visible()
        second.get().show(splitAfter)
        return seen
    }

    @Test
    fun stepStateSurvivesRecreationInTheSameLayout() = assertEquals(1, valueAfterRecreation(false, false))

    @Test
    fun stepStateSurvivesTurningIntoTheWideLayout() = assertEquals(1, valueAfterRecreation(false, true))

    @Test
    fun stepStateSurvivesTurningBack() = assertEquals(1, valueAfterRecreation(true, false))
}
