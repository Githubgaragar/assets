package es.grabadora.llamadas

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val s = Settings(this)

        fun switch(id: Int, value: Boolean, set: (Boolean) -> Unit) {
            val sw = findViewById<SwitchCompat>(id)
            sw.isChecked = value
            sw.setOnCheckedChangeListener { _, v -> set(v) }
        }
        switch(R.id.sw_phone, s.recordPhone) { s.recordPhone = it }
        switch(R.id.sw_whatsapp, s.recordWhatsapp) { s.recordWhatsapp = it }
        switch(R.id.sw_transcribe, s.autoTranscribe) { s.autoTranscribe = it }
        switch(R.id.sw_notification, s.showRecordingNotification) { s.showRecordingNotification = it }

        spinner(R.id.sp_source, Settings.AUDIO_SOURCES.map { it.second },
            Settings.AUDIO_SOURCES.indexOfFirst { it.first == s.audioSource }) { s.audioSource = Settings.AUDIO_SOURCES[it].first }
        spinner(R.id.sp_gain, Settings.GAINS.map { if (it == 1) "Sin amplificar" else "×$it" },
            Settings.GAINS.indexOf(s.gain)) { s.gain = Settings.GAINS[it] }
        spinner(R.id.sp_min, Settings.MIN_SECONDS.map { if (it == 0) "No descartar ninguna" else "$it segundos" },
            Settings.MIN_SECONDS.indexOf(s.minSeconds)) { s.minSeconds = Settings.MIN_SECONDS[it] }
    }

    private fun spinner(id: Int, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        val sp = findViewById<Spinner>(id)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        sp.setSelection(maxOf(0, selected))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = onSelect(pos)
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}
