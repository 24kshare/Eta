package io.github.mangi.eta.data.repository

import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import java.util.Locale

@android.annotation.SuppressLint("NewApi")
class LanguageSettingsRepository(context: Context) {
    private val appContext = context.applicationContext

    /**
     * LocaleManager 是 Android 13（API 33）才有的系统服务。
     * Android 11/12 上 getSystemService 返回 null，原实现用 requireNotNull 会直接崩溃。
     */
    private val localeManager: LocaleManager? =
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.getSystemService(LocaleManager::class.java)
        } else {
            null
        }

    /** 应用级语言切换是否可用（适合 Android 13 及以上系统）。 */
    val isSupported: Boolean get() = localeManager != null

    val supportedLocales: List<Locale> = localeManager?.let {
        LocaleConfig(appContext).supportedLocales?.let { locales ->
            List(locales.size()) { index -> locales[index] }
        }
    }.orEmpty()

    fun selectedLocale(): Locale? = localeManager?.applicationLocales
        ?.takeIf { !it.isEmpty }
        ?.get(0)

    fun selectLocale(locale: Locale?) {
        val manager = localeManager ?: return
        require(locale == null || locale in supportedLocales)
        val locales = if (locale == null) LocaleList.getEmptyLocaleList() else LocaleList(locale)
        if (manager.applicationLocales != locales) {
            manager.applicationLocales = locales
        }
    }
}
