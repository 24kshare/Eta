package io.github.mangi.eta.core

import android.os.Build
import io.github.mangi.eta.R

/**
 * 统一兼容版本的能力判定（minSdk 29，覆盖 Android 10 ~ 16）。
 *
 * 上游 Eta 以 Android 14（API 34）为最低版本，代码默认系统具备
 * VirtualDisplayConfig、受信任虚拟屏标志、逐窗口截图与后台启动 Activity
 * 显式授权等能力。本版本用同一份 APK 覆盖 Android 10 及以上系统：
 * 所有"高版本才有"的能力集中在这里按 [Build.VERSION.SDK_INT] 运行时判定，
 * 低版本一律强制关闭或降级，禁止在业务代码里直接裸调高版本 API；
 * 不可用能力在设置页置灰并显示所需最低系统版本，见 [CompatCapability]。
 */
internal object SdkCompat {
    val atLeast30: Boolean = Build.VERSION.SDK_INT >= 30 // Android 11
    val atLeast31: Boolean = Build.VERSION.SDK_INT >= 31 // Android 12
    val atLeast33: Boolean = Build.VERSION.SDK_INT >= 33 // Android 13
    val atLeast34: Boolean = Build.VERSION.SDK_INT >= 34 // Android 14
    val atLeast35: Boolean = Build.VERSION.SDK_INT >= 35 // Android 15
    val atLeast36: Boolean = Build.VERSION.SDK_INT >= 36 // Android 16

    /** RenderEffect 模糊（API 31+）；更低版本 Compose 的 Modifier.blur 是空操作。 */
    val supportsBlur: Boolean get() = atLeast31

    /** AccessibilityService.takeScreenshot / ScreenshotResult（API 30+）；Android 10 不可用。 */
    val supportsScreenshot: Boolean get() = atLeast30

    /** AlarmManager.canScheduleExactAlarms / Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM（API 31+）。 */
    val supportsExactAlarmApi: Boolean get() = atLeast31

    /** LocaleManager + LocaleConfig 应用级语言（API 33+）。 */
    val supportsAppLocale: Boolean get() = atLeast33

    /** PackageInfoFlags / ResolveInfoFlags（API 33+）。 */
    val supportsPackageFlags: Boolean get() = atLeast33

    /** ActivityOptions 后台启动 Activity 显式授权模式（API 34+）。 */
    val supportsBackgroundActivityStartMode: Boolean get() = atLeast34

    /** AccessibilityService.takeScreenshotOfWindow（API 34+）。 */
    val supportsWindowScreenshot: Boolean get() = atLeast34

    /** VirtualDisplayConfig + FLAG_TRUSTED/OWN_FOCUS/IME 隔离（API 34+）。 */
    val supportsTrustedVirtualDisplay: Boolean get() = atLeast34

    /** Live Updates / 流体云（API 36+）。 */
    val supportsLiveUpdate: Boolean get() = atLeast36

    /** 设置页「系统兼容性」展示的所有受系统版本门槛约束的能力。 */
    val capabilities: List<CompatCapability> get() = CompatCapability.entries

    /** 当前系统版本的可读名称，例如 "Android 13 (API 33)"。 */
    val currentSystemLabel: String get() = androidVersionLabel(Build.VERSION.SDK_INT)

    fun androidVersionLabel(api: Int): String {
        val release = when (api) {
            29 -> "10"
            30 -> "11"
            31 -> "12"
            32 -> "12L"
            33 -> "13"
            34 -> "14"
            35 -> "15"
            36 -> "16"
            else -> api.toString()
        }
        return "Android $release (API $api)"
    }
}

/** 单一 APK 中由系统版本决定开启/关闭的能力，供设置页灰显与提示使用。 */
internal enum class CompatCapability(
    val minSdk: Int,
    val titleRes: Int,
    val descriptionRes: Int,
    private val check: () -> Boolean,
) {
    SCREENSHOT(
        minSdk = 30,
        titleRes = R.string.compat_cap_screenshot_title,
        descriptionRes = R.string.compat_cap_screenshot_desc,
        check = { SdkCompat.supportsScreenshot },
    ),
    EXACT_ALARM(
        minSdk = 31,
        titleRes = R.string.compat_cap_exact_alarm_title,
        descriptionRes = R.string.compat_cap_exact_alarm_desc,
        check = { SdkCompat.supportsExactAlarmApi },
    ),
    BLUR_EFFECT(
        minSdk = 31,
        titleRes = R.string.compat_cap_blur_title,
        descriptionRes = R.string.compat_cap_blur_desc,
        check = { SdkCompat.supportsBlur },
    ),
    APP_LOCALE(
        minSdk = 33,
        titleRes = R.string.compat_cap_app_locale_title,
        descriptionRes = R.string.compat_cap_app_locale_desc,
        check = { SdkCompat.supportsAppLocale },
    ),
    PACKAGE_FLAGS(
        minSdk = 33,
        titleRes = R.string.compat_cap_package_flags_title,
        descriptionRes = R.string.compat_cap_package_flags_desc,
        check = { SdkCompat.supportsPackageFlags },
    ),
    TRUSTED_VIRTUAL_DISPLAY(
        minSdk = 34,
        titleRes = R.string.compat_cap_trusted_display_title,
        descriptionRes = R.string.compat_cap_trusted_display_desc,
        check = { SdkCompat.supportsTrustedVirtualDisplay },
    ),
    WINDOW_SCREENSHOT(
        minSdk = 34,
        titleRes = R.string.compat_cap_window_screenshot_title,
        descriptionRes = R.string.compat_cap_window_screenshot_desc,
        check = { SdkCompat.supportsWindowScreenshot },
    ),
    BACKGROUND_ACTIVITY_START(
        minSdk = 34,
        titleRes = R.string.compat_cap_background_activity_title,
        descriptionRes = R.string.compat_cap_background_activity_desc,
        check = { SdkCompat.supportsBackgroundActivityStartMode },
    ),
    LIVE_UPDATE(
        minSdk = 36,
        titleRes = R.string.compat_cap_live_update_title,
        descriptionRes = R.string.compat_cap_live_update_desc,
        check = { SdkCompat.supportsLiveUpdate },
    ),
    ;

    val supported: Boolean get() = check()
}
