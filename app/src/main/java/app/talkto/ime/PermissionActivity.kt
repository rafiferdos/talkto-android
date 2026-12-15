package app.talkto.ime

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** An input method cannot show a permission dialog, so the keyboard opens this invisible screen, which asks and closes. */
class PermissionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }.launch(Manifest.permission.RECORD_AUDIO)
    }
}
