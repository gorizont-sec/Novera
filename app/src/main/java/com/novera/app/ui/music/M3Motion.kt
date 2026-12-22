package com.novera.app.ui.music

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.app.ActivityOptionsCompat
import androidx.core.util.Pair
import androidx.recyclerview.widget.RecyclerView
import androidx.core.widget.NestedScrollView
import com.novera.app.R
import com.novera.app.data.MusicTrack
import com.novera.app.util.Jelly
import com.novera.app.util.MotionCurves

/**
 * M3Motion (v0.9.28) — util gerak kecil Material 3 Expressive untuk 5 layar shell
 * Music baru. Semua efek HANYA menyentuh properti GPU (scale/translation/alpha),
 * idempoten, dan menghormati "kurangi gerakan" (reducedMotion).
 *
 * Efek global besar (jelly, elastic overscroll, ripple cleanup) tetap ditangani
 * MotionFx/Jelly/ElasticScroll yang sudah ada sejak v0.9.12 — kelas ini hanya
 * melengkapi: collapsing header per-fragment, shimmer skeleton, fade-through,
 * pil slide spring, badge kualitas, dan pembuka Now Playing shared-element.
 */
object M3Motion {

    // ================= collapsing large top bar =================

    /**
     * Judul halaman besar menyusut (scale 1.0 -> 0.82) dan naik mengikuti offset
     * scroll. Aman dipanggil berulang (tag tag_fx_collapse mencegah dobel).
     */
    fun collapseHeader(title: TextView, scroll: View) {
        if (title.getTag(R.id.tag_fx_collapse) != null) return
        title.setTag(R.id.tag_fx_collapse, true)
        title.pivotX = 0f
        var acc = 0
        when (scroll) {
            is RecyclerView -> scroll.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    acc += dy
                    apply(title, acc)
                }
            })
            is NestedScrollView -> scroll.setOnScrollChangeListener { _, _, sy, _, _ ->
                apply(title, sy)
            }
            is android.widget.ScrollView -> scroll.setOnScrollChangeListener { _, _, sy, _, _ ->
                apply(title, sy)
            }
        }
    }

    private fun apply(title: TextView, offset: Int) {
        if (Jelly.reducedMotion(title.context)) return
        val d = title.resources.displayMetrics.density
        val p = (offset / (170f * d)).coerceIn(0f, 1f)
        title.scaleX = 1f - 0.18f * p
        title.scaleY = 1f - 0.18f * p
        title.translationY = -6f * d * p
        title.alpha = 1f - 0.25f * p
    }

    // ================= shimmer skeleton =================

    /**
     * Denyut alpha lembut pada semua anak [group] ber-tag shimmer — bentuk skeleton
     * sama dengan kartu asli sehingga tidak ada layout shift saat data masuk.
     */
    fun shimmer(group: View) {
        if (group.getTag(R.id.tag_fx_anim) != null) return
        val a = ValueAnimator.ofFloat(0.4f, 0.95f).setDuration(700)
        a.repeatMode = ValueAnimator.REVERSE
        a.repeatCount = ValueAnimator.INFINITE
        a.addUpdateListener { an ->
            pulse(group, an.animatedValue as Float)
        }
        a.start()
        group.setTag(R.id.tag_fx_anim, a)
    }

    /** Hentikan denyut shimmer + kembalikan alpha normal (dipanggil saat data siap). */
    fun stopShimmer(group: View) {
        (group.getTag(R.id.tag_fx_anim) as? ValueAnimator)?.cancel()
        group.setTag(R.id.tag_fx_anim, null)
        pulse(group, 1f)
    }

    private fun pulse(v: View, a: Float) {
        v.alpha = a
        if (v is ViewGroup) for (i in 0 until v.childCount) pulse(v.getChildAt(i), a)
    }

    // ================= transisi konten antar kategori =================

    /** Fade-through M3: pudar keluar -> tukar isi -> pudar masuk. Tanpa flash layar. */
    fun fadeThrough(container: View, swap: () -> Unit) {
        if (Jelly.reducedMotion(container.context)) {
            swap()
            return
        }
        container.animate().cancel()
        container.animate().alpha(0f).setDuration(110).withEndAction {
            swap()
            container.alpha = 0f
            container.animate().alpha(1f).setDuration(180).start()
        }.start()
    }

    /** Pil indikator meluncur elastis ke posisi X target (spring, GPU-friendly). */
    fun springSlideX(view: View, targetX: Float) {
        if (Jelly.reducedMotion(view.context)) {
            view.translationX = targetX
            return
        }
        (view.getTag(R.id.tag_fx_anim) as? ValueAnimator)?.cancel()
        val from = view.translationX
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(MotionCurves.DUR_ELASTIC)
        a.addUpdateListener { an ->
            val p = MotionCurves.spring(an.animatedValue as Float, MotionCurves.DAMPING_SLIDE)
            view.translationX = from + (targetX - from) * p
        }
        a.start()
        view.setTag(R.id.tag_fx_anim, a)
    }

    /** Pop kenyal saat tab/chip terpilih (dipanggil bersama haptic). */
    fun pop(view: View) {
        Jelly.bounce(view)
    }

    // ================= pembuka layar =================

    /**
     * Buka Now Playing dengan shared-element sampul ("np_cover") — artwork, judul,
     * dan kontrol bertransformasi mulus tanpa ghosting karena hanya SATU surface
     * artwork yang dirender selama animasi.
     */
    fun openNowPlaying(activity: Activity, art: View?) {
        val i = Intent(activity, MusicNowPlayingActivity::class.java)
        if (art == null || Jelly.reducedMotion(activity)) {
            activity.startActivity(i)
            return
        }
        val opts = ActivityOptionsCompat.makeSceneTransitionAnimation(
            activity, Pair.create(art, "np_cover"))
        activity.startActivity(i, opts.toBundle())
    }

    // ================= sapaan & label =================

    /** Sapaan berbasis waktu (pagi <11, siang <15, sore <19, malam sisanya). */
    fun greetingRes(hour: Int): Int = when (hour) {
        in 4..10 -> R.string.m3_home_morning
        in 11..14 -> R.string.m3_home_noon
        in 15..18 -> R.string.m3_home_afternoon
        else -> R.string.m3_home_evening
    }

    /** Badge kualitas audio jujur dari data file: ekstensi (FLAC/MP3/…) atau Full/Preview untuk internet. */
    fun qualityBadge(t: MusicTrack): String? {
        if (t.netProvider != null) {
            return if (t.netFull) "Full" else "Preview"
        }
        val src = t.path ?: t.streamUrl ?: return null
        val ext = src.substringAfterLast('.', "").uppercase()
        return if (ext.length in 3..4 && ext.all { it in 'A'..'Z' }) ext else null
    }

    /** Label perangkat output aktif (Speaker / Bluetooth / Headset kabel / USB) — data nyata AudioManager. */
    fun outputLabel(ctx: android.content.Context): String {
        val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as? AudioManager
            ?: return ctx.getString(R.string.m3_output_speaker)
        val devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        var bt = false; var wired = false; var usb = false
        for (d in devs) {
            when (d.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> bt = true
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> wired = true
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> usb = true
            }
        }
        return when {
            bt -> ctx.getString(R.string.m3_output_bt)
            wired -> ctx.getString(R.string.m3_output_headset)
            usb -> ctx.getString(R.string.m3_output_usb)
            else -> ctx.getString(R.string.m3_output_speaker)
        }
    }
}
