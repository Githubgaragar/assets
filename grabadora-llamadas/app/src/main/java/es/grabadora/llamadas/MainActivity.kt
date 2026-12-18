package es.grabadora.llamadas

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var banner: TextView
    private lateinit var empty: TextView
    private val adapter = Adapter()
    private val listener: () -> Unit = { reload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        banner = findViewById(R.id.banner)
        empty = findViewById(R.id.empty)
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))
        list.adapter = adapter
        banner.setOnClickListener { startActivity(Intent(this, SetupActivity::class.java)) }
        if (savedInstanceState == null && SetupState.problems(this).isNotEmpty()) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
    }

    override fun onStart() {
        super.onStart()
        RecordingsDb.addListener(listener)
        reload()
    }

    override fun onResume() {
        super.onResume()
        CallRecorderService.instance?.refresh()
        val problems = SetupState.problems(this)
        banner.visibility = if (problems.isEmpty()) View.GONE else View.VISIBLE
        banner.text = "⚠ Configuración pendiente: ${problems.joinToString(", ")}. Toca aquí para solucionarlo."
    }

    override fun onStop() {
        RecordingsDb.removeListener(listener)
        super.onStop()
    }

    private fun reload() {
        adapter.items = RecordingsDb.get(this).all()
        adapter.notifyDataSetChanged()
        empty.visibility = if (adapter.items.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val target = when (item.itemId) {
            R.id.menu_setup -> SetupActivity::class.java
            R.id.menu_mic -> MicCheckActivity::class.java
            R.id.menu_exclusions -> ExclusionsActivity::class.java
            R.id.menu_settings -> SettingsActivity::class.java
            else -> return super.onOptionsItemSelected(item)
        }
        startActivity(Intent(this, target))
        return true
    }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        var items: List<Recording> = emptyList()
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_recording, parent, false))

        override fun onBindViewHolder(h: Holder, position: Int) {
            val r = items[position]
            h.title.text = (if (r.kind == Kind.WHATSAPP) "💬 " else "📞 ") + r.displayName
            h.subtitle.text = "${Format.kind(r)} · ${Format.date(r.startedAt)} · ${Format.duration(r.durationMs)}"
            h.status.text = when {
                r.silent -> "Sin sonido"
                r.transcriptStatus == TranscriptStatus.DONE ->
                    r.transcript?.lineSequence()?.firstOrNull()?.substringAfter("] ")?.take(80) ?: "Transcrita"
                r.transcriptStatus == TranscriptStatus.RUNNING -> "Transcribiendo…"
                r.transcriptStatus == TranscriptStatus.PENDING -> "En cola para transcribir"
                r.transcriptStatus == TranscriptStatus.ERROR -> "Error al transcribir"
                else -> "Sin transcribir"
            }
            h.itemView.setOnClickListener {
                startActivity(Intent(this@MainActivity, RecordingActivity::class.java).putExtra(RecordingActivity.EXTRA_ID, r.id))
            }
        }
    }

    private class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.title)
        val subtitle: TextView = v.findViewById(R.id.subtitle)
        val status: TextView = v.findViewById(R.id.status)
    }
}
