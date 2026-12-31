package ru.zpotify.feature.upload

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

data class PickedFileMeta(
    val name: String,
    val sizeBytes: Long,
)

interface UploadFileReader {
    suspend fun describe(uriString: String): PickedFileMeta

    suspend fun readBytes(
        uriString: String,
        maxBytes: Int,
    ): ByteArray

    fun openStream(uriString: String): InputStream?
}

@Singleton
class AndroidUploadFileReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : UploadFileReader {
        override suspend fun describe(uriString: String): PickedFileMeta =
            withContext(Dispatchers.IO) {
                val uri = Uri.parse(uriString)
                var name = uri.lastPathSegment?.substringAfterLast('/') ?: "track"
                var size = -1L
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
                PickedFileMeta(name = name, sizeBytes = size)
            }

        override suspend fun readBytes(
            uriString: String,
            maxBytes: Int,
        ): ByteArray =
            withContext(Dispatchers.IO) {
                val stream = context.contentResolver.openInputStream(Uri.parse(uriString)) ?: error("Cannot open file")
                stream.use {
                    val bytes = it.readBytes()
                    require(bytes.size <= maxBytes) { "File is too large" }
                    bytes
                }
            }

        override fun openStream(uriString: String): InputStream? =
            context.contentResolver.openInputStream(Uri.parse(uriString))
    }
