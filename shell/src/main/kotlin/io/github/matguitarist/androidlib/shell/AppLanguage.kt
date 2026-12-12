package io.github.matguitarist.androidlib.shell

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList

/** Per-app language choice for Android 13+ LocaleManager: System, English, or Français. */
enum class AppLanguage(val tag: String) {
    System(""),
    English("en"),
    French("fr");

    companion object {
        /** True on Android 13+ (API 33+) where per-app [LocaleManager] is supported. */
        val isSupported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        /** From the app's locale list as Android stores it ("" when it follows the phone). */
        fun fromTags(tags: String): AppLanguage {
            val first = tags.substringBefore(',').substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it != System && it.tag == first } ?: System
        }

        /** Reads the current per-app language on Android 13+, or [System] on older versions. */
        fun current(context: Context): AppLanguage {
            if (!isSupported) return System
            val manager = context.getSystemService(LocaleManager::class.java) ?: return System
            return fromTags(manager.applicationLocales.toLanguageTags())
        }

        /** Applies [language] via [LocaleManager] on Android 13+; no-op on older versions. */
        fun apply(context: Context, language: AppLanguage) {
            if (!isSupported) return
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            manager.applicationLocales = if (language == System) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.tag)
            }
        }
    }
}
