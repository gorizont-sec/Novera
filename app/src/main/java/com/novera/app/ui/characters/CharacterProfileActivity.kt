package com.novera.app.ui.characters

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.safeId

/**
 * CHARACTER PROFILE — profil utama + versi penampilan per Volume.
 * Perbedaan Profil Utama vs Versi ditampilkan eksplisit (spesifikasi §Character Version).
 */
class CharacterProfileActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var chid = "k1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_character_profile)
        chid = intent.safeId("chid", "k1")
        val c = world.character(chid) ?: run { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnEdit).setOnClickListener {
            Ext.go(this, EditCharacterActivity::class.java, "chid" to c.id)
        }
        render(c)
    }

    private fun dip(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun render(c: com.novera.app.data.Character) {
        val box = findViewById<LinearLayout>(R.id.profileContent)
        box.removeAllViews()

        // hero — v0.9.37: foto karakter nyata bila ada, jika tidak inisial berwarna.
        val hero = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (c.portraitPath != null && java.io.File(c.portraitPath).exists()) {
            hero.addView(com.novera.app.util.CoverArt(this).apply {
                variant = c.portrait; title = c.name; imagePath = c.portraitPath
                contentDescription = getString(R.string.cd_avatar)
                setOnClickListener { Ext.go(this@CharacterProfileActivity, EditCharacterActivity::class.java, "chid" to c.id) }
            }, LinearLayout.LayoutParams(dip(92), dip(92)))
        } else {
            hero.addView(TextView(this).apply {
                text = Ext.initials(c.name)
                gravity = Gravity.CENTER; textSize = 24f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.gold_ink))
                val bgs = intArrayOf(R.drawable.bg_avatar_0, R.drawable.bg_avatar_1, R.drawable.bg_avatar_2,
                    R.drawable.bg_avatar_3, R.drawable.bg_avatar_4)
                setBackgroundResource(bgs[c.portrait % bgs.size])
            }, LinearLayout.LayoutParams(dip(92), dip(92)))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = c.name; textSize = 21f; setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD))
            setTextColor(getColor(R.color.text_primary))
        })
        col.addView(TextView(this).apply {
            text = if (c.alias.isNotBlank()) "Alias: ${c.alias}" else ""; textSize = 12f
            setTextColor(getColor(R.color.text_tertiary)); setPadding(0, dip(3), 0, 0)
        })
        col.addView(TextView(this).apply {
            text = c.role; textSize = 11f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.cyan))
            setBackgroundResource(R.drawable.bg_badge_demo)
            setPadding(dip(9), dip(3), dip(9), dip(3))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dip(8) })
        hero.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dip(14) })
        box.addView(hero)

        box.addView(label("PROFIL UTAMA — dipakai di seluruh Volume"))
        box.addView(infoCard(listOf(
            "Usia" to "${c.age} tahun" + if (c.origin != null) "" else "",
            "Asal" to c.origin.ifBlank { "—" },
            "Peran" to c.role,
            "Pekerjaan / Organisasi" to c.job.ifBlank { "—" },
            "Status" to c.status
        )))

        section(box, "Penampilan", c.appearance)
        section(box, "Kepribadian", c.personality)
        section(box, "Latar belakang", c.background)
        section(box, "Tujuan & motivasi", c.goals)
        section(box, "Kemampuan / keahlian", c.skills)

        // hubungan
        box.addView(label("HUBUNGAN DENGAN KARAKTER LAIN"))
        val relCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = getDrawable(R.drawable.bg_card); setPadding(dip(16), dip(14), dip(16), dip(14)) }
        if (c.relations.isEmpty()) relCard.addView(TextView(this).apply {
            text = "Belum ada relasi tercatat."; textSize = 13f; setTextColor(getColor(R.color.text_tertiary))
        }) else c.relations.forEach { (name, desc) ->
            relCard.addView(TextView(this).apply {
                text = name; textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(getColor(R.color.text_primary))
            })
            relCard.addView(TextView(this).apply {
                text = desc; textSize = 12.5f; setTextColor(getColor(R.color.text_secondary)); setPadding(0, 0, 0, dip(10))
            })
        }
        box.addView(relCard, marginLP())

        // versi penampilan
        box.addView(label("VERSI PENAMPILAN — berubah per Volume / periode"))
        if (c.versions.isEmpty()) {
            box.addView(infoCard(listOf("" to "Belum ada versi. Tambahkan versi untuk mencatat perubahan usia/penampilan per Volume.")))
        } else c.versions.forEach { v ->
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = getDrawable(R.drawable.bg_card); setPadding(dip(16), dip(14), dip(16), dip(14)) }
            card.addView(TextView(this).apply {
                text = v.label; textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.gold_text))
            })
            card.addView(TextView(this).apply {
                text = "Usia: ${v.age} tahun"; textSize = 12.5f; setTextColor(getColor(R.color.text_secondary)); setPadding(0, dip(4), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = v.appearance; textSize = 12.5f; setTextColor(getColor(R.color.text_secondary)); setPadding(0, dip(4), 0, 0)
            })
            if (v.notes.isNotBlank()) card.addView(TextView(this).apply {
                text = v.notes; textSize = 12f; setTextColor(getColor(R.color.text_tertiary)); setPadding(0, dip(4), 0, 0)
            })
            box.addView(card, marginLP())
        }
        val btnVer = TextView(this).apply {
            text = "+ Tambah versi penampilan"; minHeight = dip(44); gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_soft)
            setTextColor(getColor(R.color.text_primary)); textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setOnClickListener {
                Dialogs.formSheet(this@CharacterProfileActivity, "Tambah Versi Penampilan", listOf(
                    Triple("Label versi (cth. Volume 02)", "", false),
                    Triple("Usia", "", false),
                    Triple("Perubahan penampilan", "", true)
                )) { values ->
                    val id = "ver" + (c.versions.size + 1)
                    c.versions.add(com.novera.app.data.CharVersion(id,
                        values[0].ifBlank { "Versi ${c.versions.size + 1}" },
                        values[1].toIntOrNull() ?: c.age, values[2], ""))
                    Ext.toast(this@CharacterProfileActivity, "Versi penampilan ditambahkan")
                    render(c)
                }
            }
        }
        box.addView(btnVer, marginLP())

        if (c.notes.isNotBlank()) {
            box.addView(label("CATATAN PENULIS"))
            box.addView(infoCard(listOf("" to c.notes)))
        }
    }

    private fun section(box: LinearLayout, title: String, body: String) {
        box.addView(label(title.uppercase()))
        box.addView(infoCard(listOf("" to body.ifBlank { "— belum ditulis —" })))
    }

    private fun label(t: String): TextView = TextView(this).apply {
        text = t; textSize = 11f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(getColor(R.color.text_tertiary)); letterSpacing = 0.06f
        setPadding(dip(4), dip(18), 0, dip(6))
    }

    private fun infoCard(pairs: List<Pair<String, String>>): LinearLayout {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = getDrawable(R.drawable.bg_card); setPadding(dip(16), dip(14), dip(16), dip(14)) }
        pairs.forEach { (k, v) ->
            if (k.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = k; textSize = 12f; setTextColor(getColor(R.color.text_tertiary))
                })
            }
            card.addView(TextView(this).apply {
                text = v; textSize = 13f; setTextColor(getColor(R.color.text_secondary)); setLineSpacing(dip(2).toFloat(), 1f)
                setPadding(0, dip(2), 0, dip(4))
            })
        }
        return card
    }

    private fun marginLP(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dip(6) }
}
