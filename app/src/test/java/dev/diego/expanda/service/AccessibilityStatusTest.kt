package dev.diego.expanda.service

import android.content.ComponentName
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccessibilityStatusTest {
    private val serviceClass = "dev.diego.expanda.service.ExpansionAccessibilityService"
    private val release = ComponentName("dev.diego.expanda", serviceClass)
    private val debug = ComponentName("dev.diego.expanda.dev", serviceClass)

    @Test
    fun `service is enabled whether Android stores its full or short name`() {
        // Both lists come from the same Android 14 phone, before and after leaving Settings.
        assertTrue(
            AccessibilityStatus.isListed(
                "dev.diego.expanda/dev.diego.expanda.service.ExpansionAccessibilityService:" +
                    "com.x8bit.bitwarden/com.x8bit.bitwarden.Accessibility.AccessibilityService",
                release,
            ),
        )
        assertTrue(
            AccessibilityStatus.isListed(
                "com.x8bit.bitwarden/.Accessibility.AccessibilityService:" +
                    "dev.diego.expanda/.service.ExpansionAccessibilityService",
                release,
            ),
        )
    }

    @Test
    fun `missing, malformed and other services do not count as enabled`() {
        listOf(
            null,
            "",
            ":",
            "dev.diego.expanda",
            "dev.diego.expanda/",
            "com.x8bit.bitwarden/.Accessibility.AccessibilityService",
            "dev.diego.expanda/.service.OtherService",
        ).forEach { assertFalse("$it", AccessibilityStatus.isListed(it, release)) }
    }

    @Test
    fun `release and debug installs are told apart`() {
        val debugEntry = "dev.diego.expanda.dev/$serviceClass"
        assertTrue(AccessibilityStatus.isListed(debugEntry, debug))
        assertFalse(AccessibilityStatus.isListed(debugEntry, release))
    }
}
