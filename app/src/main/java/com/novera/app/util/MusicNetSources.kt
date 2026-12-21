package com.novera.app.util

import android.content.Context
import com.novera.app.R
import com.novera.app.data.MusicTrack

/**
 * v0.9.11: unduhan per SUMBER + KUALITAS (Repo Sumber) — jalur terpusat di luar
 * MusicNet.kt (berkas itu sudah besar) supaya sheet "Download Dari" punya satu
 * titik masuk yang mudah ditelusuri.
 *
 * - Audius          : jalur lama MusicNet.download (versi penuh resmi, MP3 +
 *                     tag ID3 sampul & lirik).
 * - Internet Archive: MusicArchive.download (FLAC/MP3 lagu penuh, tier dipilih).
 * - Wikimedia Commons (v0.9.27): MusicCommons.download (berkas asli OGG/FLAC/WAV/MP3,
 *                     apa adanya — tidak diubah formatnya).
 * - Apple/Deezer/MB : hanya preview/metadata resmi — tidak sah diunduh, tolak jujur.
 * - Radio Browser   : siaran langsung — tidak ada berkas untuk disimpan.
 */
object MusicNetSources {

    /** cb(ok, pesan) di thread utama; pesan selalu menyebut sumber & kualitas nyata. */
    fun downloadFromSource(ctx: Context, t: MusicTrack, sourceId: String, tier: String,
                           cb: (Boolean, String) -> Unit) {
        when (sourceId) {
            MusicRepo.SRC_AUDIUS -> MusicNet.download(ctx, t, cb)
            MusicRepo.SRC_ARCHIVE -> MusicArchive.download(
                ctx, t.title, t.netArtist, t.durationSec, tier, cb)
            MusicRepo.SRC_COMMON -> MusicCommons.download(ctx, t, tier, cb)
            else -> cb(false, ctx.applicationContext.getString(R.string.music_net_preview_only))
        }
    }
}
