package es.grabadora.llamadas

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Descarga (una sola vez) el modelo de español para transcribir sin conexión. */
object ModelDownloader {
    const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"
    const val MODEL_SIZE_MB = 39

    fun modelDir(c: Context) = File(c.filesDir, "modelo-es")
    fun isReady(c: Context) = File(modelDir(c), ".listo").exists()

    /** Bloqueante: llamar desde un hilo en segundo plano. */
    fun download(c: Context, onProgress: (Int) -> Unit) {
        val zip = File(c.cacheDir, "modelo.zip")
        val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode != 200) throw IllegalStateException("El servidor respondió ${conn.responseCode}")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                zip.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val p = if (total > 0) (done * 100 / total).toInt() else -1
                        if (p != last) { last = p; onProgress(p) }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val dest = modelDir(c)
        dest.deleteRecursively()
        dest.mkdirs()
        val destPath = dest.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                // Quita la carpeta raíz del zip (vosk-model-small-es-0.42/...)
                val rel = e.name.substringAfter('/', "")
                if (rel.isEmpty()) continue
                val f = File(dest, rel)
                if (!f.canonicalPath.startsWith(destPath)) continue
                if (e.isDirectory) f.mkdirs() else {
                    f.parentFile?.mkdirs()
                    f.outputStream().use { zin.copyTo(it) }
                }
            }
        }
        zip.delete()
        File(dest, ".listo").writeText("ok")
    }
}
