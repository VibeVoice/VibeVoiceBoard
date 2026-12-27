// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SetupStateTest {
    private fun show(enabled: Boolean, current: Boolean, started: Boolean, finished: Boolean, deepLink: Boolean = false) =
        SetupState.shouldShowWizard(enabled, current, started, finished, deepLink)

    @Test fun setUpBeforeTheFlagsExistedIsLeftAlone() {
        assertFalse(show(enabled = true, current = true, started = false, finished = false))
    }

    @Test fun freshInstallSeesTheWizard() {
        assertTrue(show(enabled = false, current = false, started = false, finished = false))
        assertTrue(show(enabled = true, current = false, started = false, finished = false))
    }

    @Test fun unfinishedSetupResumes() {
        assertTrue(show(enabled = true, current = true, started = true, finished = false))
    }

    @Test fun finishedSetupStaysAway() {
        assertFalse(show(enabled = true, current = true, started = true, finished = true))
    }

    @Test fun aSettingsPageAskedForIsNotCovered() {
        assertFalse(show(enabled = true, current = true, started = true, finished = false, deepLink = true))
    }

    @Test fun resumesAtTheStoredStepOnlyWhileTheKeyboardIsInUse() {
        assertEquals(3, SetupState.resumeStep(3, imeEnabled = true, imeCurrent = true))
        assertEquals(1, SetupState.resumeStep(3, imeEnabled = true, imeCurrent = false))
        assertEquals(0, SetupState.resumeStep(0, imeEnabled = false, imeCurrent = false))
    }

    @Test fun preFlagUserSwitchedToAnotherKeyboardIsNotMarkedStarted() {
        assertFalse(SetupState.shouldMarkStarted(imeEnabled = true, started = false, finished = false, pastEnableStep = false))
        assertFalse(show(enabled = true, current = true, started = false, finished = false))
    }

    @Test fun finishedUserIsNeverMarkedStartedAgain() {
        assertFalse(SetupState.shouldMarkStarted(imeEnabled = true, started = false, finished = true, pastEnableStep = false))
        assertFalse(SetupState.shouldMarkStarted(imeEnabled = false, started = true, finished = true, pastEnableStep = true))
    }

    @Test fun freshInstallIsMarkedStartedAndResumes() {
        assertTrue(SetupState.shouldMarkStarted(imeEnabled = false, started = false, finished = false, pastEnableStep = false))
        assertTrue(SetupState.shouldMarkStarted(imeEnabled = true, started = false, finished = false, pastEnableStep = true))
        assertTrue(SetupState.shouldMarkStarted(imeEnabled = true, started = true, finished = false, pastEnableStep = false))
    }
}
