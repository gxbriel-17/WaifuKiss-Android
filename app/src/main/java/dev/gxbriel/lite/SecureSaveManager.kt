package dev.gxbriel.lite

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import android.util.Log
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureSaveManager(context: Context) {
    private val appContext = context.applicationContext
    private val primaryFile = File(appContext.filesDir, "secure_monetization_v2.dat")
    private val backupFile = File(appContext.filesDir, "secure_monetization_v2.bak")

    private fun getOrCreateKey(): SecretKey {
        return runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generator.generateKey()
        }.getOrElse { throw IllegalStateException("Android Keystore is unavailable", it) }
    }

    /** Writes only authenticated ciphertext. A failure leaves the last good save untouched. */
    fun writeJson(json: JSONObject): Boolean = writePayload(json.toString())

    fun enqueue(snapshot: String) {
        writer.enqueue(snapshot, ::writePayload)
    }

    // A critical write waits behind all older snapshots.
    fun writeSnapshot(snapshot: String): Boolean = try {
        writer.confirm(snapshot, ::writePayload)
    } catch (error: Exception) {
        Log.e("SecureSave", "Unable to confirm save", error)
        false
    }

    private fun writePayload(snapshot: String): Boolean = benchmarkTraceSection("SavePipeline.diskWrite") {
        synchronized(this) {
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
                val encrypted = cipher.doFinal(snapshot.toByteArray(Charsets.UTF_8))
                val payload = "v2:" + Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(encrypted, Base64.NO_WRAP)
                val tmp = File(appContext.filesDir, "secure_monetization_v2.tmp")
                tmp.writeText(payload, Charsets.UTF_8)
                if (tryReadFile(primaryFile) != null) {
                    val backupTmp = File(appContext.filesDir, "secure_monetization_v2.bak.tmp")
                    Files.copy(primaryFile.toPath(), backupTmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    replaceFile(backupTmp, backupFile)
                }
                replaceFile(tmp, primaryFile)
                true
            } catch (error: Exception) {
                Log.e("SecureSave", "Unable to write save", error)
                false
            }
        }
    }

    private fun replaceFile(source: File, target: File) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun readJson(): JSONObject? {
        synchronized(this) {
            val primary = tryReadFile(primaryFile)
            if (primary != null) {
                return primary
            }
            if (primaryFile.exists()) {
                MonetizationAnalytics.saveIntegrityFailed("primary_corrupted")
            }
            val backup = tryReadFile(backupFile)
            if (backup != null) {
                return backup
            }
            if (backupFile.exists()) {
                MonetizationAnalytics.saveIntegrityFailed("backup_corrupted")
            }
            return null
        }
    }

    private fun tryReadFile(file: File): JSONObject? {
        if (!file.exists()) return null
        return try {
            val content = file.readText(Charsets.UTF_8)
            val jsonStr = when {
                content.startsWith("v2:") -> {
                    val parts = content.split(":", limit = 3)
                    if (parts.size != 3) return null
                    val key = getOrCreateKey()
                    val iv = Base64.decode(parts[1], Base64.NO_WRAP)
                    val encrypted = Base64.decode(parts[2], Base64.NO_WRAP)
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(encrypted), Charsets.UTF_8)
                }
                else -> return null
            }
            JSONObject(jsonStr)
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private val writer = OrderedSaveQueue()
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "hentai_clicker_lite_save_key_v2"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
