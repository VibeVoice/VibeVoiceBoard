package helium314.keyboard.latin.vibevoice

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.DialogProperties
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme

/**
 * Asks for RECORD_AUDIO on behalf of the keyboard, which cannot ask for itself.
 *
 * WHY THERE IS A DIALOG NOW
 *
 * The setup wizard states what leaves the device before it asks for the microphone, and for a while
 * that was treated as the disclosure. It is not, because the wizard is not the only road here: the
 * voice key can be tapped by somebody who skipped that step or never saw the wizard, and their first
 * microphone prompt was this activity's bare system dialog, with nothing anywhere saying that audio
 * is sent off the device.
 *
 * Play requires the disclosure in the foreground, before the request, on every path that reaches it.
 * So it lives here as well -- and here it is the more important of the two, because this is the path
 * a user takes without having read anything.
 */
// lint sees an old androidx.fragment among the dependencies; this is a ComponentActivity, which does not use it
@SuppressLint("InvalidFragmentVersionForActivityResult")
class PermissionActivity : ComponentActivity() {
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            // The keyboard says so when it is back; see LatinIME.
            if (intent.getBooleanExtra(EXTRA_FROM_KEYBOARD, false)) micGrantedAt = SystemClock.elapsedRealtime()
        } else if (!ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.RECORD_AUDIO)) {
            // Denied without the system dialog having a say any more ("don't ask again", or a second
            // denial): requesting again answers instantly, so every tap on the mic key came straight
            // back here with nothing shown. App info is the only place left where it can be turned on.
            Toast.makeText(this, R.string.vibevoice_mic_blocked, Toast.LENGTH_LONG).show()
            try {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish()
            return
        }
        setContent {
            Theme {
                // Dismissing is a decision, not an accident: closing without granting must not leave
                // an invisible activity behind waiting for a result that will never come.
                AlertDialog(
                    onDismissRequest = { finish() },
                    // the translucent activity gives the dialog no margin of its own; the platform width is narrow
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                    modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 480.dp),
                    title = { Text(stringResource(R.string.vibevoice_mic_disclosure_title)) },
                    // scrolls, so that large text in landscape cannot cut the disclosure off
                    text = { Text(stringResource(R.string.setup_mic_disclosure), Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = {
                        TextButton(onClick = { request.launch(Manifest.permission.RECORD_AUDIO) }) {
                            Text(stringResource(R.string.vibevoice_mic_continue))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { finish() }) { Text(stringResource(android.R.string.cancel)) }
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_FROM_KEYBOARD = "from_keyboard"

        /** When the microphone was granted on the way from the voice key and not yet confirmed, else 0. */
        @JvmStatic
        var micGrantedAt = 0L
    }
}
