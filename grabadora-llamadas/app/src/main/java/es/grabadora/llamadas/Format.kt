package es.grabadora.llamadas

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    private val dateFmt = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es", "ES"))
    private val fileFmt = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)

    fun date(t: Long): String = dateFmt.format(Date(t))
    fun fileStamp(t: Long): String = fileFmt.format(Date(t))

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    fun kind(r: Recording): String = when (r.kind) {
        Kind.WHATSAPP -> "WhatsApp"
        else -> "Teléfono" + (r.direction?.let { " ($it)".lowercase() } ?: "")
    }

    fun safeFileName(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(60)
}
