package com.novera.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import com.novera.app.data.Flags
import com.novera.app.data.NovelStore
import com.novera.app.data.StatsHistoryStore
import com.novera.app.data.di.AppContainer
import com.novera.app.util.BackupPrefs
import com.novera.app.util.BackupScheduler
import com.novera.app.util.CrashReporter
import com.novera.app.util.LibraryFolder
import com.novera.app.util.MotionFx
import com.novera.app.util.MusicCover
import com.novera.app.util.MusicNet
import com.novera.app.util.MusicOverlay
import com.novera.app.util.MusicPlayer
import com.novera.app.util.MusicPrefs
import com.novera.app.util.MusicUserStore
import com.novera.app.util.RecapManager
import com.novera.app.util.UsageTracker

/**
 * Novera — Novel Writing Studio (Prototype UI Native Android).
 * Tema gelap adalah default identitas; tema terang mengikuti DayNight resources.
 */
class NoveraApp : Application() {

    /** M1: akses repository Room/DataStore tanpa membuka DB di main thread (semua lazy). */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer.create(this)
        CrashReporter.install(this)   // hanya build debug: simpan stack trace crash + tampilkan dialog 'Salin' saat dibuka lagi
        // M2: muat data novel dari Room sebelum layar pertama (tidak ada auto-seed demo).
        // v0.9.33: snapshot statistik harian + pelacak waktu aktif diikat SEBELUM store
        // novel start, supaya seed riwayat dari bab lama langsung masuk berkas nyata.
        StatsHistoryStore.bind(this)
        UsageTracker.bind(this)
        // v0.9.34 FIX BUG 4: RecapManager ikat di sini juga — sebelumnya TIDAK pernah
        // diikat sehingga saveFrequency() no-op diam-diam dan pilihan "Jadwal Recap
        // Otomatis" selalu kembali ke Tahunan (default) setelah dialog ditutup.
        RecapManager.bind(this)
        NovelStore.start(this)
        // v0.9.21: folder penyimpanan naskah (SAF) yang dipilih pengguna, untuk cadangan/impor ZIP.
        LibraryFolder.bind(this)
        // v0.9.35: pengaturan cadangan nyata + jadwal auto-backup (WorkManager)
        // disusun ulang setiap aplikasi hidup — pilihan pengguna langsung berlaku.
        BackupPrefs.bind(this)
        BackupScheduler.schedule(this)
        // v0.9.38: sapaan otomatis (hari spesial + kerinduan) jalan walau aplikasi tidak dibuka;
        // catat "terakhir dibuka" setiap activity start supaya notifikasi kerinduan akurat.
        com.novera.app.util.GreetingPrefs.noteAppOpen(this)
        com.novera.app.util.GreetingScheduler.ensure(this)
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) { com.novera.app.util.GreetingPrefs.noteAppOpen(applicationContext) }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        // M3: preferensi Music dari DataStore (persisten setelah force-stop).
        MusicPrefs.bind(this)
        MusicPlayer.bindContext(this) // engine playback: konteks untuk audio focus + toast error
        MusicCover.bindContext(this)  // cover art: konteks untuk cache disk
        MusicNet.bindContext(this)    // musik internet (r1.8): konteks untuk cache lirik LRCLIB
        // M5: playlist/favorit/riwayat Music disimpan di Room dan dipulihkan saat start.
        MusicUserStore.bind(this)
        // M5: cache artwork memakai anggaran byte; kurangi saat sistem menekan memori.
        registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= TRIM_MEMORY_RUNNING_LOW) {
                    MusicCover.trimMemory(level)
                    MusicNet.trimMemory(level)
                }
            }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            override fun onLowMemory() { MusicCover.trimMemory(TRIM_MEMORY_COMPLETE); MusicNet.trimMemory(TRIM_MEMORY_COMPLETE) }
        })
        // Bar dinamis global (r1.7): pil lirik kecil otomatis terpasang di semua layar
        registerActivityLifecycleCallbacks(MusicOverlay)
        // v0.9.12 M3 Expressive: jelly press + overscroll elastis + collapsing header
        // global (tidak menyentuh Dynamic Bar; reduced motion dihormati).
        registerActivityLifecycleCallbacks(MotionFx)
        val prefs = getSharedPreferences("novera", MODE_PRIVATE)
        Flags.theme = prefs.getString("theme", "dark") ?: "dark"
        applyTheme()
    }

    fun saveTheme(theme: String) {
        Flags.theme = theme
        getSharedPreferences("novera", MODE_PRIVATE).edit().putString("theme", theme).apply()
        applyTheme()
    }

    fun applyTheme() {
        AppCompatDelegate.setDefaultNightMode(when (Flags.theme) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "system" -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_YES
        })
    }
}
