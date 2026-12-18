package dev.diego.expanda.ui.onboarding

/**
 * Pages of the first-run walkthrough, in the order the user sees them.
 * Consent comes first: Accessibility settings may only be opened after it is recorded.
 */
object OnboardingPage {
    const val CONSENT = 0
    const val ENABLE_SERVICE = 1
    const val TRY_IT = 2
    const val STORAGE = 3
    const val FEATURES = 4
    const val COUNT = 5

    /** Stored steps come from older builds with a different layout; keep them inside the pager. */
    fun clamp(step: Int): Int = step.coerceIn(0, COUNT - 1)

    fun isLast(page: Int): Boolean = page >= COUNT - 1
}

/** Accessibility settings are opened only after the disclosure has been accepted. */
fun canOpenAccessibilitySettings(consentAccepted: Boolean): Boolean = consentAccepted

enum class BatteryPrompt { HIDDEN, SHOW }

/**
 * The battery prompt is shown until the app is really exempt. "Later" hides it only for the
 * current session, so the prompt never records a configuration the system does not have.
 */
fun batteryPrompt(exempt: Boolean, acknowledged: Boolean, dismissedThisSession: Boolean): BatteryPrompt =
    if (exempt || acknowledged || dismissedThisSession) BatteryPrompt.HIDDEN else BatteryPrompt.SHOW

/** Persist "configured" only when the system confirms the exemption. */
fun shouldRecordBatteryAcknowledgement(exempt: Boolean, acknowledged: Boolean): Boolean =
    exempt && !acknowledged

/** Sections the last walkthrough page links to, so the user can explore them right away. */
enum class OnboardingDestination { SNIPPETS, TEXT_ACTIONS, CLIPBOARD, COMMAND_PALETTE, PLUGINS }
