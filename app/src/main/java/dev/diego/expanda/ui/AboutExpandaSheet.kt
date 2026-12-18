package dev.diego.expanda.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.BuildConfig
import dev.diego.expanda.R

internal object ProjectLinks {
    const val REPOSITORY = "https://github.com/diegomarzaa/expanda"
    const val ISSUES = "$REPOSITORY/issues"
    const val AUTHOR_GITHUB = "https://github.com/diegomarzaa"
    const val SUPPORT = "https://ko-fi.com/diegomarza"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutExpandaSheet(onDismiss: () -> Unit, onReplayIntro: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                modifier = Modifier.size(96.dp),
                shape = RoundedCornerShape(26.dp),
                color = Color.White,
                shadowElevation = 5.dp,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_app_panda),
                    contentDescription = stringResource(R.string.ui_logo_desc),
                    modifier = Modifier.padding(11.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.ui_about_tagline),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.ui_about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.ui_about_local_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.ui_about_local_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.ui_about_author_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = onReplayIntro,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.ui_replay_intro)) }
            AboutLink(
                icon = Icons.Default.Code,
                title = stringResource(R.string.ui_about_source_title),
                subtitle = "github.com/diegomarzaa/expanda",
                onClick = { uriHandler.openUri(ProjectLinks.REPOSITORY) },
            )
            AboutLink(
                icon = Icons.Default.BugReport,
                title = stringResource(R.string.ui_about_issues_title),
                subtitle = stringResource(R.string.ui_about_issues_subtitle),
                onClick = { uriHandler.openUri(ProjectLinks.ISSUES) },
            )
            AboutLink(
                icon = Icons.Default.Person,
                title = stringResource(R.string.ui_about_author_title),
                subtitle = "@diegomarzaa",
                onClick = { uriHandler.openUri(ProjectLinks.AUTHOR_GITHUB) },
            )
            AboutLink(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.ui_about_support_title),
                subtitle = stringResource(R.string.ui_about_support_subtitle),
                onClick = { uriHandler.openUri(ProjectLinks.SUPPORT) },
            )
            Text(
                stringResource(R.string.ui_about_inspired),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 14.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun AboutLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    )
}
