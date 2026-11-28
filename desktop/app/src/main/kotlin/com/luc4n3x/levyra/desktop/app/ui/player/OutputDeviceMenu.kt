package com.luc4n3x.levyra.desktop.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.luc4n3x.levyra.desktop.app.DesktopPlatform
import com.luc4n3x.levyra.desktop.app.ui.components.LevyraChip
import com.luc4n3x.levyra.desktop.app.ui.i18n.DesktopExtraStrings
import com.luc4n3x.levyra.desktop.app.ui.i18n.DesktopExtras
import com.luc4n3x.levyra.desktop.app.ui.i18n.LevyraStrings
import com.luc4n3x.levyra.desktop.app.ui.i18n.LocalStrings
import com.luc4n3x.levyra.desktop.app.ui.icons.LevyraIcons
import com.luc4n3x.levyra.desktop.app.ui.theme.LocalAccentColor
import com.luc4n3x.levyra.desktop.core.model.DesktopSettings
import com.luc4n3x.levyra.desktop.player.AudioOutputDevice
import com.luc4n3x.levyra.desktop.player.AudioOutputFallback
import com.luc4n3x.levyra.desktop.player.AudioOutputStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OutputDeviceMenu(
    settings: DesktopSettings,
    devices: List<AudioOutputDevice>,
    status: AudioOutputStatus,
    deviceMissing: Boolean,
    onUpdateSettings: ((DesktopSettings) -> DesktopSettings) -> Unit,
    onRefresh: () -> Unit
) {
    val strings = LocalStrings.current
    val extras = DesktopExtras.forTag(strings.languageCode)
    val accent = LocalAccentColor.current
    var expanded by remember { mutableStateOf(false) }
    val nativeDevices = if (DesktopPlatform.isMac) AudioOutputDevice.nativeOnly(devices) else devices
    val selectedDevice = nativeDevices.firstOrNull { it.id == settings.audioOutputDeviceId }
    val selectedLabel = selectedDevice?.label ?: strings.audioOutputSystemDefault
    val highlighted = expanded || settings.audioOutputDeviceId.isNotEmpty() || status.exclusiveActive

    Box {
        PlayerIconButton(
            icon = LevyraIcons.AudioOutput,
            description = "${strings.settingsAudioOutput}: $selectedLabel",
            active = highlighted,
            onClick = {
                expanded = true
                onRefresh()
            }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(360.dp)
        ) {
            Text(
                text = strings.settingsAudioOutput,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
            OutputDeviceItem(
                label = strings.audioOutputSystemDefault,
                selected = settings.audioOutputDeviceId.isEmpty(),
                onClick = {
                    onUpdateSettings {
                        it.copy(
                            audioOutputDeviceId = AudioOutputDevice.SYSTEM_DEFAULT_ID,
                            exclusiveAudioOutput = false,
                            audioOutputSampleRateHz = 0
                        )
                    }
                    expanded = false
                }
            )
            nativeDevices.forEach { device ->
                OutputDeviceItem(
                    label = device.label,
                    supporting = audioDeviceDetails(device, extras.audioOutputAirPlay),
                    selected = device.id == settings.audioOutputDeviceId,
                    onClick = {
                        onUpdateSettings {
                            val keepExclusive = it.exclusiveAudioOutput && device.exclusiveSupported
                            it.copy(
                                audioOutputDeviceId = device.id,
                                exclusiveAudioOutput = keepExclusive,
                                audioOutputSampleRateHz = if (keepExclusive) it.audioOutputSampleRateHz else 0
                            )
                        }
                        expanded = false
                    }
                )
            }
            if (nativeDevices.isEmpty()) {
                Text(
                    text = strings.audioOutputEmpty,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            DropdownMenuItem(
                text = { Text(strings.audioOutputRefresh) },
                onClick = {
                    onRefresh()
                    expanded = false
                }
            )
            if (DesktopPlatform.isMac && selectedDevice?.exclusiveSupported == true && !deviceMissing) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                DropdownMenuItem(
                    text = { Text(extras.audioOutputExclusive) },
                    trailingIcon = {
                        Switch(
                            checked = settings.exclusiveAudioOutput,
                            onCheckedChange = null
                        )
                    },
                    onClick = {
                        onUpdateSettings {
                            val enabled = !it.exclusiveAudioOutput
                            it.copy(
                                exclusiveAudioOutput = enabled,
                                audioOutputSampleRateHz = if (enabled) it.audioOutputSampleRateHz else 0
                            )
                        }
                    }
                )
                if (settings.exclusiveAudioOutput) {
                    Text(
                        text = extras.audioOutputSampleRate,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        LevyraChip(
                            label = extras.audioOutputSampleRateAuto,
                            selected = settings.audioOutputSampleRateHz == 0,
                            onClick = { onUpdateSettings { it.copy(audioOutputSampleRateHz = 0) } }
                        )
                        selectedDevice.sampleRatesHz.forEach { rate ->
                            LevyraChip(
                                label = formatAudioSampleRate(rate),
                                selected = settings.audioOutputSampleRateHz == rate,
                                onClick = { onUpdateSettings { it.copy(audioOutputSampleRateHz = rate) } }
                            )
                        }
                    }
                }
            }
            val statusText = outputMenuStatus(
                strings = strings,
                extras = extras,
                status = status,
                deviceMissing = deviceMissing
            )
            if (statusText.isNotBlank()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (deviceMissing || status.fallback != AudioOutputFallback.NONE) {
                        MaterialTheme.colorScheme.error
                    } else {
                        accent
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun OutputDeviceItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    supporting: String = ""
) {
    val accent = LocalAccentColor.current
    DropdownMenuItem(
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                if (supporting.isNotBlank()) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        },
        leadingIcon = if (selected) {
            {
                Box(
                    modifier = Modifier.width(8.dp).height(8.dp)
                        .background(accent, shape = androidx.compose.foundation.shape.CircleShape)
                )
            }
        } else {
            null
        },
        onClick = onClick
    )
}

private fun outputMenuStatus(
    strings: LevyraStrings,
    extras: DesktopExtraStrings,
    status: AudioOutputStatus,
    deviceMissing: Boolean
): String = when {
    deviceMissing -> strings.audioOutputUnavailable
    status.fallback == AudioOutputFallback.DEVICE_NOT_FOUND -> extras.audioOutputExclusiveFallback
    status.fallback == AudioOutputFallback.NATIVE_UNAVAILABLE -> extras.audioOutputExclusiveFallback
    status.fallback == AudioOutputFallback.EXCLUSIVE_UNSUPPORTED -> extras.audioOutputExclusiveFallback
    status.fallback == AudioOutputFallback.SAMPLE_RATE_UNSUPPORTED -> extras.audioOutputSampleRateUnsupported
    status.exclusiveActive -> buildString {
        append(extras.audioOutputExclusiveActive)
        status.deviceSampleRateHz.takeIf { it > 0 }?.let {
            append(" · ")
            append(formatAudioSampleRate(it))
        }
    }
    else -> ""
}
