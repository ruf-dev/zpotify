package ru.zpotify.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val UNSIGNED_BYTE_MASK = 0xff
private const val KEY_ALIAS = "zpotify.session"
private const val KEY_SIZE_BITS = 256
private const val GCM_IV_BYTES = 12
private const val GCM_TAG_BYTES = 16
private const val GCM_TAG_BITS = 128

private object SessionSerializer : Serializer<Session?> {
    override val defaultValue: Session? = null

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val specification =
            KeyGenParameterSpec
                .Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build()
        generator.init(specification)
        return generator.generateKey()
    }

    override suspend fun readFrom(input: InputStream): Session? {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return null
        val buffer = ByteBuffer.wrap(bytes)
        val ivLength = buffer.get().toInt() and UNSIGNED_BYTE_MASK
        require(ivLength == GCM_IV_BYTES && buffer.remaining() > ivLength + GCM_TAG_BYTES)
        val iv = ByteArray(ivLength).also(buffer::get)
        val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val data = JSONObject(cipher.doFinal(encrypted).toString(Charsets.UTF_8))
        val session =
            Session(
                data.getString("access"),
                data.getString("refresh"),
                data.getLong("accessExpiry"),
                data.getLong("refreshExpiry"),
            )
        require(session.accessToken.isNotBlank() && session.refreshToken.isNotBlank())
        return session
    }

    override suspend fun writeTo(
        t: Session?,
        output: OutputStream,
    ) {
        if (t == null) return
        val data =
            JSONObject()
                .put("access", t.accessToken)
                .put("refresh", t.refreshToken)
                .put("accessExpiry", t.accessExpiresAtMillis)
                .put("refreshExpiry", t.refreshExpiresAtMillis)
                .toString()
                .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        output.write(cipher.iv.size)
        output.write(cipher.iv)
        output.write(cipher.doFinal(data))
    }
}

class EncryptedSessionStore(
    context: Context,
) : SessionStore {
    private val store: DataStore<Session?> =
        DataStoreFactory.create(
            serializer = SessionSerializer,
            produceFile = { context.applicationContext.dataStoreFile("session.enc") },
        )

    override suspend fun read(): Session? = store.data.first()

    override suspend fun write(session: Session) {
        store.updateData { session }
    }

    override suspend fun clear() {
        store.updateData { null }
    }
}
