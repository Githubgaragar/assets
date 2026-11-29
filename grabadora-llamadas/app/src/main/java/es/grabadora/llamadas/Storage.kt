package es.grabadora.llamadas

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Guarda los archivos en carpetas públicas del teléfono para que no se pierdan
 * aunque desinstales la app:
 *   Audio:          Recordings/GrabadoraLlamadas
 *   Transcripciones: Documents/GrabadoraLlamadas
 */
object Storage {
    const val FOLDER = "GrabadoraLlamadas"

    fun saveAudio(c: Context, temp: File, displayName: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.TITLE, displayName.removeSuffix(".wav"))
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RECORDINGS + "/" + FOLDER)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        return copyInto(c, MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values, MediaStore.Audio.Media.IS_PENDING) { out ->
            temp.inputStream().use { it.copyTo(out) }
        }
    }

    fun saveTranscript(c: Context, displayName: String, text: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, displayName)
            put(MediaStore.Files.FileColumns.MIME_TYPE, "text/plain")
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER)
            put(MediaStore.Files.FileColumns.IS_PENDING, 1)
        }
        return copyInto(c, MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values, MediaStore.Files.FileColumns.IS_PENDING) { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        }
    }

    private fun copyInto(c: Context, collection: Uri, values: ContentValues, pendingCol: String, write: (java.io.OutputStream) -> Unit): Uri? {
        val resolver = c.contentResolver
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)!!.use(write)
            resolver.update(uri, ContentValues().apply { put(pendingCol, 0) }, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    fun delete(c: Context, uri: String?) {
        if (uri == null) return
        try { c.contentResolver.delete(Uri.parse(uri), null, null) } catch (_: Exception) {}
    }
}
