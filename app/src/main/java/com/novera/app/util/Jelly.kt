package com.novera.app.util

import android.animation.Animator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.SeekBar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.novera.app.R

/**
 * Jelly (v0.9.12) — efek tekan "jelly/kenyal" Material 3 Expressive untuk tombol
 * dan kartu Novera: saat ditekan mengecil halus (scale ~0.92), saat dilepas kembali
 * dengan spring (overshoot ~9%), plus morph sudut ke PIL untuk tombol utama dan
 * haptic ringan. 100% properti GPU (scaleX/scaleY + corner radius drawable).
 *
 * Aturan utama:
 * - TIDAK mengonsumsi sentuhan: OnTouchListener selalu `return false`, sehingga
 *   klik, long-click, ripple, dan state drawable berjalan seperti biasa.
 * - Idempoten: satu view hanya dipasang sekali (tag tag_fx_press).
 * - Widget interaksi kompleks TIDAK diberi efek (SeekBar, EditText, switch/checkbox,
 *   BottomNavigationView — anak item navnya boleh).
 * - Menghormati "kurangi gerakan": bila skala durasi animasi sistem = 0, semua
 *   efek ini menjadi no-op (nilainya langsung 1.0 / radius asli).
 *
 * Untuk view yang butuh OnTouchListener sendiri (mini player, cover Now Playing),
 * gunakan API terprogram [pressDown]/[pressUp] di dalam listener miliknya —
 * MotionFx tidak akan menimpanya selama tag tag_fx_press dipasang lebih dulu.
 */
object Jelly {

    /**
     * true bila pengguna mematikan animasi sistem (a11y "kurangi gerakan") ATAU
     * mengaktifkan "Kurangi gerakan" di Pengaturan → Opsi (v0.9.22).
     */
    fun reducedMotion(ctx: Context): Boolean {
        if (AppOptions.reduceMotion(ctx)) return true
        return try {
            Settings.Global.getFloat(
                ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (e: Exception) {
            false
        }
    }

    // ================= pemasangan otomatis (dipanggil MotionFx) =================

    /**
     * Pasang efek tekan jelly pada view biasa. Aman dipanggil berulang.
     * @param scale  skala saat ditekan (PRESS_SCALE / PRESS_SCALE_SOFT)
     * @param haptic getaran halus saat jari menyentuh
     */
    fun press(view: View, scale: Float = MotionCurves.PRESS_SCALE, haptic: Boolean = true) {
        if (view.getTag(R.id.tag_fx_press) == true) return
        if (skipComplex(view)) return
        view.setTag(R.id.tag_fx_press, true)
        val sc = if (insideBottomNav(view)) MotionCurves.PRESS_SCALE_SOFT else scale
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressDown(v, sc, haptic)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pressUp(v)
                    // v0.9.15: bersihkan sisa ripple/highlight setelah jari dilepas
                    // atau saat navigasi berpindah (ripple tidak tertinggal).
                    clearTouchState(v)
                }
            }
            false // TIDAK dikonsumsi — klik/long-click tetap normal
        }
        // Pulihkan skala bila view didaur ulang dalam keadaan tertekan.
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                v.scaleX = 1f; v.scaleY = 1f
            }
        })
    }

    /**
     * true bila view berada di dalam item BottomNavigationView.
     * Memakai penelusuran parent (bukan kelas internal Material) supaya bebas
     * lint RestrictedApi; kedalaman dibatasi agar murah dipanggil sekali per view.
     */
    private fun insideBottomNav(v: View): Boolean {
        var p: android.view.ViewParent? = v.parent
        var depth = 0
        while (p != null && depth < 4) {
            if (p is BottomNavigationView) return true
            p = p.parent
            depth++
        }
        return false
    }

    /** Widget yang TIDAK boleh diberi efek tekan (interaksi kompleks / internal). */
    private fun skipComplex(v: View): Boolean = when (v) {
        is SeekBar, is EditText,
        is android.widget.CompoundButton, // CheckBox/RadioButton/Switch/SwitchCompat/MaterialSwitch
        is BottomNavigationView, is com.novera.app.util.MusicDynamicBarView -> true
        is com.google.android.material.navigation.NavigationBarView -> true
        else -> false
    }

    /**
     * Lepas state tekan + hentikan ripple yang masih berjalan setelah navigasi.
     * Dijadwalkan singkat supaya klik tetap punya umpan balik, lalu UI bersih.
     */
    fun clearTouchState(view: View) {
        view.postDelayed({
            if (!view.isPressed) view.jumpDrawablesToCurrentState()
        }, 90L)
    }

    // ================= API terprogram untuk listener kustom =================

    /** Fase TEKAN (dipanggil dari ACTION_DOWN listener kustom Anda). */
    fun pressDown(view: View, scale: Float = MotionCurves.PRESS_SCALE, haptic: Boolean = true) {
        if (reducedMotion(view.context)) return
        if (haptic) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        oldAnim(view)?.cancel()
        view.animate().cancel()
        val d = view.resources.displayMetrics.density
        val a = ValueAnimator.ofFloat(1f, scale).setDuration(MotionCurves.DUR_PRESS_IN)
        a.addUpdateListener { an ->
            val s = an.animatedValue as Float
            // Squash ringan: sumbu Y sedikit lebih pendek -> terasa seperti jelly.
            view.scaleX = s
            view.scaleY = s * MotionCurves.PRESS_SQUASH
        }
        a.start()
        store(view, a)
        morphCorner(view, pillTarget(view, d), MotionCurves.DUR_PRESS_IN)
    }

    /** Fase LEPAS — spring kembali ke 1.0 dengan overshoot kenyal. */
    fun pressUp(view: View) {
        if (reducedMotion(view.context)) return
        oldAnim(view)?.cancel()
        view.animate().cancel()
        val fromX = view.scaleX
        val fromY = view.scaleY
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(MotionCurves.DUR_PRESS_OUT)
        a.addUpdateListener { an ->
            val t = an.animatedValue as Float
            val p = MotionCurves.spring(t, MotionCurves.DAMPING_PRESS)
            view.scaleX = fromX + (1f - fromX) * p
            view.scaleY = fromY + (1f - fromY) * p
        }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                view.scaleX = 1f; view.scaleY = 1f
            }
        })
        a.start()
        store(view, a)
        morphCorner(view, origCorner(view), MotionCurves.DUR_PRESS_OUT)
    }

    /** Pop kenyal saat item baru terpilih (tab bottom nav, chip aktif). */
    fun bounce(view: View) {
        if (reducedMotion(view.context)) return
        oldAnim(view)?.cancel()
        view.animate().cancel()
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(MotionCurves.DUR_PRESS_OUT)
        a.addUpdateListener { an ->
            val t = an.animatedValue as Float
            val p = MotionCurves.spring(t, MotionCurves.DAMPING_SLIDE)
            val s = 0.86f + (1f - 0.86f) * p
            view.scaleX = s; view.scaleY = s
        }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                view.scaleX = 1f; view.scaleY = 1f
            }
        })
        a.start()
        store(view, a)
    }

    /** Spring balik ke identitas (translationX/Y->0, scale->1) — untuk tarik-lepas & bounce. */
    fun springBack(view: View) {
        if (reducedMotion(view.context)) {
            view.translationY = 0f; view.translationX = 0f
            view.scaleX = 1f; view.scaleY = 1f
            return
        }
        oldAnim(view)?.cancel()
        view.animate().cancel()
        val fromY = view.translationY
        val fromX = view.translationX
        val fromS = view.scaleX
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(MotionCurves.DUR_ELASTIC)
        a.addUpdateListener { an ->
            val p = MotionCurves.spring(an.animatedValue as Float, MotionCurves.DAMPING_SLIDE)
            view.translationY = fromY * (1f - p)
            view.translationX = fromX * (1f - p)
            val s = fromS + (1f - fromS) * p
            view.scaleX = s; view.scaleY = s
        }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                view.translationY = 0f; view.translationX = 0f
                view.scaleX = 1f; view.scaleY = 1f
            }
        })
        a.start()
        store(view, a)
    }

    // ================= morph sudut (pill / rounded) =================

    /** Radius sudut saat ditekan: setengah tinggi view = bentuk PIL penuh. */
    private fun pillTarget(view: View, d: Float): Float {
        val h = view.height
        return if (h > 0) h / 2f else 26f * d
    }

    private fun morphCorner(view: View, targetRadius: Float, dur: Long) {
        val bg = view.background as? GradientDrawable ?: return
        val orig = origCorner(view)
        if (orig < 0f) return // bukan drawable sudut membulat yang bisa dimorph
        val from = bg.cornerRadius
        if (from == targetRadius) return
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(dur)
        a.addUpdateListener { an ->
            val t = an.animatedValue as Float
            val p = MotionCurves.spring(t, MotionCurves.DAMPING_SOFT)
            bg.cornerRadius = from + (targetRadius - from) * p
        }
        a.start()
        store(view, a)
    }

    /** Radius asli view (disimpan di tag saat pertama kali dikenai efek). */
    private fun origCorner(view: View): Float {
        val stored = view.getTag(R.id.tag_fx_radius)
        if (stored is Float) return stored
        val bg = view.background?.mutate() as? GradientDrawable ?: return -1f
        val r = bg.cornerRadius
        view.background = bg
        view.setTag(R.id.tag_fx_radius, r)
        return r
    }

    // ================= util animator =================

    private fun oldAnim(view: View): ValueAnimator? = view.getTag(R.id.tag_fx_anim) as? ValueAnimator

    private fun store(view: View, a: ValueAnimator) {
        view.setTag(R.id.tag_fx_anim, a)
    }
}
