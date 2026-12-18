package dev.diego.expanda.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R

/**
 * Top bar shared by the main tabs: brand and section name, plus an always-visible help button.
 * [onTest] adds the snippet test area button; it is only passed on the Snippets tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandaTopBar(section: String, onHelp: () -> Unit, onTest: (() -> Unit)? = null) {
    TopAppBar(
        title = { ExpandaAppTitle(section) },
        actions = {
            if (onTest != null) {
                IconButton(onClick = onTest) {
                    Icon(Icons.Outlined.Science, stringResource(R.string.ui_test_snippets))
                }
            }
            IconButton(onClick = onHelp) {
                Icon(Icons.Default.Info, stringResource(R.string.ui_help_action))
            }
        },
    )
}

@Composable
private fun ExpandaAppTitle(section: String) {
    Row(
        modifier = Modifier.padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.width(34.dp).height(34.dp),
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            shadowElevation = 2.dp,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_app_panda),
                contentDescription = null,
                modifier = Modifier.padding(4.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.ui_title_with_section, section),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
    }
}
