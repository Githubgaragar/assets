package es.grabadora.llamadas

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Excluded(val number: String, val name: String?)

/** Lista de números (y nombres de contacto) que nunca se graban. */
object Exclusions {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("exclusiones", Context.MODE_PRIVATE)

    fun all(c: Context): List<Excluded> {
        val raw = sp(c).getString("lista", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Excluded(o.getString("number"), o.optString("name").takeIf { s -> s.isNotBlank() })
        }
    }

    private fun save(c: Context, list: List<Excluded>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("number", it.number).put("name", it.name ?: "")) }
        sp(c).edit().putString("lista", arr.toString()).apply()
    }

    fun add(c: Context, number: String, name: String?) {
        val list = all(c).filterNot { sameNumber(it.number, number) }
        save(c, list + Excluded(number.trim(), name?.trim()?.takeIf { it.isNotEmpty() }))
    }

    fun remove(c: Context, item: Excluded) {
        save(c, all(c).filterNot { it.number == item.number })
    }

    /** ¿Debe descartarse una llamada con este número o este nombre de contacto? */
    fun isExcluded(c: Context, number: String?, name: String?): Boolean {
        return all(c).any { e ->
            (number != null && sameNumber(e.number, number)) ||
                (name != null && e.name != null && e.name.equals(name.trim(), ignoreCase = true))
        }
    }

    /** Compara dos números ignorando prefijos (+34, 0034, espacios...). */
    fun sameNumber(a: String, b: String): Boolean {
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.isEmpty() || db.isEmpty()) return false
        if (da == db) return true
        val n = minOf(9, da.length, db.length)
        if (n < 6) return false
        return da.takeLast(n) == db.takeLast(n)
    }
}
