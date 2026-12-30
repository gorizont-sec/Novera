package com.novera.app.ui.characters

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.util.Ext
import com.novera.app.util.safeIdOrNull
import com.novera.app.util.safeId

/** EDIT CHARACTER — form terstruktur per bagian (spesifikasi §Q); profil dasar dipakai lintas Volume. */
class EditCharacterActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var chid: String? = null
    private var sid = "s1"
    /** v0.9.37: jalur foto karakter yang dipilih (null = inisial berwarna). */
    private var pendingPortrait: String? = null
    private lateinit var picker: com.novera.app.util.CoverImagePicker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_character)
        chid = intent.safeIdOrNull("chid")
        sid = intent.safeId("sid", "s1")

        val spRole = findViewById<Spinner>(R.id.spRole)
        val spStatus = findViewById<Spinner>(R.id.spStatus)
        spRole.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.char_roles))
        spStatus.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.char_status))

        chid?.let { id ->
            world.character(id)?.let { c ->
                findViewById<EditText>(R.id.etName).setText(c.name)
                findViewById<EditText>(R.id.etAlias).setText(c.alias)
                findViewById<EditText>(R.id.etAge).setText(c.age.toString())
                findViewById<EditText>(R.id.etOrigin).setText(c.origin)
                findViewById<EditText>(R.id.etJob).setText(c.job)
                findViewById<EditText>(R.id.etAppearance).setText(c.appearance)
                findViewById<EditText>(R.id.etPersonality).setText(c.personality)
                findViewById<EditText>(R.id.etBackground).setText(c.background)
                findViewById<EditText>(R.id.etGoals).setText(c.goals)
                findViewById<EditText>(R.id.etSkills).setText(c.skills)
                findViewById<EditText>(R.id.etNotes).setText(c.notes)
                val roles = resources.getStringArray(R.array.char_roles)
                val sts = resources.getStringArray(R.array.char_status)
                roles.indexOfFirst { it.equals(c.role, true) }.takeIf { it >= 0 }?.let { spRole.setSelection(it) }
                sts.indexOfFirst { it.equals(c.status, true) }.takeIf { it >= 0 }?.let { spStatus.setSelection(it) }
                pendingPortrait = c.portraitPath
            }
        }

        // v0.9.37: foto karakter BENAR-BENAR bekerja — Photo Picker -> filesDir/covers -> pratinjau
        // langsung -> tersimpan di portraitPath (dan ikut ke cadangan ZIP).
        val portrait = findViewById<com.novera.app.util.CoverArt>(R.id.portraitPreview)
        val tvHint = findViewById<android.widget.TextView>(R.id.tvPortraitHint)
        val btnPortrait = findViewById<android.widget.Button>(R.id.btnPortrait)
        picker = com.novera.app.util.CoverImagePicker(this, "portrait") { path ->
            pendingPortrait = path
            portrait.imagePath = path; portrait.invalidate()
            refreshPortraitUi(portrait, tvHint, btnPortrait)
        }
        picker.restore(pendingPortrait)
        portrait.imagePath = pendingPortrait
        refreshPortraitUi(portrait, tvHint, btnPortrait)
        btnPortrait.setOnClickListener {
            if (pendingPortrait == null) { picker.pick(); return@setOnClickListener }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.portrait_pick_title)
                .setItems(arrayOf(getString(R.string.cover_pick_change), getString(R.string.cover_pick_remove))) { _, which ->
                    if (which == 0) picker.pick() else {
                        picker.clear(); pendingPortrait = null
                        portrait.imagePath = null; portrait.invalidate()
                        refreshPortraitUi(portrait, tvHint, btnPortrait)
                    }
                }
                .setNegativeButton(R.string.btn_batal, null)
                .show()
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSubmit).setOnClickListener {
            val name = findViewById<EditText>(R.id.etName).text.toString().trim()
            if (name.isEmpty()) {
                Ext.toast(this, "Nama karakter wajib diisi")
                return@setOnClickListener
            }
            if (chid == null) {
                world.createCharacter(
                    seriesId = sid, name = name,
                    alias = findViewById<EditText>(R.id.etAlias).text.toString().trim(),
                    role = spRole.selectedItem.toString(),
                    status = spStatus.selectedItem.toString().lowercase(),
                    age = findViewById<EditText>(R.id.etAge).text.toString().toIntOrNull() ?: 0,
                    origin = findViewById<EditText>(R.id.etOrigin).text.toString().trim(),
                    job = findViewById<EditText>(R.id.etJob).text.toString().trim(),
                    appearance = findViewById<EditText>(R.id.etAppearance).text.toString().trim(),
                    personality = findViewById<EditText>(R.id.etPersonality).text.toString().trim(),
                    background = findViewById<EditText>(R.id.etBackground).text.toString().trim(),
                    goals = findViewById<EditText>(R.id.etGoals).text.toString().trim(),
                    skills = findViewById<EditText>(R.id.etSkills).text.toString().trim(),
                    notes = findViewById<EditText>(R.id.etNotes).text.toString().trim(),
                    portrait = world.characters.size % 5,
                    portraitImagePath = pendingPortrait
                )
                Ext.toast(this, "Karakter dibuat")
            } else {
                world.character(chid!!)?.let { c ->
                    c.name = name
                    c.alias = findViewById<EditText>(R.id.etAlias).text.toString().trim()
                    c.role = spRole.selectedItem.toString()
                    c.status = spStatus.selectedItem.toString().lowercase()
                    c.age = findViewById<EditText>(R.id.etAge).text.toString().toIntOrNull() ?: c.age
                    c.origin = findViewById<EditText>(R.id.etOrigin).text.toString().trim()
                    c.job = findViewById<EditText>(R.id.etJob).text.toString().trim()
                    c.appearance = findViewById<EditText>(R.id.etAppearance).text.toString().trim()
                    c.personality = findViewById<EditText>(R.id.etPersonality).text.toString().trim()
                    c.background = findViewById<EditText>(R.id.etBackground).text.toString().trim()
                    c.goals = findViewById<EditText>(R.id.etGoals).text.toString().trim()
                    c.skills = findViewById<EditText>(R.id.etSkills).text.toString().trim()
                    c.notes = findViewById<EditText>(R.id.etNotes).text.toString().trim()
                    c.portraitPath = pendingPortrait
                    world.update(c)
                }
                Ext.toast(this, "Profil karakter diperbarui")
            }
            finish()
        }
    }

    private fun refreshPortraitUi(portrait: com.novera.app.util.CoverArt, tvHint: android.widget.TextView, btn: android.widget.Button) {
        val hasPhoto = pendingPortrait != null
        tvHint.text = getString(if (hasPhoto) R.string.portrait_set_hint else R.string.portrait_none_hint)
        btn.text = getString(if (hasPhoto) R.string.cover_pick_change else R.string.portrait_pick)
        portrait.title = findViewById<EditText>(R.id.etName).text.toString()
        portrait.invalidate()
    }
}
