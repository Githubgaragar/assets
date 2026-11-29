package es.grabadora.llamadas

import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class ExclusionsActivity : AppCompatActivity() {

    private lateinit var list: ListView
    private lateinit var empty: TextView
    private var items: List<Excluded> = emptyList()

    private val pickContact = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@registerForActivityResult
        contentResolver.query(
            uri,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
            null, null, null
        )?.use {
            if (it.moveToFirst()) {
                Exclusions.add(this, it.getString(0) ?: return@use, it.getString(1))
                reload()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exclusions)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        list = findViewById(R.id.list)
        empty = findViewById(R.id.empty)

        findViewById<Button>(R.id.btn_contact).setOnClickListener {
            pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        }
        findViewById<Button>(R.id.btn_number).setOnClickListener { askNumber() }
        list.setOnItemClickListener { _, _, pos, _ ->
            val e = items[pos]
            AlertDialog.Builder(this)
                .setMessage("¿Volver a grabar las llamadas de ${e.name ?: e.number}?")
                .setPositiveButton("Quitar de la lista") { _, _ -> Exclusions.remove(this, e); reload() }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        reload()
    }

    private fun askNumber() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            hint = "Ej.: 612 345 678"
        }
        AlertDialog.Builder(this)
            .setTitle("Número que no se grabará")
            .setView(input)
            .setPositiveButton("Añadir") { _, _ ->
                val n = input.text.toString().trim()
                if (n.count { it.isDigit() } >= 3) {
                    Exclusions.add(this, n, CallLogLookup.contactName(this, n))
                    reload()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun reload() {
        items = Exclusions.all(this)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1,
            items.map { if (it.name != null) "${it.name}\n${it.number}" else it.number })
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}
