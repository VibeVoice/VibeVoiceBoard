// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

/**
 * When the setup wizard is shown, and where it starts.
 *
 * Being enabled and selected is not the same as being set up: the microphone, the way to dictate and
 * the rest come after that. A wizard that was opened and not finished therefore comes back. Somebody
 * who set the keyboard up before these flags existed has neither of them, and is left alone.
 */
object SetupState {
    fun shouldShowWizard(
        imeEnabled: Boolean,
        imeCurrent: Boolean,
        started: Boolean,
        finished: Boolean,
        deepLink: Boolean
    ): Boolean {
        if (!imeEnabled || !imeCurrent) return true
        // Somebody sent to a particular settings page (the keyboard does that) wants that page.
        return started && !finished && !deepLink
    }

    /**
     * Whether opening the wizard should persist started/step state so an unfinished wizard resumes.
     *
     * A pre-flag user who already enabled the keyboard and only opened Settings while another
     * keyboard was selected must not be marked mid-setup, or switching back traps them in the wizard.
     */
    fun shouldMarkStarted(
        imeEnabled: Boolean,
        started: Boolean,
        finished: Boolean,
        pastEnableStep: Boolean
    ): Boolean {
        if (finished) return false
        return started || !imeEnabled || pastEnableStep
    }

    /** The stored step, but never past the first one while the keyboard is not in use. */
    fun resumeStep(stored: Int, imeEnabled: Boolean, imeCurrent: Boolean): Int =
        if (imeEnabled && imeCurrent) stored else minOf(stored, 1)
}
