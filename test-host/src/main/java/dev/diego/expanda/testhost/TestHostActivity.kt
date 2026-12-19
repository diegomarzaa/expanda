package dev.diego.expanda.testhost

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Independent host application exposing real Android Views, Compose BasicTextField,
 * and Chromium WebView contenteditable/form inputs for end-to-end UI Automator tests.
 */
class TestHostActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        val pad = (12 * dp).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val plainEdit = EditText(this).apply {
            id = R.id.input_plain
            hint = "Plain EditText"
            contentDescription = "input_plain"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val multilineEdit = EditText(this).apply {
            id = R.id.input_multiline
            hint = "Multiline EditText"
            contentDescription = "input_multiline"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
        }
        val passwordEdit = EditText(this).apply {
            id = R.id.input_password
            hint = "Password EditText"
            contentDescription = "input_password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val urlEdit = EditText(this).apply {
            id = R.id.input_url
            hint = "URL EditText"
            contentDescription = "input_url"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val unicodeEdit = EditText(this).apply {
            id = R.id.input_unicode
            hint = "Unicode & Emoji EditText"
            contentDescription = "input_unicode"
            inputType = InputType.TYPE_CLASS_TEXT
            setText("Hola 😊 ")
        }
        val composeEditor = ComposeView(this).apply {
            contentDescription = "compose_host_wrapper"
            setContent {
                MaterialTheme {
                    var value by remember { mutableStateOf("") }
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        textStyle = TextStyle(fontSize = 16.sp, color = Color.Black),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.Gray)
                            .padding(10.dp)
                            .semantics { contentDescription = "compose_editor" },
                    )
                }
            }
        }
        val webView = WebView(this).apply {
            id = R.id.input_webview
            contentDescription = "input_webview"
            // Only this inline page is loaded. Tests read the editor value through evaluateJavascript.
            settings.javaScriptEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (160 * dp).toInt(),
            )
            val html = """
                <!DOCTYPE html>
                <html>
                  <body style="font-family:sans-serif;padding:8px;">
                    <div id="ce" contenteditable="true" aria-label="webview_contenteditable"
                         style="min-height:48px;border:1px solid #666;padding:8px;margin-bottom:8px;"></div>
                    <form>
                      <input id="web_form" type="text" aria-label="webview_form_input" placeholder="WebView form input"
                             style="width:100%;padding:6px;margin-bottom:6px;" />
                      <input id="web_pwd" type="password" aria-label="webview_password" placeholder="WebView password"
                             style="width:100%;padding:6px;" />
                    </form>
                  </body>
                </html>
            """.trimIndent()
            loadDataWithBaseURL("https://localhost/", html, "text/html", "UTF-8", null)
        }

        val btnPreselect = Button(this).apply {
            id = R.id.btn_preselect_unicode
            text = "Preselect range"
            setOnClickListener {
                unicodeEdit.setText("Prefix TOKEN 🎉")
                unicodeEdit.requestFocus()
                unicodeEdit.setSelection(7, 12)
            }
        }
        val btnCopy = Button(this).apply {
            id = R.id.btn_copy_clipboard
            text = "Copy clipboard fixture"
            setOnClickListener {
                val cm = getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("host", "CLIPBOARD_TOKEN_42"))
            }
        }
        val btnSecondary = Button(this).apply {
            id = R.id.btn_open_secondary
            text = "Open Secondary Activity"
            setOnClickListener {
                startActivity(Intent(this@TestHostActivity, SecondaryHostActivity::class.java))
            }
        }
        val btnClear = Button(this).apply {
            id = R.id.btn_clear_all
            text = "Clear all"
            setOnClickListener {
                plainEdit.setText("")
                multilineEdit.setText("")
                passwordEdit.setText("")
                urlEdit.setText("")
                unicodeEdit.setText("")
            }
        }

        fun addLabeled(label: String, view: android.view.View) {
            container.addView(TextView(this).apply { text = label })
            container.addView(view)
        }

        addLabeled("Plain EditText", plainEdit)
        addLabeled("Multiline EditText", multilineEdit)
        addLabeled("Password EditText", passwordEdit)
        addLabeled("URL EditText", urlEdit)
        addLabeled("Unicode & Emoji EditText", unicodeEdit)
        addLabeled("Compose BasicTextField", composeEditor)
        addLabeled("WebView contenteditable & form", webView)
        container.addView(btnPreselect)
        container.addView(btnCopy)
        container.addView(btnSecondary)
        container.addView(btnClear)

        setContentView(ScrollView(this).apply { addView(container) })
    }
}
