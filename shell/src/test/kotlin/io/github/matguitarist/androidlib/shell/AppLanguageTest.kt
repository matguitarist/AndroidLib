package io.github.matguitarist.androidlib.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test fun readsLocaleTags() {
        assertEquals(AppLanguage.System, AppLanguage.fromTags(""))
        assertEquals(AppLanguage.English, AppLanguage.fromTags("en-CA"))
        assertEquals(AppLanguage.French, AppLanguage.fromTags("fr_CA,en"))
        assertEquals(AppLanguage.System, AppLanguage.fromTags("de-DE"))
    }
}
