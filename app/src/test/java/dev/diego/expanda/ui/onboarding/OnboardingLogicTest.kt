package dev.diego.expanda.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingLogicTest {
    @Test
    fun consentIsTheFirstPageAndAccessibilityComesAfterIt() {
        assertTrue(OnboardingPage.CONSENT < OnboardingPage.ENABLE_SERVICE)
        assertEquals(0, OnboardingPage.CONSENT)
    }

    @Test
    fun accessibilitySettingsStayClosedUntilConsentIsRecorded() {
        assertFalse(canOpenAccessibilitySettings(consentAccepted = false))
        assertTrue(canOpenAccessibilitySettings(consentAccepted = true))
    }

    @Test
    fun storedStepsAreClampedInsideThePager() {
        assertEquals(0, OnboardingPage.clamp(-3))
        assertEquals(OnboardingPage.COUNT - 1, OnboardingPage.clamp(42))
        assertEquals(OnboardingPage.TRY_IT, OnboardingPage.clamp(OnboardingPage.TRY_IT))
    }

    @Test
    fun onlyTheFinalPageIsLast() {
        assertTrue(OnboardingPage.isLast(OnboardingPage.FEATURES))
        assertFalse(OnboardingPage.isLast(OnboardingPage.STORAGE))
    }

    @Test
    fun batteryPromptShowsOnlyWhileNotExemptAndNotDismissed() {
        assertEquals(BatteryPrompt.SHOW, batteryPrompt(exempt = false, acknowledged = false, dismissedThisSession = false))
        assertEquals(BatteryPrompt.HIDDEN, batteryPrompt(exempt = true, acknowledged = false, dismissedThisSession = false))
        assertEquals(BatteryPrompt.HIDDEN, batteryPrompt(exempt = false, acknowledged = true, dismissedThisSession = false))
        assertEquals(BatteryPrompt.HIDDEN, batteryPrompt(exempt = false, acknowledged = false, dismissedThisSession = true))
    }

    @Test
    fun acknowledgementIsRecordedOnlyWhenTheExemptionReallyExists() {
        assertFalse(shouldRecordBatteryAcknowledgement(exempt = false, acknowledged = false))
        assertTrue(shouldRecordBatteryAcknowledgement(exempt = true, acknowledged = false))
        assertFalse(shouldRecordBatteryAcknowledgement(exempt = true, acknowledged = true))
    }
}
