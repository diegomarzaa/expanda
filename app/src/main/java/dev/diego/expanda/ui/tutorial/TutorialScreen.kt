package dev.diego.expanda.ui.tutorial

import dev.diego.expanda.data.ExampleSnippets
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.AppSettings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val STEP_COUNT = 4

@Composable
fun TutorialScreen(
    step: Int,
    settings: AppSettings,
    onStepChange: (Int) -> Unit,
    onSuggestionEnabledChanged: (Boolean) -> Unit,
    onSuggestionCompactChanged: (Boolean) -> Unit,
    onSuggestionMinCharsChanged: (Int) -> Unit,
    onSuggestionMaxHeightChanged: (Int) -> Unit,
    onSuggestionWidthChanged: (Float) -> Unit,
    onSuggestionResizeHandleChanged: (Boolean) -> Unit,
    onDone: () -> Unit,
    serviceEnabled: Boolean = false,
    needsRestrictedSettings: Boolean = false,
    onOpenAccessibilitySettings: () -> Unit = {},
) {
    val pagerState = rememberPagerState(
        initialPage = step.coerceIn(0, STEP_COUNT - 1),
        pageCount = { STEP_COUNT },
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.distinctUntilChanged().collect(onStepChange)
    }

    var trialText by remember { mutableStateOf("") }
    var firstExpansionCompleted by remember { mutableStateOf(false) }

    fun handleTrialInput(next: String) {
        val expanded = ExampleSnippets.expandTrial(next)
        if (expanded != next) {
            firstExpansionCompleted = true
        }
        trialText = expanded
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${pagerState.currentPage + 1} / $STEP_COUNT",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onDone) {
                    Text(stringResource(R.string.onboarding_skip))
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (page) {
                        0 -> {
                            Surface(
                                modifier = Modifier.size(72.dp),
                                shape = RoundedCornerShape(20.dp),
                                tonalElevation = 3.dp,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_app_panda),
                                    contentDescription = null,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Text(
                                stringResource(R.string.onboarding_step1_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.onboarding_step1_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Card(Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        stringResource(R.string.onboarding_step1_privacy_note),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }

                        1 -> {
                            Icon(
                                Icons.Default.Accessibility,
                                null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(R.string.onboarding_step2_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.onboarding_step2_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (needsRestrictedSettings) {
                                Card(Modifier.fillMaxWidth()) {
                                    Text(
                                        stringResource(R.string.onboarding_restricted_hint),
                                        modifier = Modifier.padding(14.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            if (serviceEnabled) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(stringResource(R.string.onboarding_service_active), fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Button(onClick = onOpenAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.onboarding_open_accessibility))
                                }
                            }
                        }

                        2 -> {
                            Icon(
                                Icons.Default.AutoAwesome,
                                null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(R.string.onboarding_step3_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.onboarding_step3_body, ExampleSnippets.TRIAL_TRIGGER),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = trialText,
                                onValueChange = ::handleTrialInput,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(R.string.onboarding_try_hint, ExampleSnippets.TRIAL_TRIGGER)) },
                                placeholder = { Text(ExampleSnippets.TRIAL_TRIGGER) },
                            )
                            OutlinedButton(onClick = { handleTrialInput(ExampleSnippets.TRIAL_TRIGGER) }) {
                                Text(stringResource(R.string.onboarding_fill_trigger_btn, ExampleSnippets.TRIAL_TRIGGER))
                            }
                            if (firstExpansionCompleted) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        stringResource(R.string.onboarding_first_expansion_done),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        3 -> {
                            Icon(
                                Icons.Default.Extension,
                                null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(R.string.onboarding_step4_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.onboarding_step4_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pagerState.currentPage > 0) {
                    TextButton(onClick = {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    }) { Text(stringResource(R.string.action_back)) }
                } else {
                    Spacer(Modifier.size(1.dp))
                }

                Button(onClick = {
                    if (pagerState.currentPage < STEP_COUNT - 1) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onDone()
                    }
                }) {
                    Text(
                        if (pagerState.currentPage < STEP_COUNT - 1) stringResource(R.string.action_next)
                        else stringResource(R.string.onboarding_get_started),
                    )
                    Spacer(Modifier.size(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                }
            }
        }
    }
}
