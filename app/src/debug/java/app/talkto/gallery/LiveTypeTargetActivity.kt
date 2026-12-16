package app.talkto.gallery

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.ComponentActivity

/** Debug only: two text fields and a password field, the target of the Live type tests (`LiveTypeTest`). */
class LiveTypeTargetActivity : ComponentActivity() {
    lateinit var first: EditText; lateinit var second: EditText; lateinit var secret: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        first = EditText(this).apply { contentDescription = "first"; id = 1001 }
        second = EditText(this).apply { contentDescription = "second"; id = 1002 }
        secret = EditText(this).apply { contentDescription = "secret"; id = 1003; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        setContentView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(first); addView(second); addView(secret) })
    }
}
