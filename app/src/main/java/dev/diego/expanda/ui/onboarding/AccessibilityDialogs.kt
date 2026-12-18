package dev.diego.expanda.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.BuildConfig
import dev.diego.expanda.R

/** Prominent disclosure text shared by the walkthrough and the legacy dialog. */
@Composable
fun AccessibilityConsentText(needsRestrictedSettings: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ui_consent_body))
        if (needsRestrictedSettings && BuildConfig.SHOW_SIDELOAD_GUIDANCE) {
            Text(
                stringResource(R.string.ui_consent_sideload_note),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Shown in the app only when consent was never recorded (for example after an upgrade). */
@Composable
fun AccessibilityDisclosure(
    needsRestrictedSettings: Boolean,
    onDismiss: () -> Unit,
    onAccept: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_consent_title)) },
        text = { AccessibilityConsentText(needsRestrictedSettings) },
        confirmButton = { Button(onClick = onAccept) { Text(stringResource(R.string.ui_consent_accept)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_not_now)) } },
    )
}

/**
 * Battery prompt. It is dismissible and only leaves the "acknowledged" state through
 * [batteryPromptState], which requires a real optimization exemption.
 */
@Composable
fun BatteryDialog(
    exempt: Boolean,
    onOpenSettings: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.ui_battery_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ui_battery_body))
                Text(
                    stringResource(
                        if (BuildConfig.ALLOW_DIRECT_BATTERY_EXEMPTION) R.string.ui_battery_steps_direct
                        else R.string.ui_battery_steps_manual,
                    ),
                )
                Text(
                    stringResource(
                        if (exempt) R.string.ui_battery_status_ok else R.string.ui_battery_status_pending,
                    ),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings) { Text(stringResource(R.string.ui_battery_open)) }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text(stringResource(R.string.ui_not_now)) }
        },
    )
}

/** Recovery help when the Accessibility toggle stays greyed out on sideloaded or restricted phones. */
@Composable
fun AccessibilitySetupHelpDialog(
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onCantEnable: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_restricted_help_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_restricted_help_body))
                    Text(
                        stringResource(R.string.ui_restricted_help_note),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = onOpenAppInfo, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.ui_open_app_info))
                    }
                    TextButton(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.ui_open_accessibility_again))
                    }
                    TextButton(onClick = onCantEnable, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.ui_no_restricted_option))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_not_now)) } },
    )
}
