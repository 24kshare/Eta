package io.github.mangi.eta.agent.overlay

import android.os.Build
import io.github.mangi.eta.core.compatVibrator
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Agent 前台操作的触感语义。
 *
 * 优先让系统根据线性马达能力渲染预定义 primitive；设备不支持时退回系统 effect，
 * 避免固定时长、默认振幅带来的持续嗡鸣感。
 */
internal object AgentHapticFeedback {
    enum class Type(
        val primitiveId: Int,
        val primitiveScale: Float,
        val fallbackEffectId: Int,
    ) {
        TAP(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_CLICK,
            primitiveScale = 0.45f,
            fallbackEffectId = VibrationEffect.EFFECT_TICK,
        ),
        LONG_PRESS(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
            primitiveScale = 0.7f,
            fallbackEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
        ),
        SWIPE(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_TICK,
            primitiveScale = 0.32f,
            fallbackEffectId = VibrationEffect.EFFECT_TICK,
        ),
        RUN_STARTED(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_CLICK,
            primitiveScale = 0.62f,
            fallbackEffectId = VibrationEffect.EFFECT_CLICK,
        ),
    }

    fun perform(context: Context, type: Type) {
        if (!isSystemHapticEnabled(context)) return
        // VibratorManager 是 Android 12（API 31）才有；旧系统回退 Vibrator。
        val vibrator = context.compatVibrator() ?: return
        if (!vibrator.hasVibrator()) return

        runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                // 振动原语组合（arePrimitivesSupported / startComposition）是 Android 11（API 30）新增。
                val supportsPrimitive = vibrator
                    .arePrimitivesSupported(type.primitiveId)
                    .firstOrNull() == true
                val effect = if (supportsPrimitive) {
                    VibrationEffect.startComposition()
                        .addPrimitive(type.primitiveId, type.primitiveScale)
                        .compose()
                } else {
                    VibrationEffect.createPredefined(type.fallbackEffectId)
                }
                vibrator.vibrate(effect)
            } else {
                // Android 10 回退到预定义效果。
                vibrator.vibrate(VibrationEffect.createPredefined(type.fallbackEffectId))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isSystemHapticEnabled(context: Context): Boolean =
        runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
}
