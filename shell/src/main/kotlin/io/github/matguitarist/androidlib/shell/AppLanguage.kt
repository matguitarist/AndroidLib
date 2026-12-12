package io.github.matguitarist.androidlib.shell

/** Per-app language choice for Android 13+ LocaleManager: System, English, or Français. */
enum class AppLanguage(val tag: String) {
    System(""),
    English("en"),
    French("fr");

    companion object {
        /** From the app's locale list as Android stores it ("" when it follows the phone). */
        fun fromTags(tags: String): AppLanguage {
            val first = tags.substringBefore(',').substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it != System && it.tag == first } ?: System
        }
    }
}
