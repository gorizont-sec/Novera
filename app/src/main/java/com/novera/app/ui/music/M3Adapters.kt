package com.novera.app.ui.music

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicAlbum
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicTrack
import com.novera.app.util.Ext
import com.novera.app.util.MusicCover
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicNet
import com.novera.app.util.MusicPlaylists
import com.novera.app.util.MusicRepo

/**
 * M3Adapters (v0.9.28, v0.9.32) — adapter Material 3 Expressive untuk 5 layar shell
 * Music: baris lagu (dengan badge kualitas jujur), kartu sampul (carousel & grid),
 * artis (baris + lingkaran), baris serbaguna, hasil pencarian lokal, ekstensi Repo,
 * halaman Hot Songs berpindai (PagerSnapHelper), dan kartu playlist pilihan.
 *
 * Semua adapter tampilan murni (tanpa state global) dan memakai MusicArt/MusicCover
 * yang sudah menangani sampul lokal & internet.
 */
object M3Rows {

    /** Subjudul baris lagu: artis · album (lokal) atau artis · sumber (internet). */
    fun trackSubtitle(t: MusicTrack, ctx: Context): String {
        val artist = t.netArtist
            ?: MusicMockData.artist(t.artistId)?.name
            ?: ctx.getString(R.string.music_unknown_artist)
        val source = t.netProvider
            ?: t.albumId?.let { MusicMockData.album(it)?.name }
        return if (source != null) "$artist · $source" else artist
    }

    /** Ikat satu baris lagu (layout item_m3_track_row) — dipakai banyak adapter. */
    fun bindTrackRow(row: View, t: MusicTrack,
                     onOpen: (MusicTrack) -> Unit,
                     onMore: ((MusicTrack) -> Unit)?) {
        val ctx = row.context
        val art = row.findViewById<com.novera.app.util.MusicArt>(R.id.trackArt)
        art.variant = t.id.hashCode() % 4
        MusicCover.bind(art, t)
        row.findViewById<TextView>(R.id.trackTitle).text = t.title
        row.findViewById<TextView>(R.id.trackMeta).text = trackSubtitle(t, ctx)
        val badge = row.findViewById<TextView>(R.id.trackBadge)
        val q = M3Motion.qualityBadge(t)
        if (q != null) {
            badge.text = q
            badge.visibility = View.VISIBLE
        } else {
            badge.visibility = View.GONE
        }
        row.findViewById<TextView>(R.id.trackDur).text = MusicLogic.durationLabel(t.durationSec)
        row.findViewById<ImageView>(R.id.trackFav).visibility =
            if (t.favorite) View.VISIBLE else View.GONE
        val more = row.findViewById<View>(R.id.trackMore)
        if (onMore != null) {
            more.visibility = View.VISIBLE
            more.setOnClickListener { onMore?.invoke(t) }
        } else {
            more.visibility = View.GONE
        }
        row.setOnClickListener { onOpen(t) }
    }
}

// ================= baris lagu polos =================

class M3TrackAdapter(
    private val items: List<MusicTrack>,
    private val onOpen: (MusicTrack) -> Unit,
    private val onMore: ((MusicTrack) -> Unit)? = null
) : RecyclerView.Adapter<M3TrackAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_track_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        M3Rows.bindTrackRow(h.itemView, items[position], onOpen, onMore)
    }
}

// ================= daftar lagu + header seksi (folder/huruf) =================

/** Baris campuran daftar lagu: header seksi ATAU lagu. */
sealed class SongRow {
    data class Header(val text: String) : SongRow()
    data class Song(val t: MusicTrack) : SongRow()
}

class M3SongListAdapter(
    private val rows: List<SongRow>,
    private val onOpen: (MusicTrack) -> Unit,
    private val onMore: ((MusicTrack) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int): Int =
        if (rows[position] is SongRow.Header) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 0)
            HeaderVH(inf.inflate(R.layout.item_m3_section_header, parent, false))
        else SongVH(inf.inflate(R.layout.item_m3_track_row, parent, false))
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
        when (val r = rows[position]) {
            is SongRow.Header -> (h as HeaderVH).label.text = r.text
            is SongRow.Song -> M3Rows.bindTrackRow(h.itemView, r.t, onOpen, onMore)
        }
    }

    class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        val label: TextView = v.findViewById(R.id.sectionHeader)
    }

    class SongVH(v: View) : RecyclerView.ViewHolder(v)
}

// ================= kartu sampul (carousel & grid) =================

/**
 * Kartu sampul lagu. coverWidth/coverHeight dalam dp; -1 berarti MATCH_PARENT
 * (mode grid span dua dengan tinggi kartu 160dp ala grid album).
 */
open class M3CoverAdapter(
    private val items: List<MusicTrack>,
    private val onOpen: (MusicTrack) -> Unit,
    private val onMore: ((MusicTrack) -> Unit)? = null
) : RecyclerView.Adapter<M3CoverAdapter.VH>() {

    var coverWidth: Int = 128
    var coverHeight: Int = 128

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val root: View = v
        val card: View = v.findViewById(R.id.coverCardCard)
        val art: com.novera.app.util.MusicArt = v.findViewById(R.id.coverArt)
        val title: TextView = v.findViewById(R.id.coverTitle)
        val sub: TextView = v.findViewById(R.id.coverSub)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_m3_cover_card, parent, false)
        val ctx = parent.context
        fun dp(x: Int) = (x * ctx.resources.displayMetrics.density).toInt()
        v.layoutParams = RecyclerView.LayoutParams(
            if (coverWidth == -1) ViewGroup.LayoutParams.MATCH_PARENT else dp(coverWidth),
            ViewGroup.LayoutParams.WRAP_CONTENT)
        val card = v.findViewById<View>(R.id.coverCardCard)
        card.layoutParams = LinearLayoutParamsHelper.linear(
            if (coverWidth == -1) ViewGroup.LayoutParams.MATCH_PARENT else dp(coverWidth),
            if (coverHeight == -1) dp(160) else dp(coverHeight))
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val t = items[position]
        h.art.variant = t.id.hashCode() % 4
        MusicCover.bind(h.art, t)
        h.title.text = t.title
        h.sub.text = M3Rows.trackSubtitle(t, h.root.context)
        h.root.setOnClickListener { onOpen(t) }
    }
}

/** Helper kecil agar adapter tidak perlu import LinearLayout.LayoutParams berulang. */
object LinearLayoutParamsHelper {
    fun linear(w: Int, h: Int): android.widget.LinearLayout.LayoutParams {
        return android.widget.LinearLayout.LayoutParams(w, h)
    }
}

/** Grid album Koleksi (span dua) memakai kartu sampul yang sama. */
class M3AlbumGridAdapter(
    private val items: List<MusicAlbum>,
    private val onOpen: (MusicAlbum) -> Unit
) : RecyclerView.Adapter<M3AlbumGridAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val art: com.novera.app.util.MusicArt = v.findViewById(R.id.coverArt)
        val title: TextView = v.findViewById(R.id.coverTitle)
        val sub: TextView = v.findViewById(R.id.coverSub)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_m3_cover_card, parent, false)
        val ctx = parent.context
        fun dp(x: Int) = (x * ctx.resources.displayMetrics.density).toInt()
        v.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        v.findViewById<View>(R.id.coverCardCard).layoutParams =
            LinearLayoutParamsHelper.linear(ViewGroup.LayoutParams.MATCH_PARENT, dp(160))
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val a = items[position]
        h.art.variant = a.id.hashCode() % 4
        MusicCover.bindRepresentative(h.art, MusicMockData.tracksOfAlbum(a.id))
        h.title.text = a.name
        val artist = MusicMockData.artist(a.artistId)?.name
            ?: h.sub.context.getString(R.string.music_unknown_artist)
        h.sub.text = if (a.year.isNotBlank()) "$artist · ${a.year}" else artist
        h.itemView.setOnClickListener { onOpen(a) }
    }
}

// ================= artis =================

class M3ArtistAdapter(
    private val items: List<com.novera.app.data.MusicArtist>,
    private val onOpen: (com.novera.app.data.MusicArtist) -> Unit
) : RecyclerView.Adapter<M3ArtistAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val avatar: TextView = v.findViewById(R.id.artistAvatar)
        val name: TextView = v.findViewById(R.id.artistName)
        val meta: TextView = v.findViewById(R.id.artistMeta)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_artist_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val a = items[position]
        h.avatar.text = Ext.initials(a.name)
        h.name.text = a.name
        val n = MusicMockData.tracksOfArtist(a.id).size
        val m = MusicMockData.albumsOfArtist(a.id).size
        h.meta.text = MusicLogic.countLabel(n) + " · $m album"
        h.itemView.setOnClickListener { onOpen(a) }
    }
}

/** Artis hasil internet: nama + lagu wakil untuk sampul (null = inisial gradient). */
data class M3ArtistItem(
    val name: String,
    val track: MusicTrack? = null,
    val sub: String? = null
)

/** Ikat avatar artis: foto/album art bila ada, selain itu inisial di avatar gradient. */
private fun bindArtistAvatar(art: com.novera.app.util.MusicArt, initials: TextView,
                             item: M3ArtistItem) {
    val t = item.track
    if (t != null) {
        art.visibility = View.VISIBLE
        initials.visibility = View.GONE
        art.variant = t.id.hashCode() % 4
        MusicCover.bind(art, t)
    } else {
        art.visibility = View.GONE
        initials.visibility = View.VISIBLE
        initials.text = Ext.initials(item.name)
    }
}

/** Lingkaran artis untuk baris horizontal Hot Artists (Telusuri). */
class M3ArtistCircleAdapter(
    private val items: List<M3ArtistItem>,
    private val onPick: (String) -> Unit
) : RecyclerView.Adapter<M3ArtistCircleAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val art: com.novera.app.util.MusicArt = v.findViewById(R.id.circleArt)
        val avatar: TextView = v.findViewById(R.id.circleAvatar)
        val name: TextView = v.findViewById(R.id.circleName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_artist_circle, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = items[position]
        bindArtistAvatar(h.art, h.avatar, item)
        h.name.text = item.name
        // v0.9.32: tekan kenyal (jelly) saat kartu artis dipilih
        h.itemView.setOnClickListener { M3Motion.pop(h.itemView); onPick(item.name) }
    }
}

/** Baris artis pada tab hasil "Artis" Telusuri (dengan sampul wakil). */
class M3ArtistRowAdapter(
    private val items: List<M3ArtistItem>,
    private val onPick: (String) -> Unit
) : RecyclerView.Adapter<M3ArtistRowAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val art: com.novera.app.util.MusicArt = v.findViewById(R.id.artistArt)
        val avatar: TextView = v.findViewById(R.id.artistAvatar)
        val name: TextView = v.findViewById(R.id.artistName)
        val meta: TextView = v.findViewById(R.id.artistMeta)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_artist_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = items[position]
        bindArtistAvatar(h.art, h.avatar, item)
        h.name.text = item.name
        h.meta.text = item.sub ?: ""
        h.itemView.setOnClickListener { onPick(item.name) }
    }
}

// ================= baris serbaguna =================

/** Baris serbaguna (playlist/folder/genre): action != null -> tampil pil aksi. */
data class SimpleRow(
    val icon: Int,
    val title: String,
    val sub: String,
    val action: String? = null
)

class M3SimpleAdapter(
    private val items: List<SimpleRow>,
    private val onOpen: (Int) -> Unit,
    private val onAction: ((Int) -> Unit)? = null
) : RecyclerView.Adapter<M3SimpleAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.simpleIcon)
        val title: TextView = v.findViewById(R.id.simpleTitle)
        val sub: TextView = v.findViewById(R.id.simpleSub)
        val action: TextView = v.findViewById(R.id.simpleAction)
        val chevron: ImageView = v.findViewById(R.id.simpleChevron)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_simple_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val r = items[position]
        h.icon.setImageResource(r.icon)
        h.title.text = r.title
        h.sub.text = r.sub
        if (r.action != null) {
            h.action.text = r.action
            h.action.visibility = View.VISIBLE
            h.action.setOnClickListener { onAction?.invoke(h.bindingAdapterPosition) }
            h.chevron.visibility = View.GONE
        } else {
            h.action.visibility = View.GONE
            h.chevron.visibility = View.VISIBLE
        }
        h.itemView.setOnClickListener { onOpen(h.bindingAdapterPosition) }
    }
}

// ================= hasil pencarian lokal (Koleksi) =================

class M3SearchAdapter(
    private val items: List<MusicLogic.SearchResult>,
    private val onOpen: (MusicLogic.SearchResult) -> Unit
) : RecyclerView.Adapter<M3SearchAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.simpleIcon)
        val title: TextView = v.findViewById(R.id.simpleTitle)
        val sub: TextView = v.findViewById(R.id.simpleSub)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_simple_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val r = items[position]
        h.icon.setImageResource(when (r.kind) {
            MusicLogic.ResultKind.TRACK -> R.drawable.music_note
            MusicLogic.ResultKind.ALBUM -> R.drawable.music_album
            MusicLogic.ResultKind.ARTIST -> R.drawable.music_artist
            MusicLogic.ResultKind.PLAYLIST -> R.drawable.music_playlist
            else -> R.drawable.music_folder
        })
        h.title.text = r.title
        h.sub.text = r.sub
        h.itemView.setOnClickListener { onOpen(r) }
    }
}

// ================= ekstensi Repo =================

class M3RepoAdapter(
    private val items: List<MusicRepo.Ext>,
    private val installed: Set<String>,
    private val onToggle: (MusicRepo.Ext) -> Unit
) : RecyclerView.Adapter<M3RepoAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.extIcon)
        val name: TextView = v.findViewById(R.id.extName)
        val version: TextView = v.findViewById(R.id.extVersion)
        val desc: TextView = v.findViewById(R.id.extDesc)
        val status: TextView = v.findViewById(R.id.extStatus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_ext_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        val ctx = h.itemView.context
        h.icon.setImageResource(e.icon)
        h.name.text = e.name
        h.version.text = e.version
        h.desc.text = e.desc
        when {
            e.soon -> {
                h.status.text = ctx.getString(R.string.m3_repo_soon)
                h.status.setBackgroundResource(R.drawable.bg_m3_pill_soft)
                h.status.setTextColor(ctx.getColor(R.color.text_secondary))
                h.status.isClickable = false
            }
            installed.contains(e.id) -> {
                h.status.text = ctx.getString(R.string.m3_repo_installed)
                h.status.setBackgroundResource(R.drawable.bg_m3_chip_on)
                h.status.setTextColor(ctx.getColor(R.color.gold_text))
                h.status.isClickable = true
                h.status.setOnClickListener { onToggle(e) }
            }
            else -> {
                h.status.text = ctx.getString(R.string.m3_repo_install)
                h.status.setBackgroundResource(R.drawable.bg_m3_pill_gold)
                h.status.setTextColor(ctx.getColor(R.color.gold_ink))
                h.status.isClickable = true
                h.status.setOnClickListener { onToggle(e) }
            }
        }
    }
}

// ================= halaman Hot Songs (swipe pager) =================

class M3HotPageAdapter(
    private val pages: List<List<MusicTrack>>,
    private val onOpen: (MusicTrack) -> Unit,
    private val onMore: ((MusicTrack) -> Unit)? = null
) : RecyclerView.Adapter<M3HotPageAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val box: ViewGroup = v.findViewById(R.id.hotPage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3_hot_page, parent, false))

    override fun getItemCount(): Int = pages.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val ctx = h.box.context
        h.box.removeAllViews()
        for (t in pages[position]) {
            val row = LayoutInflater.from(ctx)
                .inflate(R.layout.item_m3_track_row, h.box, false)
            M3Rows.bindTrackRow(row, t, onOpen, onMore)
            h.box.addView(row)
        }
    }
}

// ================= kartu playlist pilihan (Telusuri v0.9.32) =================

/** Kartu playlist kurasi resmi Deezer (carousel horizontal Telusuri).
 *  Sampul 156dp membulat 18dp, judul tebal + kurator di bawah. */
class M3PlCardAdapter(
    private val items: List<MusicPlaylists.NetPlaylist>,
    private val onOpen: (MusicPlaylists.NetPlaylist) -> Unit
) : RecyclerView.Adapter<M3PlCardAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val art: ImageView = v.findViewById(R.id.plArt)
        val title: TextView = v.findViewById(R.id.plTitle)
        val sub: TextView = v.findViewById(R.id.plSub)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_m3_pl_card, parent, false)
        val ctx = parent.context
        fun dp(x: Int) = (x * ctx.resources.displayMetrics.density).toInt()
        v.layoutParams = RecyclerView.LayoutParams(dp(168), ViewGroup.LayoutParams.WRAP_CONTENT)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val p = items[position]
        // Sampul internet lewat MusicNet (cache + pola tag aman untuk item didaur ulang)
        MusicNet.artFromUrl(p.artUrl.ifBlank { null }, h.art)
        h.title.text = p.title
        h.sub.text = p.curator
        h.itemView.setOnClickListener { onOpen(p) }
    }
}
