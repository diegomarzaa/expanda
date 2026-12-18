package dev.diego.expanda.testhost

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Separate target Activity to test cross-screen focus switching and buffer invalidation. */
class SecondaryHostActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val pad = (16 * dp).toInt()
        val edit = EditText(this).apply {
            id = R.id.secondary_input
            hint = "Secondary window editor"
            contentDescription = "secondary_input"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(TextView(this@SecondaryHostActivity).apply { text = "Secondary Host Screen" })
            addView(edit)
        }
        setContentView(layout)
    }
}
