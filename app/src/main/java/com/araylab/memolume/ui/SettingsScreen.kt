package com.araylab.memolume.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.araylab.memolume.BuildConfig
import com.araylab.memolume.R

@Composable
internal fun SettingsScreen(state: MemolumeState, actions: MemolumeActions, onBack: () -> Unit) {
    val server = state.server ?: return
    val palette = LocalMemolumePalette.current
    val context = LocalContext.current
    val savingConnection = state.operation == Operation.Connect
    var editing by rememberSaveable { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    var browserUnavailable by rememberSaveable(server) { mutableStateOf(false) }
    val goBack = {
        if (editing) {
            if (!savingConnection) editing = false
        } else {
            onBack()
        }
    }
    BackHandler(onBack = goBack)

    LaunchedEffect(submitted, state.operation, state.failedOperation) {
        if (submitted && state.operation == null) {
            submitted = false
            if (state.failedOperation != Operation.Connect) editing = false
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = goBack, enabled = !savingConnection) {
                    Icon(
                        MemolumeIcons.Back,
                        contentDescription = stringResource(R.string.go_back),
                        tint = palette.ink,
                    )
                }
                Text(
                    stringResource(if (editing) R.string.edit_connection else R.string.settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.ink,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (editing) {
                    Surface(shape = RoundedCornerShape(20.dp), color = palette.card) {
                        Box(Modifier.padding(16.dp)) {
                            ConnectionForm(state, initialServer = server, editing = true) { address, token ->
                                submitted = true
                                actions.onConnect(address, token)
                            }
                        }
                    }
                } else {
                    SettingsSection(stringResource(R.string.memos_connection)) {
                        state.account?.let {
                            Text(it, style = MaterialTheme.typography.titleMedium, color = palette.ink)
                        }
                        Text(server, style = MaterialTheme.typography.bodyMedium, color = palette.inkSecondary)
                        TextButton(onClick = {
                            browserUnavailable = false
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, server.toUri()))
                            } catch (_: ActivityNotFoundException) {
                                browserUnavailable = true
                            }
                        }) {
                            Icon(MemolumeIcons.Globe, contentDescription = null)
                            Text(stringResource(R.string.open_memos_web), Modifier.padding(start = 8.dp))
                        }
                        if (browserUnavailable) {
                            Text(
                                stringResource(R.string.memos_browser_unavailable),
                                color = palette.danger,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        TextButton(onClick = { editing = true }, enabled = state.operation == null) {
                            Text(stringResource(R.string.edit_connection))
                        }
                        TextButton(onClick = { confirmDisconnect = true }, enabled = state.operation == null) {
                            Text(stringResource(R.string.disconnect), color = palette.danger)
                        }
                        if (state.failedOperation == Operation.Disconnect) state.failure?.let { ErrorText(it) }
                    }

                    SettingsSection(stringResource(R.string.client_settings)) {
                        Text(
                            stringResource(R.string.theme),
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink,
                        )
                        Column(Modifier.selectableGroup()) {
                            for (preference in ThemePreference.entries) {
                                val selected = state.themePreference == preference
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .selectable(selected, role = Role.RadioButton) {
                                            actions.onSetTheme(preference)
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    RadioButton(
                                        selected,
                                        onClick = null,
                                        colors = RadioButtonDefaults.colors(selectedColor = palette.accent),
                                    )
                                    Text(
                                        stringResource(
                                            when (preference) {
                                                ThemePreference.SYSTEM -> R.string.theme_system
                                                ThemePreference.LIGHT -> R.string.theme_light
                                                ThemePreference.DARK -> R.string.theme_dark
                                            },
                                        ),
                                        color = palette.ink,
                                    )
                                }
                            }
                        }
                    }

                    SettingsSection(stringResource(R.string.about)) {
                        Text(
                            stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.ink,
                        )
                    }
                }
            }
        }
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            containerColor = palette.card,
            title = { Text(stringResource(R.string.disconnect_title), color = palette.ink) },
            text = { Text(stringResource(R.string.disconnect_message), color = palette.inkSecondary) },
            confirmButton = {
                TextButton(
                    enabled = state.operation == null,
                    onClick = {
                        confirmDisconnect = false
                        actions.onDisconnect()
                    },
                ) {
                    Text(stringResource(R.string.disconnect), color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    val palette = LocalMemolumePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            modifier = Modifier.padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = palette.inkSecondary,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = palette.card,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                content()
            }
        }
    }
}
