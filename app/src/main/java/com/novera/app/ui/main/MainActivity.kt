package com.novera.app.ui.main

import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout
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
import com.novera.app.ui.files.FileManagerActivity
import com.novera.app.ui.history.HistoryActivity
import com.novera.app.ui.notes.NoteEditActivity
import com.novera.app.ui.notes.NotesActivity
import com.novera.app.ui.settings.AboutActivity
import com.novera.app.ui.settings.PrivacyActivity
import com.novera.app.ui.stats.StatsActivity
import com.novera.app.ui.tools.BackupActivity
import com.novera.app.ui.tools.ImportExportActivity
import com.novera.app.ui.trash.TrashActivity
import com.novera.app.ui.series.CreateSeriesActivity
import com.novera.app.ui.series.CreateVolumeActivity
import com.novera.app.util.Ext
import com.novera.app.util.Jelly
import com.novera.app.util.MotionCurves
import com.novera.app.util.MotionFx
import com.novera.app.util.MusicPlayer
import com.novera.app.util.UpdateDownloads
import com.novera.app.util.UpdateNotifications

/**
 * MAIN — bottom navigation: Beranda, Library, Planning, Pengaturan + FAB "+".
 * FAB membuka pilihan kontekstual, bukan satu form campur aduk.
 * Catatan tablet: gunakan navigation rail (dokumentasi handoff, P2).
 */
class MainActivity : AppCompatActivity() {

    private var fabSheet: BottomSheetDialog? = null

    /** v0.9.18: sidebar (DrawerLayout). Pengaturan menempel di dasar drawer. */
    private lateinit var drawer: DrawerLayout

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
        drawer = findViewById(R.id.drawer)
        setupSidebar()
        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        nav.setOnItemSelectedListener { item ->
            // v0.9.18: Pengaturan TIDAK ada di bottom bar (pindah ke dasar sidebar).
            when (item.itemId) {
                R.id.nav_home -> showTab(TAB_HOME) { HomeFragment() }
                R.id.nav_library -> showTab(TAB_LIBRARY) { LibraryFragment() }
                R.id.nav_planning -> showTab(TAB_PLANNING) { PlanningFragment() }
            }
            // v0.9.12: pop kenyal pada item yang baru aktif (indikator pil M3 sudah
            // meluncur sendiri antar tab; ini menambah rasa jelly saat berpindah).
            nav.findViewById<View>(item.itemId)?.let { Jelly.bounce(it) }
            true
        }
        // Setelah Pengaturan dibuka dari sidebar, tab yang sama masih tampak terpilih.
        // Ketukan ulang pada tab itu harus tetap membawa pengguna kembali ke tab tersebut.
        nav.setOnItemReselectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> showTab(TAB_HOME) { HomeFragment() }
                R.id.nav_library -> showTab(TAB_LIBRARY) { LibraryFragment() }
                R.id.nav_planning -> showTab(TAB_PLANNING) { PlanningFragment() }
            }
        }
        showTab(TAB_HOME) { HomeFragment() }
        findViewById<ImageButton>(R.id.fab).setOnClickListener { fabMenu() }
        // Tombol kembali menutup sidebar lebih dulu, baru keluar layar.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawer.isDrawerOpen(GravityCompat.START)) {
                    drawer.closeDrawers()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        // v0.9.26: APK unduhan lama dihapus setelah update benar-benar terpasang,
        // agar tidak memenuhi memori. Notifikasi "Update tersedia" yang lama dibersihkan.
        UpdateDownloads.cleanupInstalled(this)
        UpdateNotifications.clearAvailable(this)
        requestNotificationPermission()
        // Menu "sudah diunduh, belum terpasang" tampil SEKALI; kalau tidak ada,
        // cek GitHub Releases seperti biasa (v0.9.9).
        val pendingShown = UpdateDialogs.promptPending(this) { dlg -> updateDialog = dlg }
        if (!pendingShown) UpdateDialogs.checkAndOffer(this) { dlg -> updateDialog = dlg }
    }

    /** Android 13+ butuh izin notifikasi untuk progres unduhan dan "Update tersedia". */
    private fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4100)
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

    // ======================= SIDEBAR (v0.9.18) =======================

    /** Dipanggil tombol ☰ di header tiap halaman utama. */
    fun openSidebar() {
        if (!::drawer.isInitialized) return
        drawer.openDrawer(GravityCompat.START)
    }

    private fun setupSidebar() {
        val user = NovelStore.user
        findViewById<TextView>(R.id.sideName).text = user.name
        Ext.setAvatar(findViewById(R.id.sideAvatar), user.name, 0)
        val series = NovelStore.visibleSeries()
        val words = runCatching { series.sumOf { NovelStore.wordsOf(it.id) } }.getOrDefault(0)
        findViewById<TextView>(R.id.sideSummary).text =
            getString(R.string.sidebar_summary, series.size, words)

        val list = findViewById<LinearLayout>(R.id.sideMenuList)
        list.removeAllViews()
        SidebarMenu.items().forEach { list.addView(sidebarRow(it)) }
        // Pengaturan: baris terpisah yang menempel di dasar drawer.
        findViewById<View>(R.id.rowSideSettings).setOnClickListener {
            drawer.closeDrawers()
            openSettingsTab()
        }
    }

    /** BukaPengaturan tanpa bottom bar: FAB ikut disembunyikan oleh [syncFab]. */
    private fun openSettingsTab() {
        showTab(TAB_SETTINGS) { SettingsFragment() }
        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        for (i in 0 until nav.menu.size()) nav.menu.getItem(i).isChecked = false
    }

    /** Satu baris sidebar: ikon gold, label, dan tanda "Segera hadir" bila belum ada layar. */
    private fun sidebarRow(item: SidebarMenu.Item): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpx(16), dpx(11), dpx(16), dpx(11))
            isClickable = item.enabled
            isFocusable = item.enabled
            alpha = if (item.enabled) 1f else 0.45f
            if (item.enabled) {
                val tv = android.util.TypedValue()
                if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) &&
                    tv.resourceId != 0
                ) {
                    foreground = ContextCompat.getDrawable(this@MainActivity, tv.resourceId)
                }
            }
        }
        row.addView(ImageView(this).apply {
            setImageResource(item.icon)
            setColorFilter(getColor(if (item.enabled) R.color.gold_text else R.color.text_tertiary))
            layoutParams = LinearLayout.LayoutParams(dpx(20), dpx(20))
            contentDescription = null
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = item.label
            textSize = 14.5f
            setTextColor(getColor(if (item.enabled) R.color.text_primary else R.color.text_tertiary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        if (!item.enabled) col.addView(TextView(this).apply {
            text = getString(R.string.sidebar_soon)
            textSize = 10.5f
            setTextColor(getColor(R.color.text_tertiary))
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dpx(14)
        })
        if (item.enabled) row.setOnClickListener {
            drawer.closeDrawers()
            openTarget(item.target)
        }
        return row
    }

    private fun openTarget(target: SidebarMenu.Target) {
        when (target) {
            SidebarMenu.Target.HOME -> selectBottomTab(R.id.nav_home)
            SidebarMenu.Target.LIBRARY -> selectBottomTab(R.id.nav_library)
            SidebarMenu.Target.PLANNING -> selectBottomTab(R.id.nav_planning)
            SidebarMenu.Target.FILES -> Ext.go(this, FileManagerActivity::class.java)
            SidebarMenu.Target.STATS -> Ext.go(this, StatsActivity::class.java)
            SidebarMenu.Target.NOTES -> Ext.go(this, NotesActivity::class.java)
            SidebarMenu.Target.BACKUP -> Ext.go(this, BackupActivity::class.java)
            SidebarMenu.Target.HISTORY -> Ext.go(this, HistoryActivity::class.java)
            SidebarMenu.Target.TRASH -> Ext.go(this, TrashActivity::class.java)
            SidebarMenu.Target.EXPORT -> Ext.go(this, ImportExportActivity::class.java)
            SidebarMenu.Target.PRIVACY -> Ext.go(this, PrivacyActivity::class.java)
            SidebarMenu.Target.ABOUT -> Ext.go(this, AboutActivity::class.java)
            SidebarMenu.Target.SOON -> Unit
        }
    }

    /** Pilih tab bottom bar; bila sudah aktif (mis. sehabis Pengaturan) tampilkan langsung. */
    private fun selectBottomTab(itemId: Int) {
        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        if (nav.selectedItemId != itemId) {
            nav.selectedItemId = itemId
            return
        }
        when (itemId) {
            R.id.nav_home -> showTab(TAB_HOME) { HomeFragment() }
            R.id.nav_library -> showTab(TAB_LIBRARY) { LibraryFragment() }
            R.id.nav_planning -> showTab(TAB_PLANNING) { PlanningFragment() }
        }
    }

    private fun dpx(v: Int): Int = (v * resources.displayMetrics.density).toInt()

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
