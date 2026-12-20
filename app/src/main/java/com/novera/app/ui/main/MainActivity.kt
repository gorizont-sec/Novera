package com.novera.app.ui.main

import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.data.NovelStore
import com.novera.app.data.Series
import com.novera.app.ui.music.MusicNowPlayingActivity
import com.novera.app.ui.notes.NoteEditActivity
import com.novera.app.ui.series.CreateSeriesActivity
import com.novera.app.ui.series.CreateVolumeActivity
import com.novera.app.util.Ext
import com.novera.app.util.Jelly
import com.novera.app.util.MotionCurves
import com.novera.app.util.MotionFx
import com.novera.app.util.MusicPlayer

/**
 * MAIN — bottom navigation: Beranda, Library, Planning, Pengaturan + FAB "+".
 * FAB membuka pilihan kontekstual, bukan satu form campur aduk.
 * Catatan tablet: gunakan navigation rail (dokumentasi handoff, P2).
 */
class MainActivity : AppCompatActivity() {

    private var fabSheet: BottomSheetDialog? = null

    /**
     * v0.9.15: tab utama disimpan (keep-alive) — perpindahan tab memakai show/hide,
     * bukan replace, sehingga state scroll/filter/loading Library tidak di-reset dan
     * tidak ada flicker "Memuat data…".
     */
    private val tabFragments = HashMap<String, Fragment>()
    private var currentTab: String? = null

    // Pembaruan otomatis (v0.9.9): dialog "Update Tersedia" ditutup saat layar dihancurkan
    private var updateDialog: androidx.appcompat.app.AlertDialog? = null

    // ===== Integrasi Music: mini player (GONE saat idle; tidak menutupi FAB/nav) =====
    private val musicListener = { if (!isFinishing) renderMini() }

    override fun onResume() {
        super.onResume()
        MusicPlayer.addListener(musicListener)
        renderMini()
    }

    override fun onPause() {
        MusicPlayer.removeListener(musicListener)
        super.onPause()
    }

    private fun renderMini() {
        val mini = findViewById<android.widget.LinearLayout?>(R.id.musicMini) ?: return
        val cur = MusicPlayer.current
        if (cur == null) {
            mini.visibility = View.GONE
            return
        }
        mini.visibility = View.VISIBLE
        val miniArt = mini.findViewById<com.novera.app.util.MusicArt>(R.id.musicMiniArt)
        miniArt.variant = cur.id.hashCode() % 4
        com.novera.app.util.MusicCover.bind(miniArt, cur)
        mini.findViewById<android.widget.TextView>(R.id.musicMiniTitle).text = cur.title
        mini.findViewById<android.widget.TextView>(R.id.musicMiniArtist).text =
            MusicMockData.artist(cur.artistId)?.name ?: getString(com.novera.app.R.string.music_unknown_artist)
        val toggle = mini.findViewById<android.widget.ImageButton>(R.id.musicMiniToggle)
        toggle.setImageResource(if (MusicPlayer.playing) com.novera.app.R.drawable.music_pause else com.novera.app.R.drawable.music_play)
        toggle.contentDescription = getString(if (MusicPlayer.playing) com.novera.app.R.string.music_cd_pause else com.novera.app.R.string.music_cd_play)
        toggle.setOnClickListener { MusicPlayer.toggle() }
        mini.findViewById<android.widget.ImageButton>(R.id.musicMiniClose).setOnClickListener { MusicPlayer.clearSession() }
        mini.setOnClickListener { openNowPlaying() }
    }

    /**
     * v0.9.12 M3 Expressive: mini player -> Now Playing.
     * - Ketuk  : buka dengan SHARED ELEMENT — sampul mini "terbang" membesar ke
     *            sampul besar Now Playing (transitionName "np_cover" di kedua layout).
     * - Geser atas: buka juga (jelly swipe-up, jarak >= 60dp, haptic saat lewat ambang).
     * Listener sentuh ini milik sendiri; MotionFx tidak menimpanya karena tag
     * tag_fx_press dipasang di setupMusicMini (dipanggil sebelum resume).
     */
    private fun setupMusicMini() {
        val mini = findViewById<LinearLayout>(R.id.musicMini) ?: return
        mini.setTag(R.id.tag_fx_press, true)
        var downY = 0f
        var swiping = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        val openDist = 60 * resources.displayMetrics.density
        mini.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.y; swiping = false
                    Jelly.pressDown(v, MotionCurves.PRESS_SCALE_SOFT, true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.y - downY
                    if (!swiping && dy < -slop) swiping = true
                    if (swiping && dy < -openDist) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                        swiping = false   // hanya sekali per gestur
                        Jelly.pressUp(v)
                        openNowPlaying()
                        return@setOnTouchListener true
                    }
                    false
                }
                MotionEvent.ACTION_UP -> {
                    Jelly.pressUp(v)
                    if (!swiping) v.performClick()   // ketuk = klik normal (buka Now Playing)
                    swiping = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    Jelly.pressUp(v)
                    swiping = false
                    true
                }
                else -> false
            }
        }
    }

    /** Buka Now Playing dengan transisi shared element sampul (aman di semua API). */
    private fun openNowPlaying() {
        val intent = android.content.Intent(this, MusicNowPlayingActivity::class.java)
        val art = findViewById<com.novera.app.util.MusicArt>(R.id.musicMiniArt)
        try {
            val opts = ActivityOptionsCompat
                .makeSceneTransitionAnimation(this, art, "np_cover").toBundle()
            startActivity(intent, opts)
        } catch (e: Exception) {
            startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupMusicMini()
        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        nav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> showTab(TAB_HOME) { HomeFragment() }
                R.id.nav_library -> showTab(TAB_LIBRARY) { LibraryFragment() }
                R.id.nav_planning -> showTab(TAB_PLANNING) { PlanningFragment() }
                R.id.nav_settings -> showTab(TAB_SETTINGS) { SettingsFragment() }
            }
            // v0.9.12: pop kenyal pada item yang baru aktif (indikator pil M3 sudah
            // meluncur sendiri antar tab; ini menambah rasa jelly saat berpindah).
            nav.findViewById<View>(item.itemId)?.let { Jelly.bounce(it) }
            true
        }
        showTab(TAB_HOME) { HomeFragment() }
        findViewById<ImageButton>(R.id.fab).setOnClickListener { fabMenu() }
        // Pembaruan otomatis (v0.9.9): cek GitHub Releases di background; bila ada versi
        // lebih baru, tampilkan dialog "Update Tersedia" (versi Saat ini → Baru, Unduh).
        UpdateDialogs.checkAndOffer(this) { dlg -> updateDialog = dlg }
    }

    override fun onDestroy() {
        updateDialog?.dismiss()
        updateDialog = null
        fabSheet?.dismiss()      // jangan membocorkan window dialog saat activity dihancurkan
        fabSheet = null
        super.onDestroy()
    }

    /**
     * Tampilkan tab dengan keep-alive: fragment lama di-HIDE (view tetap hidup),
     * fragment baru di-SHOW. Transisi hanya alpha + geser 2% (GPU-friendly).
     */
    private fun showTab(tag: String, factory: () -> Fragment) {
        val fm = supportFragmentManager
        if (fm.isStateSaved) return
        if (currentTab == tag) { syncFab(tag); return }
        var frag = fm.findFragmentByTag(tag) ?: tabFragments[tag]
        val ft = fm.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(R.anim.novera_fragment_in, R.anim.novera_fragment_out)
        if (frag == null) {
            frag = factory()
            tabFragments[tag] = frag
            ft.add(R.id.container, frag, tag)
        } else {
            ft.show(frag)
        }
        // Sembunyikan semua fragment lain (termasuk yang dipulihkan setelah rotasi).
        for (f in fm.fragments) if (f !== frag && !f.isHidden) ft.hide(f)
        currentTab = tag
        ft.commit()
        syncFab(tag)
    }

    /**
     * FAB "+" disembunyikan di tab Pengaturan dengan scale + fade exit yang halus,
     * jadi baris Privasi/Tentang/Keluar akun tidak tertimpa. Tab lain memunculkannya
     * kembali dengan animasi yang sama.
     */
    private fun syncFab(tag: String) {
        val fab = findViewById<View>(R.id.fab) ?: return
        val show = tag != TAB_SETTINGS
        val visible = fab.visibility == View.VISIBLE
        if (show == visible) return
        fab.animate().cancel()
        if (Jelly.reducedMotion(this)) {
            fab.visibility = if (show) View.VISIBLE else View.GONE
            fab.alpha = 1f; fab.scaleX = 1f; fab.scaleY = 1f
            return
        }
        if (show) {
            fab.visibility = View.VISIBLE
            fab.alpha = 0f
            fab.scaleX = 0.6f
            fab.scaleY = 0.6f
            fab.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220L).start()
        } else {
            fab.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(160L)
                .withEndAction { fab.visibility = View.GONE }.start()
        }
    }

    fun switchTab(itemId: Int) {
        findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = itemId
    }

    private companion object {
        const val TAB_HOME = "tab_home"
        const val TAB_LIBRARY = "tab_library"
        const val TAB_PLANNING = "tab_planning"
        const val TAB_SETTINGS = "tab_settings"
    }

    /**
     * Menu FAB: Buat Novel/Series, Buat Catatan (form catatan baru), Buat Volume (hanya bila ada Series; membawa ID Series nyata).
     * Sheet tidak boleh tampil kosong: pegangan (handle) punya ukuran tetap di XML; jangan ganti dengan View polos tanpa LayoutParams.
     * Setiap sheet hanya boleh memicu satu navigasi, dan ketukan ganda pada FAB tidak membuka dua sheet.
     */
    private fun fabMenu() {
        if (fabSheet?.isShowing == true) return
        val series = NovelStore.visibleSeries()
        val items = FabMenuLogic.items(series.size)
        val target = FabMenuLogic.volumeTarget(series.map { it.id })

        val sheet = BottomSheetDialog(this)
        val v = layoutInflater.inflate(R.layout.sheet_fab_menu, null, false)
        var handled = false
        fun act(action: () -> Unit) {
            if (handled) return
            handled = true
            sheet.dismiss()
            action()
        }

        v.findViewById<View>(R.id.rowFabSeries).setOnClickListener {
            act { Ext.go(this, CreateSeriesActivity::class.java) }
        }
        v.findViewById<View>(R.id.rowFabNote).setOnClickListener {
            act { Ext.go(this, NoteEditActivity::class.java) }      // tanpa extra 'nid' = catatan baru
        }

        val rowVolume = v.findViewById<View>(R.id.rowFabVolume)
        if (FabMenuLogic.Item.CREATE_VOLUME !in items) {
            rowVolume.visibility = View.GONE
        } else {
            val sub = v.findViewById<TextView>(R.id.tvFabVolumeSub)
            when (target) {
                is FabMenuLogic.VolumeTarget.Direct -> {
                    val title = series.first { it.id == target.seriesId }.title
                    sub.text = getString(R.string.fab_volume_sub_direct, title)
                    rowVolume.setOnClickListener {
                        act { Ext.go(this, CreateVolumeActivity::class.java, "sid" to target.seriesId) }
                    }
                }
                is FabMenuLogic.VolumeTarget.Choose -> {
                    sub.text = getString(R.string.fab_volume_sub_choose)
                    rowVolume.setOnClickListener { act { chooseSeriesForVolume(series) } }
                }
                is FabMenuLogic.VolumeTarget.None -> rowVolume.visibility = View.GONE
            }
        }

        sheet.setContentView(v)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        MotionFx.install(v)          // v0.9.12: isi sheet ikut jelly (baris FAB, tombol)
        keepClearOfSystemBars(v)
        fabSheet = sheet
        sheet.setOnDismissListener { if (fabSheet === sheet) fabSheet = null }
        sheet.show()
    }

    /** Beberapa Series: pengguna memilih Series dulu; ID yang dibawa selalu milik Series terpilih. */
    private fun chooseSeriesForVolume(series: List<Series>) {
        val names = series.map { it.title }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.fab_pick_series_title)
            .setItems(names) { _, which ->
                Ext.go(this, CreateVolumeActivity::class.java, "sid" to series[which].id)
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    /** Sheet edge-to-edge: pastikan baris terakhir tidak tertutup bar navigasi sistem (gestur maupun 3 tombol). */
    private fun keepClearOfSystemBars(root: View) {
        val base = root.paddingBottom
        val extra = (12 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, maxOf(base, bottom + extra))
            insets
        }
    }
}
