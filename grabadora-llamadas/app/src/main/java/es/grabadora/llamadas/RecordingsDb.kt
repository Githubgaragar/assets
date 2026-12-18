package es.grabadora.llamadas

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

object Kind {
    const val PHONE = "TELEFONO"
    const val WHATSAPP = "WHATSAPP"
}

object TranscriptStatus {
    const val NONE = "NINGUNA"
    const val PENDING = "PENDIENTE"
    const val RUNNING = "TRANSCRIBIENDO"
    const val DONE = "LISTA"
    const val ERROR = "ERROR"
}

data class Recording(
    val id: Long,
    val audioUri: String,
    val fileName: String,
    val kind: String,
    val direction: String?,
    val number: String?,
    val name: String?,
    val startedAt: Long,
    val durationMs: Long,
    val transcript: String?,
    val transcriptStatus: String,
    val transcriptUri: String?,
    val silent: Boolean,
    val diag: String? = null,
) {
    val displayName: String
        get() = name ?: number ?: if (kind == Kind.WHATSAPP) "Contacto de WhatsApp" else "Número oculto"
}

class RecordingsDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "grabaciones.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE grabaciones (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                audio_uri TEXT NOT NULL,
                file_name TEXT NOT NULL,
                kind TEXT NOT NULL,
                direction TEXT,
                number TEXT,
                name TEXT,
                started_at INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL,
                transcript TEXT,
                transcript_status TEXT NOT NULL,
                transcript_uri TEXT,
                silent INTEGER NOT NULL DEFAULT 0,
                diag TEXT
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE grabaciones ADD COLUMN diag TEXT")
    }

    fun insert(r: Recording): Long {
        val v = ContentValues().apply {
            put("audio_uri", r.audioUri)
            put("file_name", r.fileName)
            put("kind", r.kind)
            put("direction", r.direction)
            put("number", r.number)
            put("name", r.name)
            put("started_at", r.startedAt)
            put("duration_ms", r.durationMs)
            put("transcript", r.transcript)
            put("transcript_status", r.transcriptStatus)
            put("transcript_uri", r.transcriptUri)
            put("silent", if (r.silent) 1 else 0)
            put("diag", r.diag)
        }
        val id = writableDatabase.insert("grabaciones", null, v)
        notifyChanged()
        return id
    }

    fun setTranscriptStatus(id: Long, status: String) {
        writableDatabase.update("grabaciones", ContentValues().apply { put("transcript_status", status) }, "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    fun setTranscript(id: Long, text: String, uri: String?) {
        val v = ContentValues().apply {
            put("transcript", text)
            put("transcript_uri", uri)
            put("transcript_status", TranscriptStatus.DONE)
        }
        writableDatabase.update("grabaciones", v, "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    fun delete(id: Long) {
        writableDatabase.delete("grabaciones", "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    fun get(id: Long): Recording? =
        readableDatabase.query("grabaciones", null, "id=?", arrayOf(id.toString()), null, null, null).use {
            if (it.moveToFirst()) read(it) else null
        }

    fun all(): List<Recording> =
        readableDatabase.query("grabaciones", null, null, null, null, null, "started_at DESC").use {
            val out = ArrayList<Recording>()
            while (it.moveToNext()) out.add(read(it))
            out
        }

    /** Grabaciones que se quedaron a medias (por ejemplo, si el teléfono se reinició). */
    fun interruptedTranscriptions(): List<Recording> =
        all().filter { it.transcriptStatus == TranscriptStatus.PENDING || it.transcriptStatus == TranscriptStatus.RUNNING }

    private fun read(c: Cursor): Recording {
        fun s(col: String): String? = c.getColumnIndexOrThrow(col).let { if (c.isNull(it)) null else c.getString(it) }
        fun l(col: String): Long = c.getLong(c.getColumnIndexOrThrow(col))
        return Recording(
            id = l("id"),
            audioUri = s("audio_uri")!!,
            fileName = s("file_name")!!,
            kind = s("kind")!!,
            direction = s("direction"),
            number = s("number"),
            name = s("name"),
            startedAt = l("started_at"),
            durationMs = l("duration_ms"),
            transcript = s("transcript"),
            transcriptStatus = s("transcript_status") ?: TranscriptStatus.NONE,
            transcriptUri = s("transcript_uri"),
            silent = l("silent") != 0L,
            diag = s("diag"),
        )
    }

    companion object {
        @Volatile private var instance: RecordingsDb? = null
        fun get(c: Context): RecordingsDb =
            instance ?: synchronized(this) { instance ?: RecordingsDb(c).also { instance = it } }

        private val listeners = CopyOnWriteArraySet<() -> Unit>()
        private val main = Handler(Looper.getMainLooper())
        fun addListener(l: () -> Unit) = listeners.add(l)
        fun removeListener(l: () -> Unit) = listeners.remove(l)
        private fun notifyChanged() = main.post { listeners.forEach { it() } }
    }
}
