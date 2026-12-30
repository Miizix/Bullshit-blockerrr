package com.miizix.bullshitblocker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Platform

data class MainUiState(
    val isServiceRunning: Boolean,
    val blocked: Set<Platform>,
    val blocksToday: Int,
    val blocksTotal: Int,
)

@Composable
fun MainScreen(
    state: MainUiState,
    showRestrictedSettingsHelp: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onSetBlocked: (Platform, Boolean) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
    ) {
        StatusBanner(state)
        if (!state.isServiceRunning) {
            Setup(showRestrictedSettingsHelp, onOpenAccessibilitySettings, onOpenAppInfo)
            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
        }
        SectionTitle(
            stringResource(R.string.platforms_title),
            Modifier.padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        Platform.entries.forEach { platform ->
            PlatformRow(
                platform = platform,
                isBlocked = platform in state.blocked,
                onSetBlocked = { onSetBlocked(platform, it) },
            )
        }
        Spacer(Modifier.height(24.dp))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun StatusBanner(state: MainUiState) {
    val (status, color) = when {
        !state.isServiceRunning -> R.string.status_off to StatusColors.Unprotected
        state.blocked.isEmpty() -> R.string.status_nothing_blocked to StatusColors.NothingBlocked
        else -> R.string.status_on to StatusColors.Protected
    }
    val background by animateColorAsState(color, label = "status")

    Column(
        Modifier
            .fillMaxWidth()
            .background(background)
            .statusBarsPadding()
            .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 28.dp),
    ) {
        Text(
            stringResource(status),
            Modifier.semantics { heading() },
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Black,
        )
        if (state.isServiceRunning) {
            Text(
                state.blocksToday.toString(),
                Modifier.padding(top = 20.dp),
                color = Color.White,
                fontSize = 96.sp,
                lineHeight = 96.sp,
                fontWeight = FontWeight.Black,
            )
            Text(
                pluralStringResource(R.plurals.blocked_today, state.blocksToday),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.blocked_total, state.blocksTotal),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Setup(
    showRestrictedSettingsHelp: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    Column(Modifier.padding(24.dp)) {
        Text(
            stringResource(R.string.setup_explanation),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(
            onOpenAccessibilitySettings,
            Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            Text(stringResource(R.string.setup_enable), style = MaterialTheme.typography.titleMedium)
        }
        SecondaryText(stringResource(R.string.setup_enable_hint), Modifier.padding(top = 8.dp))

        if (showRestrictedSettingsHelp) {
            SectionTitle(
                stringResource(R.string.setup_restricted_title),
                Modifier.padding(top = 24.dp, bottom = 4.dp),
            )
            SecondaryText(stringResource(R.string.setup_restricted_explanation))
            TextButton(onOpenAppInfo, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text(stringResource(R.string.setup_restricted_action))
            }
        }
    }
}

@Composable
private fun PlatformRow(platform: Platform, isBlocked: Boolean, onSetBlocked: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(isBlocked, role = Role.Switch, onValueChange = onSetBlocked)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(platform.nameRes),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
            )
            SecondaryText(stringResource(platform.scopeRes))
        }
        // The whole row is the control.
        Switch(checked = isBlocked, onCheckedChange = null)
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.onBackground,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}
