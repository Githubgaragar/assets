package es.grabadora.llamadas

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract

data class CallInfo(val number: String?, val name: String?, val direction: String?)

object CallLogLookup {

    /**
     * Busca en el registro de llamadas la última llamada, siempre que haya empezado
     * después de [notBefore] (hora en que empezó a sonar o se marcó).
     */
    fun lastCall(c: Context, notBefore: Long): CallInfo? {
        if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return null
        val proj = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE)
        c.contentResolver.query(CallLog.Calls.CONTENT_URI, proj, null, null, CallLog.Calls.DATE + " DESC")?.use { cur ->
            if (!cur.moveToFirst()) return null
            val date = cur.getLong(3)
            if (date < notBefore - 15_000L) return null
            val number = cur.getString(0)?.takeIf { it.isNotBlank() }
            val cached = cur.getString(1)?.takeIf { it.isNotBlank() }
            val direction = when (cur.getInt(2)) {
                CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> "Entrante"
                CallLog.Calls.OUTGOING_TYPE -> "Saliente"
                else -> null
            }
            return CallInfo(number, cached ?: number?.let { contactName(c, it) }, direction)
        }
        return null
    }

    fun contactName(c: Context, number: String): String? {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return try {
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: Exception) { null }
    }
}
