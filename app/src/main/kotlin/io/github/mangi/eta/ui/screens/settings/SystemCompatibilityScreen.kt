package io.github.mangi.eta.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.core.CompatCapability
import io.github.mangi.eta.core.SdkCompat
import io.github.mangi.eta.ui.components.ScaffoldPage
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 统一兼容版本的系统能力面板。
 *
 * 单一 APK 覆盖 Android 10 ~ 16，所有受系统版本约束的能力在此按当前系统
 * 实时判定：不可用的能力灰色显示并写明最低系统版本，可用的能力显示开启状态。
 */
@Composable
internal fun SystemCompatibilityScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unavailable = SdkCompat.capabilities.filter { !it.supported }
    val available = SdkCompat.capabilities.filter { it.supported }
    ScaffoldPage(
        title = stringResource(R.string.compat_screen_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "compat_current_title") {
            SmallTitle(stringResource(R.string.compat_current_system))
        }
        item(key = "compat_current") {
            SettingsGroupCard {
                BasicComponent(
                    title = stringResource(R.string.compat_device_system),
                    summary = SdkCompat.currentSystemLabel,
                )
                BasicComponent(
                    title = stringResource(R.string.compat_summary_title),
                    summary = stringResource(
                        R.string.compat_summary_desc,
                        available.size,
                        unavailable.size,
                    ),
                )
            }
        }
        if (unavailable.isNotEmpty()) {
            item(key = "compat_unavailable_title") {
                SmallTitle(stringResource(R.string.compat_unavailable_title))
            }
            item(key = "compat_unavailable") {
                SettingsGroupCard {
                    unavailable.forEach { capability ->
                        CapabilityPref(capability)
                    }
                }
            }
        }
        if (available.isNotEmpty()) {
            item(key = "compat_available_title") {
                SmallTitle(stringResource(R.string.compat_available_title))
            }
            item(key = "compat_available") {
                SettingsGroupCard {
                    available.forEach { capability ->
                        CapabilityPref(capability)
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityPref(capability: CompatCapability) {
    val requiredLabel = SdkCompat.androidVersionLabel(capability.minSdk)
    SwitchPreference(
        title = stringResource(capability.titleRes),
        summary = buildString {
            append(stringResource(capability.descriptionRes))
            append('\n')
            append(
                if (capability.supported) {
                    stringResource(R.string.compat_available_requires, requiredLabel)
                } else {
                    stringResource(R.string.compat_requires_android, requiredLabel)
                },
            )
        },
        checked = capability.supported,
        onCheckedChange = {},
        enabled = false,
    )
}
