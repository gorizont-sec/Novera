package com.novera.app.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R

/**
 * MotionFx (v0.9.12) — penginstal GLOBAL efek Material 3 Expressive "jelly":
 *
 * 1. JELLY        — semua view yang bisa diklik (tombol, kartu, baris daftar, item
 *                    bottom nav, FAB, chip) mendapat efek tekan kenyal + haptic via
 *                    Jelly.press (pil Dynamic Bar dikecualikan — lihat bawah).
 * 2. ELASTIC      — semua RecyclerView/NestedScrollView/ScrollView mendapat overscroll
 *                    elastis (stretch native di API 31+, bounce spring di bawahnya).
 * 3. COLLAPSE     — layar yang punya judul bar bernama `tvTitle` + container scroll
 *                    mendapat collapsing header halus.
 *
 * Mekanisme: Application.ActivityLifecycleCallbacks (didaftarkan di NoveraApp,
 * POLA SAMA dengan MusicOverlay untuk Dynamic Bar). Saat tiap Activity resumed,
 * pohon decorView dipindai SEKALI; tiap efek menandai view (tag ids.xml) sehingga
 * pemindaian berikutnya no-op — aman untuk resume berulang.
 *
 * Penjagaan penting:
 * - MusicDynamicBarView (Dynamic Bar) TIDAK DISENTUH sama sekali — fitur milik
 *   pengguna yang eksplisit "jangan dirusak"; pilnya punya animasi dua-fase sendiri.
 * - View dengan OnTouchListener kustom (mini player, cover Now Playing) tidak
 *   ditimpa selama memasang tag tag_fx_press di onCreate-nya masing-masing.
 * - Widget interaksi kompleks (SeekBar, EditText, switch, dsb.) otomatis dilewati.
 * - Reduced motion (skala durasi animasi sistem = 0): seluruh pemindaian dilewati.
 * - Bottom sheet (MusicSheets/MainActivity FAB) memanggil MotionFx.install(v)
 *   agar isinya ikut jelly tanpa menyentuh jendela dialog milik sistem.
 *
 * Performa: pemindaian O(jumlah view) sekali per resume — layar terbesar Novera
 * (~200 view) jauh di bawah 1 ms; efek runtime hanya scale/alpha/translation.
 */
object MotionFx : Application.ActivityLifecycleCallbacks {

    override fun onActivityResumed(activity: Activity) {
        val root = activity.window.decorView as? ViewGroup ?: return
        install(root)
    }

    /**
     * Pasang seluruh efek pada pohon view. Idempoten; juga dipakai BottomSheetDialog
     * (MusicSheets.show, MainActivity.fabMenu) untuk konten sheet.
     */
    fun install(root: View) {
        if (Jelly.reducedMotion(root.context)) return
        walk(root)

        // Collapsing header: judul tvTitle + container scroll terbesar di layar.
        if (root is ViewGroup) {
            val title = root.findViewById<TextView>(R.id.tvTitle)
            if (title != null && title.getTag(R.id.tag_fx_collapse) == null) {
                val scrolls = collectScrolls(root)
                if (scrolls.isNotEmpty()) CollapseHeader.bind(title, scrolls)
            }
        }
    }

    private fun walk(v: View) {
        when (v) {
            // Dynamic Bar milik pengguna — JANGAN disentuh (fitur eksplisit).
            is MusicDynamicBarView -> return
            is RecyclerView -> ElasticScroll.recyclerView(v)
            is NestedScrollView -> ElasticScroll.nested(v)
            is ScrollView -> ElasticScroll.classic(v)
            is HorizontalScrollView -> ElasticScroll.horizontal(v)
            else -> if (v.isClickable && v.isEnabled &&
                v.getTag(R.id.tag_fx_press) == null) {
                Jelly.press(v)
            }
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
    }

    private fun collectScrolls(root: View): List<View> {
        val out = ArrayList<View>(4)
        fun rec(v: View) {
            when (v) {
                is MusicDynamicBarView -> return
                is RecyclerView, is NestedScrollView, is ScrollView -> out.add(v)
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) rec(v.getChildAt(i))
        }
        rec(root)
        return out
    }

    // Callback lain tidak dipakai — pola sama dengan MusicOverlay.
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
