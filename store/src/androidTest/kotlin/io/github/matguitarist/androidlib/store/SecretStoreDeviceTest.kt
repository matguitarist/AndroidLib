package io.github.matguitarist.androidlib.store

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.util.Collections
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class SecretStoreDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = "secrets_test"
    private val prefs get() = context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private fun deleteKey() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("${context.packageName}.$file")

    @After
    fun cleanUp() {
        prefs.edit().clear().commit()
        deleteKey()
    }

    @Test
    fun keepsASecretAcrossInstancesAndNeverInTheClear() {
        SecretStore(context, file).set("token", "ghp_é-secret")
        assertEquals("ghp_é-secret", SecretStore(context, file).string("token"))
        assertFalse(prefs.getString("token", "")!!.contains("secret"))
        SecretStore(context, file).set("token", null)
        assertFalse("token" in SecretStore(context, file))
    }

    @Test
    fun oneSecretCannotTakeAnothersPlace() {
        val store = SecretStore(context, file)
        store.set("a", "one")
        prefs.edit().putString("b", prefs.getString("a", null)).commit()
        assertThrows(SecretException::class.java) { store.read("b") }
        assertNull(store.string("b"))
    }

    @Test
    fun aRestoredBackupReadsAsMissingAndCanBeReplaced() {
        val store = SecretStore(context, file)
        store.set("token", "old")
        deleteKey()
        assertThrows(SecretException::class.java) { store.read("token") }
        assertNull(store.string("token"))
        store.set("token", "new")
        assertEquals("new", store.string("token"))
    }

    @Test
    fun manyThreadsShareOneKey() {
        val failures = Collections.synchronizedList(ArrayList<Throwable>())
        List(8) { n -> thread { runCatching { SecretStore(context, file).set("s$n", "value $n") }.onFailure { failures += it } } }.forEach { it.join() }
        assertTrue(failures.toString(), failures.isEmpty())
        repeat(8) { assertEquals("value $it", SecretStore(context, file).string("s$it")) }
    }
}
