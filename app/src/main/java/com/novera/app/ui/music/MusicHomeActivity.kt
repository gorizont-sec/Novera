package com.novera.app.ui.music

import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import com.novera.app.R
import com.novera.app.data.MusicFlags
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.Jelly
import com.novera.app.util.MusicAccess
import com.novera.app.util.MusicLogic
import com.novera.app.util.States

/**
 * MusicHomeActivity (v0.9.28) — SHELL Material 3 Expressive untuk Novera Music.
 * Pengganti gerbang pusat lama (grid "Akses Cepat" 7 kotak) dengan:
 *
 *  - Bottom Navigation 5 tab (Beranda / Koleksi / Repo / Telusuri / Setelan) dengan
 *    pil indikator gold yang MELUNCUR elastis antar tab (spring, GPU-friendly) + haptic.
 *  - Fragment keep-alive: show/hide, tidak pernah re-mount, jadi tidak ada flicker
 *    atau kehilangan posisi scroll saat berpindah tab.
 *  - Mini-player mengambang (M3MiniPlayer) di atas navigasi dengan gesture
 *    tap/swipe-up shared-element ke layar Sedang Memutar.
 *  - Gerbang izin/pindai/perpustakaan kosong (logika sama dengan MusicHub lama,
 *    dipindahkan apa adanya agar alur izin yang sudah diuji tidak berubah).
 *  - Tema: Dark Navy + Warm Gold (identitas tetap), opsi AMOLED Hitam Murni dari
 *    Setelan (Theme.Novera.MusicAmoled).
 *
 * Keadaan jujur: tanpa izin -> gerbang izin; pindai gagal -> tombol coba lagi;
 * perpustakaan kosong -> tombol pindai + demo.
 */
class MusicHomeActivity : AppCompatActivity() {

    private val RC_AUDIO = 4701
    private val uiHandler = Handler(Looper.getMainLooper())
    private val pendingRescan = Runnable {
        if (!isFinishing && MusicAccess.hasAccess(this)) autoScan(quiet = true)
    }

    // File musik baru/terhapus saat layar terbuka -> pindai ulang otomatis (debounce 700 ms)
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            uiHandler.removeCallbacks(pendingRescan)
            uiHandler.postDelayed(pendingRescan, 700)
        }
    }

    private val fragments = arrayOfNulls<Fragment>(5)
    private var activeTab = -1

    /** Tab awal (0..4) — mis. pintasan "Telusuri" dari layar lain memakai EXTRA_TAB. */
    private var startTab = 0
    private var tabWidth = 0f

    private lateinit var gateOverlay: FrameLayout
    private lateinit var gateBox: FrameLayout
    private lateinit var navWrap: FrameLayout
    private lateinit var navBar: LinearLayout
    private lateinit var pill: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // AMOLED Hitam Murni (Setelan) — sebelum setContentView agar seluruh shell
        // (activity + 5 fragment) ikut berlatar hitam pekat.
        val m3 = getSharedPreferences("music_m3", MODE_PRIVATE)
        setTheme(if (m3.getBoolean("m3_amoled", false)) R.style.Theme_Novera_MusicAmoled
        else R.style.Theme_Novera_MusicBase)
        setContentView(R.layout.activity_music_home)
        startTab = intent.getIntExtra(EXTRA_TAB, 0).coerceIn(0, 4)

        gateOverlay = findViewById(R.id.gateOverlay)
        gateBox = findViewById(R.id.gateBox)
        navWrap = findViewById(R.id.navWrap)
        navBar = findViewById(R.id.navBar)
        pill = findViewById(R.id.navPill)

        for (i in 0 until 5) {
            val tab = findViewById<View>(tabId(i))
            tab.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                showTab(i)
            }
        }
        // Ukuran pil = selebar satu tab (dikurangi margin) setelah layout siap.
        navBar.post {
            tabWidth = navBar.width / 5f
            val d = resources.displayMetrics.density
            val lp = pill.layoutParams as FrameLayout.LayoutParams
            lp.width = (tabWidth - 16f * d).toInt()
            lp.height = (56f * d).toInt()
            lp.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            lp.marginStart = (8f * d).toInt()
            pill.layoutParams = lp
            pill.translationX = 0f
        }
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(mediaObserver)
        uiHandler.removeCallbacks(pendingRescan)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        syncPermission()
        if (MusicFlags.permission == MusicFlags.Permission.GRANTED) {
            if (MusicFlags.scan == MusicFlags.Scan.IDLE) autoScan(quiet = false)
            else if (MusicFlags.scan == MusicFlags.Scan.DONE && !MusicAccess.isScanning) autoScan(quiet = true)
        }
        render()
    }

    // ================= tab switching (keep-alive show/hide) =================

    private fun showTab(idx: Int, force: Boolean = false) {
        if (!force && idx == activeTab) return
        val tx = supportFragmentManager.beginTransaction()
        fragments.getOrNull(activeTab)?.let { tx.hide(it) }
        val target = fragments.getOrNull(idx)
            ?: createTab(idx).also { fragments[idx] = it; tx.add(R.id.frameFragments, it) }
        tx.show(target)
        tx.commitNowAllowingStateLoss()
        activeTab = idx
        paintNav(idx)
        slidePill(idx)
        Jelly.bounce(findViewById(iconId(idx)))
    }

    private fun createTab(idx: Int): Fragment = when (idx) {
        0 -> M3BerandaFragment()
        1 -> M3KoleksiFragment()
        2 -> M3RepoFragment()
        3 -> M3TelusuriFragment()
        else -> M3SetelanFragment()
    }

    private fun tabId(i: Int) = when (i) {
        0 -> R.id.navTab0; 1 -> R.id.navTab1; 2 -> R.id.navTab2; 3 -> R.id.navTab3; else -> R.id.navTab4
    }

    private fun iconId(i: Int) = when (i) {
        0 -> R.id.navIcon0; 1 -> R.id.navIcon1; 2 -> R.id.navIcon2; 3 -> R.id.navIcon3; else -> R.id.navIcon4
    }

    private fun labelId(i: Int) = when (i) {
        0 -> R.id.navLabel0; 1 -> R.id.navLabel1; 2 -> R.id.navLabel2; 3 -> R.id.navLabel3; else -> R.id.navLabel4
    }

    private fun paintNav(active: Int) {
        for (i in 0 until 5) {
            val on = i == active
            findViewById<ImageView>(iconId(i)).setColorFilter(
                getColor(if (on) R.color.gold_text else R.color.text_secondary))
            findViewById<TextView>(labelId(i)).setTextColor(
                getColor(if (on) R.color.gold_text else R.color.text_secondary))
        }
    }

    private fun slidePill(idx: Int) {
        navBar.post { M3Motion.springSlideX(pill, tabWidth * idx) }
    }

    // ================= gerbang izin / pindai / konten (port MusicHub) =================

    private fun render() {
        val state = MusicLogic.hubState(MusicFlags.permission, MusicFlags.scan,
            MusicMockData.tracks.size, MusicFlags.demoFailScan)
        when (state) {
            MusicLogic.HubState.PERMISSION_GATE -> {
                gateOverlay.visibility = View.VISIBLE
                navWrap.visibility = View.GONE
                renderGate(gateBox)
            }
            MusicLogic.HubState.SCANNING -> {
                gateOverlay.visibility = View.VISIBLE
                navWrap.visibility = View.GONE
                States.show(gateBox, States.loading(this, getString(R.string.music_scan_loading)))
            }
            MusicLogic.HubState.SCAN_FAILED -> {
                gateOverlay.visibility = View.VISIBLE
                navWrap.visibility = View.GONE
                States.show(gateBox, States.error(this,
                    getString(R.string.music_scan_failed_title),
                    getString(R.string.music_scan_failed_body)) {
                    autoScan(quiet = false)
                })
            }
            MusicLogic.HubState.EMPTY_LIBRARY -> {
                gateOverlay.visibility = View.VISIBLE
                navWrap.visibility = View.GONE
                renderEmpty(gateBox)
            }
            MusicLogic.HubState.CONTENT -> {
                gateBox.removeAllViews()
                gateOverlay.visibility = View.GONE
                navWrap.visibility = View.VISIBLE
                if (activeTab == -1) showTab(startTab, force = true)
            }
        }
    }

    private fun renderGate(stateBox: ViewGroup) {
        stateBox.removeAllViews()
        val denied = MusicFlags.permission == MusicFlags.Permission.DENIED ||
            MusicFlags.permission == MusicFlags.Permission.PERMANENT
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }
        val ic = ImageView(this)
        ic.setImageResource(R.drawable.music_library)
        ic.setColorFilter(getColor(R.color.gold_text))
        ic.alpha = 0.9f
        box.addView(ic, LinearLayout.LayoutParams(dp(96), dp(96)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(TextView(this).apply {
            text = getString(if (denied) R.string.music_perm_denied_title else R.string.music_perm_title)
            textSize = 17f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
        box.addView(TextView(this).apply {
            text = getString(if (denied) R.string.music_perm_denied_body else R.string.music_perm_body)
            textSize = 13.5f; setTextColor(getColor(R.color.text_secondary)); gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        box.addView(Button(this, null, 0).apply {
            text = getString(if (denied) R.string.music_act_retry else R.string.music_act_allow_access)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_m3_pill_gold)
            setTextColor(getColor(R.color.gold_ink)); textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            minHeight = dp(46)
            includeFontPadding = false
            setOnClickListener { grantAndScan() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(20) })
        box.addView(Button(this, null, 0).apply {
            text = getString(if (denied) R.string.music_act_open_device_settings else R.string.music_act_later)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_m3_pill_soft)
            setTextColor(getColor(R.color.text_primary)); textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            minHeight = dp(46)
            includeFontPadding = false
            setOnClickListener {
                if (denied) MusicAccess.openAppSettings(this@MusicHomeActivity)
                else {
                    MusicFlags.permission = MusicFlags.Permission.DENIED
                    render()
                }
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(8) })
        box.addView(TextView(this).apply {
            text = getString(R.string.music_perm_note_honest)
            textSize = 11.5f; setTextColor(getColor(R.color.text_tertiary)); gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        stateBox.addView(box, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun renderEmpty(stateBox: ViewGroup) {
        stateBox.removeAllViews()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }
        val art = com.novera.app.util.MusicArt(this)
        art.variant = 1
        box.addView(art, LinearLayout.LayoutParams(dp(110), dp(110)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(TextView(this).apply {
            text = getString(R.string.music_empty_title)
            textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        box.addView(TextView(this).apply {
            text = getString(R.string.music_empty_body)
            textSize = 13f; setTextColor(getColor(R.color.text_secondary)); gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        box.addView(Button(this, null, 0).apply {
            text = getString(R.string.music_act_scan_again)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_m3_pill_gold)
            setTextColor(getColor(R.color.gold_ink)); textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            minHeight = dp(44)
            includeFontPadding = false
            setOnClickListener { rescan() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(18) })
        box.addView(Button(this, null, 0).apply {
            text = getString(R.string.music_set_pick_folder)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_m3_pill_soft)
            setTextColor(getColor(R.color.text_primary)); textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            minHeight = dp(44)
            includeFontPadding = false
            setOnClickListener { Ext.demoToast(this@MusicHomeActivity, getString(R.string.music_set_pick_folder_note)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(8) })
        stateBox.addView(box, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // ================= izin & pindai (port MusicHub — alur teruji) =================

    private fun rescan() {
        if (MusicFlags.permission != MusicFlags.Permission.GRANTED) {
            render()
            return
        }
        autoScan(quiet = false)
    }

    private fun grantAndScan() {
        ActivityCompat.requestPermissions(this, arrayOf(MusicAccess.requiredPermission()), RC_AUDIO)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != RC_AUDIO) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            MusicFlags.permission = MusicFlags.Permission.GRANTED
            autoScan(quiet = false)
        } else {
            MusicFlags.permission =
                if (ActivityCompat.shouldShowRequestPermissionRationale(this, MusicAccess.requiredPermission()))
                    MusicFlags.Permission.DENIED else MusicFlags.Permission.PERMANENT
        }
        render()
    }

    private fun syncPermission() {
        if (MusicAccess.hasAccess(this)) {
            MusicFlags.permission = MusicFlags.Permission.GRANTED
        } else if (MusicFlags.permission == MusicFlags.Permission.GRANTED && !MusicFlags.demoContent) {
            MusicFlags.permission = MusicFlags.Permission.NOT_REQUESTED
        }
    }

    private fun autoScan(quiet: Boolean) {
        if (!MusicAccess.hasAccess(this) || MusicAccess.isScanning) return
        if (quiet) {
            MusicAccess.scanAsync(this, updateFlags = false,
                onDone = { if (!isFinishing) render() },
                onFail = { if (!isFinishing) render() })
        } else {
            MusicAccess.scanAsync(this,
                onDone = { n ->
                    if (!isFinishing) {
                        Toast.makeText(this, getString(R.string.music_scan_done) + " · " +
                            MusicLogic.countLabel(n), Toast.LENGTH_SHORT).show()
                        render()
                    }
                },
                onFail = { if (!isFinishing) render() })
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** EXTRA_TAB = indeks tab: 0 Beranda, 1 Koleksi, 2 Repo, 3 Telusuri, 4 Setelan. */
        const val EXTRA_TAB = "tab"
        const val TAB_TELUSURI = 3
    }
}
