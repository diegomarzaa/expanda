package dev.diego.expanda.ui.tutorial

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.ExampleSnippets
import dev.diego.expanda.ui.onboarding.AccessibilityConsentText
import dev.diego.expanda.ui.onboarding.OnboardingDestination
import dev.diego.expanda.ui.onboarding.OnboardingPage
import dev.diego.expanda.ui.onboarding.canOpenAccessibilitySettings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private enum class StorageChoice { IN_EXPANDA, LOCAL_FOLDER }

/**
 * First-run walkthrough: consent, then Accessibility, a live trial, storage and a final
 * "what else can you do" page. [onFinish] receives a section to open, or null.
 */
@Composable
fun TutorialScreen(
    step: Int,
    onStepChange: (Int) -> Unit,
    consentAccepted: Boolean,
    onConsentAccepted: () -> Unit,
    serviceEnabled: Boolean,
    needsRestrictedSettings: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    folderLinked: Boolean,
    sourceFileCount: Int,
    matchCount: Int,
    onChooseFolder: () -> Unit,
    onFinish: (OnboardingDestination?) -> Unit,
) {
    val pagerState = rememberPagerState(
        initialPage = OnboardingPage.clamp(step),
        pageCount = { OnboardingPage.COUNT },
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.distinctUntilChanged().collect(onStepChange)
    }
    // Accessibility is never reached before the disclosure is accepted, even after a restart.
    LaunchedEffect(consentAccepted) {
        if (!canOpenAccessibilitySettings(consentAccepted) && pagerState.currentPage > OnboardingPage.CONSENT) {
            pagerState.scrollToPage(OnboardingPage.CONSENT)
        }
    }

    var trialText by remember { mutableStateOf(TextFieldValue()) }
    var firstExpansionCompleted by remember { mutableStateOf(false) }
    var storageChoice by rememberSaveable {
        mutableStateOf(if (folderLinked) StorageChoice.LOCAL_FOLDER else StorageChoice.IN_EXPANDA)
    }

    fun handleTrialInput(next: TextFieldValue) {
        val expanded = ExampleSnippets.expandTrial(next.text)
        trialText = if (expanded != next.text) {
            firstExpansionCompleted = true
            TextFieldValue(expanded, selection = TextRange(expanded.length))
        } else {
            next
        }
    }

    fun goToPage(page: Int) {
        scope.launch { pagerState.animateScrollToPage(page) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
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
                    stringResource(R.string.ui_step_counter, pagerState.currentPage + 1, OnboardingPage.COUNT),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = { onFinish(null) }) {
                    Text(stringResource(R.string.onboarding_skip))
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = consentAccepted || pagerState.currentPage > OnboardingPage.CONSENT,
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
                        OnboardingPage.CONSENT -> ConsentPage(
                            consentAccepted = consentAccepted,
                            needsRestrictedSettings = needsRestrictedSettings,
                            onAccept = {
                                onConsentAccepted()
                                goToPage(OnboardingPage.ENABLE_SERVICE)
                            },
                        )
                        OnboardingPage.ENABLE_SERVICE -> EnablePage(
                            serviceEnabled = serviceEnabled,
                            needsRestrictedSettings = needsRestrictedSettings,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        )
                        OnboardingPage.TRY_IT -> TryPage(
                            trialText = trialText,
                            onValueChange = ::handleTrialInput,
                            firstExpansionCompleted = firstExpansionCompleted,
                        )
                        OnboardingPage.STORAGE -> StoragePage(
                            choice = storageChoice,
                            onChoice = { storageChoice = it },
                            folderLinked = folderLinked,
                            sourceFileCount = sourceFileCount,
                            matchCount = matchCount,
                            onChooseFolder = onChooseFolder,
                        )
                        else -> FeaturesPage(onOpen = onFinish)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pagerState.currentPage > OnboardingPage.CONSENT) {
                    TextButton(onClick = { goToPage(pagerState.currentPage - 1) }) {
                        Text(stringResource(R.string.action_back))
                    }
                } else {
                    Spacer(Modifier.size(1.dp))
                }
                if (pagerState.currentPage > OnboardingPage.CONSENT) {
                    Button(onClick = {
                        if (OnboardingPage.isLast(pagerState.currentPage)) onFinish(null)
                        else goToPage(pagerState.currentPage + 1)
                    }) {
                        Text(
                            if (OnboardingPage.isLast(pagerState.currentPage)) stringResource(R.string.onboarding_get_started)
                            else stringResource(R.string.action_next),
                        )
                        Spacer(Modifier.size(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                    }
                }
            }
        }
    }
}

@Composable
private fun PageHeader(icon: ImageVector?, title: String, body: String? = null) {
    if (icon != null) {
        Icon(icon, null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    }
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    if (body != null) {
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConsentPage(
    consentAccepted: Boolean,
    needsRestrictedSettings: Boolean,
    onAccept: () -> Unit,
) {
    Surface(
        modifier = Modifier.size(72.dp),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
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
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.ui_consent_heading), fontWeight = FontWeight.SemiBold)
            }
            AccessibilityConsentText(needsRestrictedSettings)
            Text(
                stringResource(R.string.onboarding_step1_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (consentAccepted) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.ui_consent_recorded), fontWeight = FontWeight.SemiBold)
        }
    }
    Button(onClick = onAccept, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.ui_consent_accept_continue))
    }
}

@Composable
private fun EnablePage(
    serviceEnabled: Boolean,
    needsRestrictedSettings: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
) {
    PageHeader(
        icon = Icons.Default.Accessibility,
        title = stringResource(R.string.onboarding_step2_title),
        body = stringResource(R.string.onboarding_step2_body),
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

@Composable
private fun TryPage(
    trialText: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    firstExpansionCompleted: Boolean,
) {
    PageHeader(icon = Icons.Default.AutoAwesome, title = stringResource(R.string.onboarding_try_title))
    OutlinedTextField(
        value = trialText,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(ExampleSnippets.TRIAL_TRIGGER) },
        trailingIcon = {
            IconButton(onClick = { onValueChange(TextFieldValue(ExampleSnippets.TRIAL_TRIGGER)) }) {
                Icon(Icons.Default.TextFields, contentDescription = stringResource(R.string.onboarding_try_fill_cd))
            }
        },
    )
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

@Composable
private fun StoragePage(
    choice: StorageChoice,
    onChoice: (StorageChoice) -> Unit,
    folderLinked: Boolean,
    sourceFileCount: Int,
    matchCount: Int,
    onChooseFolder: () -> Unit,
) {
    PageHeader(
        icon = Icons.Default.Folder,
        title = stringResource(R.string.ui_storage_title),
        body = stringResource(R.string.ui_storage_subtitle),
    )
    if (folderLinked) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.ui_storage_linked_title), fontWeight = FontWeight.SemiBold)
                }
                Text(
                    stringResource(R.string.ui_storage_linked_body, sourceFileCount, matchCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OutlinedButton(onClick = onChooseFolder, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_storage_change_folder))
        }
    } else {
        StorageOption(
            selected = choice == StorageChoice.IN_EXPANDA,
            icon = Icons.Default.PhoneAndroid,
            title = stringResource(R.string.ui_storage_app_title),
            detail = stringResource(R.string.ui_storage_app_body),
            onSelect = { onChoice(StorageChoice.IN_EXPANDA) },
        )
        StorageOption(
            selected = choice == StorageChoice.LOCAL_FOLDER,
            icon = Icons.Default.Folder,
            title = stringResource(R.string.ui_storage_folder_title),
            detail = stringResource(R.string.ui_storage_folder_body),
            onSelect = { onChoice(StorageChoice.LOCAL_FOLDER) },
        )
        if (choice == StorageChoice.LOCAL_FOLDER) {
            OutlinedButton(onClick = onChooseFolder, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_storage_choose_folder))
            }
        }
    }
}

@Composable
private fun StorageOption(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    detail: String,
    onSelect: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onSelect),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FeaturesPage(onOpen: (OnboardingDestination?) -> Unit) {
    PageHeader(
        icon = null,
        title = stringResource(R.string.onboarding_step4_title),
        body = stringResource(R.string.onboarding_step4_body),
    )
    FeatureCard(Icons.Default.TextFields, R.string.ui_feature_variables_title, R.string.ui_feature_variables_body) {
        onOpen(OnboardingDestination.SNIPPETS)
    }
    FeatureCard(Icons.Default.Bolt, R.string.ui_feature_actions_title, R.string.ui_feature_actions_body) {
        onOpen(OnboardingDestination.TEXT_ACTIONS)
    }
    FeatureCard(Icons.Default.ContentPaste, R.string.ui_feature_clipboard_title, R.string.ui_feature_clipboard_body) {
        onOpen(OnboardingDestination.CLIPBOARD)
    }
    FeatureCard(Icons.Default.Keyboard, R.string.ui_feature_palette_title, R.string.ui_feature_palette_body) {
        onOpen(OnboardingDestination.COMMAND_PALETTE)
    }
    FeatureCard(Icons.Default.Extension, R.string.ui_feature_plugins_title, R.string.ui_feature_plugins_body) {
        onOpen(OnboardingDestination.PLUGINS)
    }
}

@Composable
private fun FeatureCard(icon: ImageVector, titleRes: Int, bodyRes: Int, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(titleRes), fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(bodyRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
