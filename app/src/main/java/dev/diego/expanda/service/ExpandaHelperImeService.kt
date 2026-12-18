package dev.diego.expanda.service

import android.inputmethodservice.InputMethodService
import android.view.View
import android.widget.LinearLayout

/**
 * Optional experimental Helper IME enabled only when the user turns on the
 * `experimental.helper_ime` plugin. Implemented in full in Step 5.
 */
class ExpandaHelperImeService : InputMethodService() {
    override fun onCreateInputView(): View = LinearLayout(this)
}
