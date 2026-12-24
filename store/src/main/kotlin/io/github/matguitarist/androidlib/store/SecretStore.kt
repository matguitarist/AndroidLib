package io.github.matguitarist.androidlib.store

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small secrets by name: a token, a password, a sync key. [InMemorySecrets] stands in for [SecretStore] in tests. */
interface Secrets {
    /** The secret, or null when there is none. Throws [SecretException] when there is one that can't be opened. */
    fun read(name: String): ByteArray?

    /** Saves [value], or removes the secret when it's null. Throws [SecretException] when it couldn't. */
    fun write(name: String, value: ByteArray?)

    operator fun contains(name: String): Boolean

    /** [read] as text, with null also for a secret that can't be opened: the person signs in again. */
    fun string(name: String): String? = try {
        read(name)?.toString(Charsets.UTF_8)
    } catch (_: SecretException) {
        null
    }

    /** Saves [value]. Null or blank removes it. */
    fun set(name: String, value: String?) = write(name, value?.takeUnless { it.isBlank() }?.toByteArray(Charsets.UTF_8))
}

class SecretException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Secrets encrypted (AES-256-GCM) with a key that never leaves the Android Keystore: Android's Keychain, as FileKit's
 * `Keychain` is on the Mac. Only what's encrypted reaches the app's preferences, so a backup restored on another phone
 * holds nothing readable there: [read] throws, [string] gives null.
 *
 * Every call takes a few milliseconds, more on an old phone. Read once, off the main thread, and keep the value.
 *
 * @param file the preferences file the encrypted secrets are kept in, and the Keystore key's name.
 */
class SecretStore(context: Context, file: String = "androidlib_secrets") : Secrets {
    private val prefs = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)
    private val alias = "${context.packageName}.$file"

    override fun read(name: String): ByteArray? {
        val saved = prefs.getString(name, null) ?: return null
        try {
            val sealed = Base64.decode(saved, Base64.NO_WRAP)
            val key = synchronized(keyLock) { existingKey() } ?: throw SecretException("The key of \"$name\" is gone")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            cipher.updateAAD(name.toByteArray())
            return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (error: SecretException) {
            throw error
        } catch (error: Exception) { // the Keystore throws checked and unchecked ones, differently on each phone
            throw SecretException("Can't open \"$name\"", error)
        }
    }

    @SuppressLint("ApplySharedPref") // a secret that didn't reach the disk has to be known here
    override fun write(name: String, value: ByteArray?) {
        val edit = prefs.edit()
        if (value == null) edit.remove(name) else edit.putString(name, seal(name, value))
        if (!edit.commit()) throw SecretException("Can't save \"$name\"")
    }

    override fun contains(name: String): Boolean = prefs.contains(name)

    private fun seal(name: String, value: ByteArray): String = try {
        encrypt(name, value, synchronized(keyLock) { existingKey() ?: newKey() })
    } catch (error: Exception) {
        // A key Android has given up on (some do when the screen lock changes) opens nothing anymore: start a new one.
        if (error !is InvalidKeyException && error !is UnrecoverableKeyException) throw SecretException("Can't seal \"$name\"", error)
        try {
            encrypt(name, value, synchronized(keyLock) { newKey() })
        } catch (again: GeneralSecurityException) {
            throw SecretException("Can't seal \"$name\"", again)
        }
    }

    private fun encrypt(name: String, value: ByteArray, key: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(name.toByteArray()) // so one secret can't be put in another's place
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value), Base64.NO_WRAP)
    }

    private fun existingKey(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(alias, null) as? SecretKey

    private fun newKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        /** Two threads that each made the key would leave one of them with a secret nothing opens. */
        val keyLock = Any()
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val IV_BYTES = 12
    }
}

/** For tests and previews: nothing is saved. */
class InMemorySecrets : Secrets {
    private val values = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    override fun read(name: String): ByteArray? = values[name]?.copyOf()
    override fun write(name: String, value: ByteArray?) {
        if (value == null) values.remove(name) else values[name] = value.copyOf()
    }
    override fun contains(name: String): Boolean = values.containsKey(name)
}
