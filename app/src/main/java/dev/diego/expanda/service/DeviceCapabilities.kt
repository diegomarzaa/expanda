package dev.diego.expanda.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import dev.diego.expanda.BuildConfig
import java.util.Locale

data class DeviceCapabilitySnapshot(
    val apiLevel: Int,
    val distributionFlavor: String,
    val accessibilityEnabled: Boolean,
    val supportsAccessibilityIme: Boolean,
    val helperImeEnabled: Boolean,
    val helperImeSelected: Boolean,
    val canRequestBatteryExemption: Boolean,
    val manufacturer: String,
    val hasAggressiveBackgroundLimits: Boolean,
    val oemGuidanceSummary: String,
)

/**
 * Inspects Android runtime & vendor capabilities without broad package queries so users
 * can see at a glance what works automatically and why an app or OEM requires a fallback.
 */
object DeviceCapabilityInspector {
    private val RESTRICTIVE_OEMS = setOf(
        "xiaomi", "redmi", "poco", "samsung", "oppo", "realme", "oneplus", "vivo", "huawei", "honor",
    )

    fun inspect(context: Context): DeviceCapabilitySnapshot {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val normalized = manufacturer.lowercase(Locale.ROOT)
        val isRestrictiveOem = RESTRICTIVE_OEMS.any { it in normalized }
        val imeComponent = ComponentName(context, ExpandaHelperImeService::class.java).flattenToString()
        val enabledImes = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_INPUT_METHODS,
        ).orEmpty()
        val defaultIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
        ).orEmpty()

        val guidance = when {
            normalized.contains("xiaomi") || normalized.contains("redmi") || normalized.contains("poco") ->
                "MIUI / HyperOS: Enable Autostart and disable Battery Saver for Expanda to keep Accessibility active."
            normalized.contains("samsung") ->
                "One UI: Remove Expanda from Sleeping / Deep Sleeping apps under Device Care."
            normalized.contains("oppo") || normalized.contains("realme") || normalized.contains("oneplus") ->
                "ColorOS / OxygenOS: Allow Background activity and lock Expanda in Recents if the service stops."
            normalized.contains("vivo") || normalized.contains("huawei") || normalized.contains("honor") ->
                "Allow App Launch / Auto-launch manually in system battery settings."
            else ->
                "Standard Android lifecycle. Keep Battery Optimization unrestricted if the system pauses Accessibility."
        }

        return DeviceCapabilitySnapshot(
            apiLevel = Build.VERSION.SDK_INT,
            distributionFlavor = BuildConfig.DISTRIBUTION_FLAVOR,
            accessibilityEnabled = AccessibilityStatus.isEnabled(context),
            supportsAccessibilityIme = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            helperImeEnabled = enabledImes.split(':').any { it.equals(imeComponent, ignoreCase = true) },
            helperImeSelected = defaultIme.equals(imeComponent, ignoreCase = true),
            canRequestBatteryExemption = BuildConfig.ALLOW_DIRECT_BATTERY_EXEMPTION,
            manufacturer = manufacturer.ifBlank { "Android" },
            hasAggressiveBackgroundLimits = isRestrictiveOem,
            oemGuidanceSummary = guidance,
        )
    }
}
