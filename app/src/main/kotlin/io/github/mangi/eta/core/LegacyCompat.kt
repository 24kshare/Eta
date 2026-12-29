package io.github.mangi.eta.core

import android.content.ComponentName
import android.graphics.Point
import android.graphics.Rect
import android.os.Environment
import android.view.WindowManager
import androidx.core.view.WindowInsetsCompat
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.ServiceInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Android 11/12 兼容工具：上游按 minSdk 34 编写，这里集中替换所有在低版本
 * 上会抛 NoSuchMethodError / NoClassDefFoundError 的调用。
 */

/** Bundle.getParcelable(key, Class) 是 API 33 重载，旧系统走废弃但通用的无类型重载。 */
@Suppress("DEPRECATION", "UNCHECKED_CAST")
internal fun <T : Parcelable> Bundle.getParcelableCompat(key: String, clazz: Class<T>): T? {
    // 必须显式标注为 Parcelable?：否则 Kotlin 会把泛型 T 推断成 Nothing，
    // 字节码生成 cast to java.lang.Void，运行时对任何 Parcelable 都抛 ClassCastException。
    val raw: Parcelable? = getParcelable(key)
    return if (raw != null && clazz.isInstance(raw)) clazz.cast(raw) else null
}

/** Bundle.getParcelableArrayList(key, Class) 是 API 33 重载。 */
@Suppress("DEPRECATION", "UNCHECKED_CAST")
internal fun <T : Parcelable> Bundle.getParcelableArrayListCompat(
    key: String,
    clazz: Class<T>,
): List<T> {
    val raw = getParcelableArrayList<Parcelable>(key) ?: return emptyList()
    return raw.filter { clazz.isInstance(it) }.map { clazz.cast(it) }
}

/** AccessibilityNodeInfo.getUniqueId 是 API 33 引入。 */
internal fun AccessibilityNodeInfo.safeUniqueId(): String =
    if (Build.VERSION.SDK_INT >= 33) uniqueId.orEmpty() else ""

/** InputStream.readNBytes 是 API 33 引入。 */
internal fun InputStream.readNBytesCompat(len: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(minOf(len.coerceAtLeast(1), 8192))
    var remaining = len
    while (remaining > 0) {
        val read = read(buffer, 0, minOf(remaining, buffer.size))
        if (read <= 0) break
        out.write(buffer, 0, read)
        remaining -= read
    }
    return out.toByteArray()
}

/** VibratorManager 是 API 31 引入，旧系统回退 Vibrator。 */
@Suppress("DEPRECATION")
internal fun Context.compatVibrator(): Vibrator? =
    if (Build.VERSION.SDK_INT >= 31) {
        getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        getSystemService(Vibrator::class.java)
    }

/** PackageManager.ApplicationInfoFlags 是 API 33 引入。 */
@Suppress("DEPRECATION")
internal fun PackageManager.getApplicationInfoCompat(
    packageName: String,
    flags: Int,
): ApplicationInfo =
    if (Build.VERSION.SDK_INT >= 33) {
        getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(flags.toLong()))
    } else {
        getApplicationInfo(packageName, flags)
    }

/** Display.getRoundedCorner 是 API 31 引入。 */
internal fun Display.compatCornerRadius(position: Int): Int =
    if (Build.VERSION.SDK_INT >= 31) getRoundedCorner(position)?.radius ?: 0 else 0

/** WindowInsets.getRoundedCorner 是 API 31 引入。 */
internal fun WindowInsets.compatCornerRadius(position: Int): Int =
    if (Build.VERSION.SDK_INT >= 31) getRoundedCorner(position)?.radius ?: 0 else 0

/** PackageManager.ComponentInfoFlags 是 API 33 引入。 */
@Suppress("DEPRECATION")
internal fun PackageManager.getServiceInfoCompat(
    component: ComponentName,
    flags: Int,
): ServiceInfo =
    if (Build.VERSION.SDK_INT >= 33) {
        getServiceInfo(component, PackageManager.ComponentInfoFlags.of(flags.toLong()))
    } else {
        getServiceInfo(component, flags)
    }

/** Environment.isExternalStorageManager 是 Android 11（API 30）新增。
 *  Android 10 在 manifest 声明 requestLegacyExternalStorage=true 下已具备完整外部存储访问，
 *  无需也不存在「所有文件访问权限」开关，因此直接视为已授权。
 */
internal fun isPublicStorageGranted(): Boolean =
    Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

/** WindowManager.getCurrentWindowMetrics 是 Android 11（API 30）新增；Android 10 用 defaultDisplay。 */
@Suppress("DEPRECATION")
internal fun WindowManager.compatCurrentWindowBounds(): Rect =
    if (Build.VERSION.SDK_INT >= 30) {
        @Suppress("NewApi")
        currentWindowMetrics.bounds
    } else {
        val point = Point()
        defaultDisplay.getRealSize(point)
        Rect(0, 0, point.x, point.y)
    }

/** WindowMetrics.getWindowInsets 是 Android 11（API 30）新增；Android 10 返回空 insets。 */
internal fun WindowManager.compatCurrentWindowInsets(): WindowInsetsCompat =
    if (Build.VERSION.SDK_INT >= 30) {
        @Suppress("NewApi")
        currentWindowMetrics?.windowInsets?.let(WindowInsetsCompat::toWindowInsetsCompat)
            ?: WindowInsetsCompat.Builder().build()
    } else {
        WindowInsetsCompat.Builder().build()
    }

/** WindowManager.LayoutParams.setFitInsetsTypes 是 Android 11（API 30）新增。 */
internal fun WindowManager.LayoutParams.compatClearFitInsets() {
    if (Build.VERSION.SDK_INT >= 30) {
        @Suppress("NewApi")
        setFitInsetsTypes(0)
    }
    // Android 10 没有 setFitInsetsTypes；调用方已设置 FLAG_LAYOUT_NO_LIMITS，无需额外处理。
}
