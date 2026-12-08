package com.psx.screener.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.psx.screener.data.network.RetrofitClient
import com.psx.screener.ui.theme.BearishCrimson
import com.psx.screener.ui.theme.BullishEmerald
import com.psx.screener.ui.theme.BullishEmeraldContainer
import com.psx.screener.ui.theme.ObsidianBackground
import com.psx.screener.ui.theme.SignalCyan
import com.psx.screener.ui.theme.TerminalBorder
import com.psx.screener.ui.theme.TerminalSurface
import com.psx.screener.ui.theme.TerminalSurfaceElevated
import com.psx.screener.ui.theme.TextPrimary
import com.psx.screener.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draftUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val presets = listOf(
        "Emulator" to "http://10.0.2.2:8000/",
        "Localhost" to "http://127.0.0.1:8000/",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TerminalSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        shape = RoundedCornerShape(20.dp),
        icon = {
            Icon(
                imageVector = Icons.Outlined.Dns,
                contentDescription = stringResource(R.string.settings_title),
                tint = SignalCyan,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )

                OutlinedTextField(
                    value = draftUrl,
                    onValueChange = {
                        draftUrl = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.settings_url_label)) },
                    placeholder = { Text(stringResource(R.string.settings_url_hint)) },
                    singleLine = true,
                    isError = validationError != null,
                    supportingText = validationError?.let { msg ->
                        { Text(text = msg, color = BearishCrimson) }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SignalCyan,
                        unfocusedBorderColor = TerminalBorder,
                        focusedLabelColor = SignalCyan,
                        unfocusedLabelColor = TextSecondary,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = BullishEmerald,
                        focusedContainerColor = TerminalSurfaceElevated,
                        unfocusedContainerColor = TerminalSurfaceElevated,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backend_url_input"),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { (label, url) ->
                        val selected = draftUrl.trim().equals(url, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draftUrl = url
                                validationError = null
                            },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = TerminalSurfaceElevated,
                                labelColor = TextSecondary,
                                selectedContainerColor = BullishEmeraldContainer,
                                selectedLabelColor = BullishEmerald,
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (selected) BullishEmerald else TerminalBorder,
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        draftUrl = RetrofitClient.DEFAULT_BASE_URL
                        validationError = null
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_reset_button"),
                ) {
                    Text(
                        text = stringResource(R.string.settings_reset),
                        color = SignalCyan,
                    )
                }
                Button(
                    onClick = {
                        val trimmed = draftUrl.trim()
                        if (trimmed.isEmpty()) {
                            validationError = "Please enter a valid backend URL"
                        } else {
                            onSave(trimmed)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BullishEmerald,
                        contentColor = ObsidianBackground,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_save_button"),
                ) {
                    Text(stringResource(R.string.settings_save))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("settings_cancel_button"),
            ) {
                Text(
                    text = stringResource(R.string.settings_cancel),
                    color = TextSecondary,
                )
            }
        },
    )
}
