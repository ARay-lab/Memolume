package com.araylab.memolume.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class SavedConnection(val connection: Connection, val account: Account?)

internal class ConnectionStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "memos-connection"))

    suspend fun load(): SavedConnection? = withContext(Dispatchers.IO) {
        val encrypted = try {
            file.readFully()
        } catch (error: FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            return@withContext null
        }
        if (encrypted.size <= ivSize) throw IOException("Invalid connection file")
        val key = keyStore().getKey(alias, null) as? SecretKey ?: throw IOException("Missing key")
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encrypted, 0, ivSize))
        val decoded = JSONObject(cipher.doFinal(encrypted, ivSize, encrypted.size - ivSize).decodeToString())
        val connection = MemosApi.connection(decoded.getString("server"), decoded.getString("token"))
        val account = decoded.optJSONObject("account")?.let {
            Account(it.getString("name"), it.getString("label"), it.optString("avatarUrl", ""))
        }
        SavedConnection(connection, account)
    }

    suspend fun save(connection: Connection, account: Account) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        check(cipher.iv.size == ivSize)
        val json = JSONObject()
            .put("server", connection.server)
            .put("token", connection.token)
            .put(
                "account",
                JSONObject()
                    .put("name", account.name)
                    .put("label", account.label)
                    .put("avatarUrl", account.avatarUrl),
            )
        val encrypted = cipher.doFinal(json.toString().encodeToByteArray())
        val stream = file.startWrite()
        try {
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        if (file.baseFile.exists()) throw IOException("Could not clear connection")
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun getOrCreateKey(): SecretKey {
        (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val alias = "memolume-connection"
        const val transformation = "AES/GCM/NoPadding"
        const val ivSize = 12
    }
}
