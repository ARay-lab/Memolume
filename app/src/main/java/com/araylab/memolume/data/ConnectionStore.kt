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
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class SavedConnection(val connection: Connection, val account: Account?)

internal interface ConnectionFileIo {
    val lockKey: String
    fun read(): ByteArray?
    fun write(bytes: ByteArray)
    fun delete()
}

internal interface ConnectionPayloadCodec {
    fun encode(connection: Connection, account: Account): ByteArray
    fun decode(bytes: ByteArray): SavedConnection
}

internal class ConnectionStore internal constructor(
    private val fileIo: ConnectionFileIo,
    private val codec: ConnectionPayloadCodec,
) {
    constructor(context: Context) : this(
        fileIo = AtomicConnectionFileIo(File(context.noBackupFilesDir, "memos-connection")),
        codec = KeystoreConnectionCodec(),
    )

    private val ioLock: Any = lockFor(fileIo.lockKey)

    suspend fun load(): SavedConnection? = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            loadUnlocked()
        }
    }

    suspend fun save(connection: Connection, account: Account) = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            val encoded = codec.encode(connection, account)
            fileIo.write(encoded)
        }
    }

    /**
     * Atomically persists an updated account profile only if the currently persisted connection
     * still matches [expectedConnection] and [expectedAccount], and [isStillActive] remains true
     * inside the serialized I/O critical section.
     */
    suspend fun updateAccountIfMatches(
        expectedConnection: Connection,
        expectedAccount: Account,
        updatedAccount: Account,
        isStillActive: () -> Boolean = { true },
    ): Boolean = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            if (!isStillActive()) return@withContext false
            val current = loadUnlocked() ?: return@withContext false
            if (current.connection.server != expectedConnection.server ||
                current.connection.token != expectedConnection.token ||
                current.account?.name != expectedAccount.name
            ) {
                return@withContext false
            }
            val encoded = codec.encode(expectedConnection, updatedAccount)
            if (!isStillActive()) return@withContext false
            fileIo.write(encoded)
            true
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            fileIo.delete()
        }
    }

    private fun loadUnlocked(): SavedConnection? {
        val bytes = fileIo.read() ?: return null
        return codec.decode(bytes)
    }

    private companion object {
        private val fileLocks = ConcurrentHashMap<String, Any>()

        fun lockFor(lockKey: String): Any = fileLocks.computeIfAbsent(lockKey) { Any() }
    }
}

private class AtomicConnectionFileIo(baseFile: File) : ConnectionFileIo {
    private val file = AtomicFile(baseFile)
    override val lockKey: String = runCatching { baseFile.canonicalFile.path }
        .getOrElse { baseFile.absoluteFile.path }

    override fun read(): ByteArray? = try {
        file.readFully()
    } catch (error: FileNotFoundException) {
        if (file.baseFile.exists()) throw error
        null
    }

    override fun write(bytes: ByteArray) {
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    override fun delete() {
        file.delete()
        if (file.baseFile.exists()) throw IOException("Could not clear connection")
    }
}

private class KeystoreConnectionCodec : ConnectionPayloadCodec {
    override fun encode(connection: Connection, account: Account): ByteArray {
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
        return ByteArray(cipher.iv.size + encrypted.size).apply {
            cipher.iv.copyInto(this, destinationOffset = 0)
            encrypted.copyInto(this, destinationOffset = cipher.iv.size)
        }
    }

    override fun decode(bytes: ByteArray): SavedConnection {
        if (bytes.size <= ivSize) throw IOException("Invalid connection file")
        val key = keyStore().getKey(alias, null) as? SecretKey ?: throw IOException("Missing key")
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, ivSize))
        val decoded = JSONObject(cipher.doFinal(bytes, ivSize, bytes.size - ivSize).decodeToString())
        val connection = MemosApi.connection(decoded.getString("server"), decoded.getString("token"))
        val account = decoded.optJSONObject("account")?.let {
            Account(it.getString("name"), it.getString("label"), it.optString("avatarUrl", ""))
        }
        return SavedConnection(connection, account)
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
