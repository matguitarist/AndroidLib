package io.github.matguitarist.androidlib.shell

import android.annotation.SuppressLint
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.ChecksSdkIntAtLeast
import java.util.Locale

/**
 * Per-app language choice: System, English, or Français.
 *
 * Android 13 and later keep the choice themselves and show it in the system's settings too. On older versions the
 * choice is kept in the app's preferences, and only shows in activities that wrap their context:
 * `override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))`.
 */
enum class AppLanguage(val tag: String) {
    System(""),
    English("en"),
    French("fr");

    companion object {
        /** Where the choice is kept before Android 13. An app that kept its own can name its old file and key. */
        @Volatile var prefsName: String = "androidlib_shell"
        @Volatile var prefsKey: String = "language"

        /** True on Android 13+ (API 33+), where Android keeps the choice and no [wrap] is needed. */
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
        val isSupported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        /** From the app's locale list as Android stores it ("" when it follows the phone). */
        fun fromTags(tags: String): AppLanguage {
            val first = tags.substringBefore(',').substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it != System && it.tag == first } ?: System
        }

        fun current(context: Context): AppLanguage {
            if (!isSupported) return fromTags(prefs(context).getString(prefsKey, "").orEmpty())
            val manager = context.getSystemService(LocaleManager::class.java) ?: return System
            return fromTags(manager.applicationLocales.toLanguageTags())
        }

        /** Applies [language]. Before Android 13, it is saved and [context], when it is an activity, starts again. */
        fun apply(context: Context, language: AppLanguage) {
            if (!isSupported) {
                prefs(context).edit().putString(prefsKey, language.tag).apply()
                (context as? Activity)?.recreate()
                return
            }
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            manager.applicationLocales = if (language == System) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.tag)
            }
        }

        /**
         * [base] in the chosen language, for attachBaseContext before Android 13. Later versions get [base] back.
         * An app shipped as a bundle keeps every language in it with `bundle { language { enableSplit = false } }`.
         */
        @SuppressLint("AppBundleLocaleChanges")
        fun wrap(base: Context): Context {
            if (isSupported) return base
            val language = current(base)
            // Dates and numbers follow the default locale, which has to go back too when the choice does.
            val locale = if (language == System) Resources.getSystem().configuration.locales[0] else Locale.forLanguageTag(language.tag)
            Locale.setDefault(locale)
            if (language == System) return base
            val configuration = Configuration(base.resources.configuration)
            configuration.setLocale(locale)
            return base.createConfigurationContext(configuration)
        }

        private fun prefs(context: Context) = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    }
}
