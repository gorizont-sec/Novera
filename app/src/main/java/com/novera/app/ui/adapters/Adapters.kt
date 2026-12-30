package com.novera.app.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.Arc
import com.novera.app.data.ChKind
import com.novera.app.data.Character
import com.novera.app.data.Chapter
import com.novera.app.data.Note
import com.novera.app.data.Season
import com.novera.app.data.Series
import com.novera.app.data.TimelineEvent
import com.novera.app.data.Volume
import com.novera.app.data.VolumeChar
import com.novera.app.data.WorldEntry
import com.novera.app.data.ActivityItem
import com.novera.app.util.Ext
import com.novera.app.util.chapterLabel
import kotlinx.coroutines.launch

private fun inf(v: View, id: Int) = v.findViewById<TextView>(id)

/** Kartu Series: grid (Library), list, dan mini grid horizontal (Home). */
class SeriesAdapter(
    private val items: List<Series>,
    private val mode: Int = MODE_GRID,
    private val onClick: (String) -> Unit,
    private val onMenu: ((String) -> Unit)? = null
) : RecyclerView.Adapter<SeriesAdapter.VH>() {

    companion object { const val MODE_GRID = 0; const val MODE_ROW = 1; const val MODE_GRID_SMALL = 2 }

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val cover: com.novera.app.util.CoverArt = v.findViewById(R.id.cover)
        val title: TextView = v.findViewById(R.id.tvTitle)
        val meta: TextView = v.findViewById(if (v.findViewById<TextView>(R.id.tvGenre) != null) R.id.tvGenre else R.id.tvMeta)
        val badge: TextView = v.findViewById(R.id.badge)
        val more: ImageButton? = v.findViewById(R.id.btnMore)
    }

    override fun onCreateViewHolder(p: ViewGroup, vt: Int): VH {
        val layout = when (mode) { MODE_ROW -> R.layout.item_series_row; else -> R.layout.item_series_grid }
        val v = LayoutInflater.from(p.context).inflate(layout, p, false)
        if (mode == MODE_GRID_SMALL) {
            // 'cover' berada di dalam FrameLayout (item_series_grid.xml). JANGAN diganti LinearLayout.LayoutParams:
            // FrameLayout meng-cast anaknya ke FrameLayout.LayoutParams saat mengukur -> ClassCastException (crash beranda).
            // Ubah ukuran pada LayoutParams yang sudah ada. Item daftar horizontal selebar cover + jarak antar-kartu.
            val cv = v.findViewById<com.novera.app.util.CoverArt>(R.id.cover)
            cv.layoutParams = cv.layoutParams.apply { width = p.dip(150); height = p.dip(225) }
            v.layoutParams = v.layoutParams.apply {
                width = p.dip(150)
                (this as? ViewGroup.MarginLayoutParams)?.marginEnd = p.dip(12)
            }
            v.findViewById<View>(R.id.btnMore)?.visibility = View.GONE
        }
        return VH(v)
    }

    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val s = items[pos]
        val ctx = h.itemView.context
        h.cover.variant = s.cover; h.cover.title = s.title
        h.cover.imagePath = s.coverPath   // v0.9.35: gambar sampul nyata bila ada
        h.title.text = s.title
        val world = com.novera.app.data.NovelStore
        val meta = "${world.volOf(s.id).size} Volume · ${world.docsOf(s.id).size} dokumen"
        if (mode == MODE_GRID && h.itemView.findViewById<TextView>(R.id.tvGenre) != null) {
            h.itemView.findViewById<TextView>(R.id.tvGenre).text = s.genre.take(2).joinToString(" · ")
            h.meta.text = meta + " · ${Ext.fmt(world.wordsOf(s.id))} kata"
        } else {
            h.meta.text = "$meta · diperbarui ${s.updated}"
        }
        Ext.setBadge(h.badge, s.status)
        h.itemView.setOnClickListener { onClick(s.id) }
        h.more?.setOnClickListener { v ->
            val pm = PopupMenu(ctx, v)
            pm.menu.add("Buka").setOnMenuItemClickListener { onClick(s.id); true }
            pm.menu.add("Edit metadata").setOnMenuItemClickListener {
                onMenu?.invoke(s.id) ?: run { Ext.go(ctx, com.novera.app.ui.series.CreateSeriesActivity::class.java, "editId" to s.id) }; true
            }
            pm.menu.add("Ekspor").setOnMenuItemClickListener {
                exportSeriesZip(ctx, s)
                true
            }
            pm.menu.add("Hapus…").setOnMenuItemClickListener {
                com.novera.app.util.Dialogs.confirm(ctx, "Hapus Series?",
                    "Seluruh Volume, Season, Arc, Bab, dan dokumen di dalam \u201c${s.title}\u201d akan ikut dihapus dari perangkat. Tindakan ini tidak dapat dibatalkan.") {
                    com.novera.app.data.NovelStore.deleteSeries(s.id)
                    com.novera.app.util.Ext.toast(ctx, "Series dihapus")
                }; true
            }
            pm.show()
        }
    }

    /** v0.9.35: ekspor satu Series menjadi ZIP naskah ke folder SAF pilihan pengguna. */
    private fun exportSeriesZip(ctx: android.content.Context, s: Series) {
        val folder = com.novera.app.util.LibraryFolder.uri
        if (folder == null) {
            Ext.toast(ctx, ctx.getString(R.string.files_need_folder))
            return
        }
        val world = com.novera.app.data.NovelStore
        val entries = com.novera.app.util.NovelArchive.plan(
            listOf(s), world.volOf(s.id), world.seasons.filter { it.volId in world.volOf(s.id).map { v -> v.id }.toSet() },
            world.arcs.filter { a -> world.volOf(s.id).any { v -> v.id == a.volumeId } },
            world.docsOf(s.id)
        )
        if (entries.isEmpty()) {
            Ext.toast(ctx, "Belum ada naskah di Series ini.")
            return
        }
        val name = com.novera.app.util.NovelArchive.backupName(System.currentTimeMillis())
            .replace("Novera-backup-", "Novera-${com.novera.app.util.NovelArchive.clean(s.title).take(20)}-")
        // Ekspor berjalan di latar belakang; hasil disampaikan di main thread.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val result = runCatching {
                com.novera.app.util.LibraryArchive.export(ctx, folder, name, entries)
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                result.onSuccess {
                    Ext.toast(ctx, "Series diekspor: $it (${entries.size} berkas)")
                }.onFailure {
                    Ext.toast(ctx, ctx.getString(R.string.files_export_fail))
                }
            }
        }
    }
}

private fun ViewGroup.dip(v: Int) = (v * resources.displayMetrics.density).toInt()

/** Volume list. */
class VolumeAdapter(private val items: List<Volume>, private val onClick: (String) -> Unit) :
    RecyclerView.Adapter<VolumeAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val cover: com.novera.app.util.CoverArt = v.findViewById(R.id.cover)
        val title: TextView = v.findViewById(R.id.tvTitle); val meta: TextView = v.findViewById(R.id.tvMeta)
        val badge: TextView = v.findViewById(R.id.badge)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_volume, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val v = items[pos]; val w = com.novera.app.data.NovelStore
        h.cover.variant = v.cover; h.cover.title = ""
        h.cover.imagePath = v.coverPath   // v0.9.35: gambar sampul nyata bila ada
        h.title.text = "Volume ${v.no.toString().padStart(2, '0')} — ${v.title}"
        val chs = w.chaptersOfVol(v.id)
        h.meta.text = "${w.seasonsOf(v.id).size} Season · ${chs.size} dokumen · ${Ext.fmt(chs.sumOf { it.words })} kata"
        Ext.setBadge(h.badge, v.status)
        h.itemView.setOnClickListener { onClick(v.id) }
    }
}

/** Season list. */
class SeasonAdapter(private val items: List<Season>, private val onClick: (String) -> Unit) :
    RecyclerView.Adapter<SeasonAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tvTitle); val meta: TextView = v.findViewById(R.id.tvMeta)
        val badge: TextView = v.findViewById(R.id.badge)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_season_card, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val s = items[pos]; val w = com.novera.app.data.NovelStore
        h.title.text = "Season ${s.no.toString().padStart(2, '0')} — ${s.title}"
        val nArcs = w.arcsOf(s.id).size
        val nBab = w.arcsOf(s.id).sumOf { w.chaptersOfArc(it.id).size } + w.looseChapters(s.volId).size
        h.meta.text = "$nArcs Arc · $nBab Bab"
        Ext.setBadge(h.badge, s.status)
        h.itemView.setOnClickListener { onClick(s.id) }
    }
}

/** Arc list. */
class ArcAdapter(private val items: List<Arc>, private val onClick: (String) -> Unit) :
    RecyclerView.Adapter<ArcAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tvTitle); val meta: TextView = v.findViewById(R.id.tvMeta)
        val badge: TextView = v.findViewById(R.id.badge)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_arc_card, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val a = items[pos]
        h.title.text = "Arc ${a.no.toString().padStart(2, '0')} — ${a.title}"
        h.meta.text = "${com.novera.app.data.NovelStore.chaptersOfArc(a.id).size} Bab · ${a.period.ifBlank { "periode belum diatur" }}"
        Ext.setBadge(h.badge, a.status)
        h.itemView.setOnClickListener { onClick(a.id) }
    }
}

/** Baris dokumen (Bab/Prolog/Epilog). */
class ChapterAdapter(
    private val items: List<Chapter>,
    private val showWords: Boolean = true,
    private val onClick: ((String) -> Unit)? = null
) : RecyclerView.Adapter<ChapterAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.ivIcon)
        val title: TextView = v.findViewById(R.id.tvTitle); val meta: TextView = v.findViewById(R.id.tvMeta)
        val badge: TextView = v.findViewById(R.id.badge)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_chapter_row, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val c = items[pos]
        h.icon.setImageResource(if (c.kind == ChKind.BAB) R.drawable.ic_file_text else R.drawable.ic_bookmark)
        h.title.text = "${chapterLabel(c.no, c.kind)} — ${c.title}"
        h.meta.text = if (showWords && c.kind == ChKind.BAB) "${Ext.fmt(c.words)} kata · ${Ext.statusLabel(c.status)}" else Ext.statusLabel(c.status)
        Ext.setBadge(h.badge, c.status)
        if (onClick != null) h.itemView.setOnClickListener { onClick?.invoke(c.id) }
    }
}

/** Baris karakter grid (Character Library). */
class CharacterGridAdapter(private val items: List<Character>, private val onClick: (String) -> Unit) :
    RecyclerView.Adapter<CharacterGridAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val avatar: TextView = v.findViewById(R.id.avatar)
        val name: TextView = v.findViewById(R.id.tvName)
        val role: TextView = v.findViewById(R.id.tvRole)
        val meta: TextView = v.findViewById(R.id.tvMeta)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_character_grid, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val c = items[pos]
        // v0.9.37: foto karakter nyata bila ada; jika tidak kembali ke inisial berwarna.
        if (!Ext.setAvatarPhoto(h.avatar, c.portraitPath)) Ext.setAvatar(h.avatar, c.name, c.portrait)
        h.name.text = c.name
        h.role.text = c.role
        h.meta.text = "${c.age} tahun · ${Ext.statusLabel(c.status)}"
        h.itemView.setOnClickListener { onClick(c.id) }
    }
}

/** Roster "Karakter di Volume Ini". */
class RosterAdapter(
    private val world: com.novera.app.data.NovelStore,
    private val items: List<VolumeChar>,
    private val onRemove: (String) -> Unit
) : RecyclerView.Adapter<RosterAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val avatar: TextView = v.findViewById(R.id.avatar)
        val name: TextView = v.findViewById(R.id.tvName)
        val meta: TextView = v.findViewById(R.id.tvMeta)
        val remove: ImageButton = v.findViewById(R.id.btnRemove)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_roster, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val rc = items[pos]; val c = world.character(rc.chId) ?: return
        // v0.9.37: foto karakter nyata bila ada; jika tidak kembali ke inisial berwarna.
        if (!Ext.setAvatarPhoto(h.avatar, c.portraitPath)) Ext.setAvatar(h.avatar, c.name, c.portrait)
        h.name.text = c.name
        val ver = c.versions.find { it.id == rc.verId }?.label
        h.meta.text = "Peran di Volume: ${rc.roleInVol}" + (ver?.let { " · Versi: $it" } ?: "")
        h.remove.setOnClickListener { onRemove(rc.chId) }
        h.itemView.setOnClickListener { com.novera.app.util.Ext.go(h.itemView.context, com.novera.app.ui.characters.CharacterProfileActivity::class.java, "chid" to c.id) }
    }
}

/** Kategori worldbuilding. */
class WorldCatAdapter(
    private val cats: List<Pair<String, Pair<Int, Int>>>, // (label, (icon, count))
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<WorldCatAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.ivIcon)
        val name: TextView = v.findViewById(R.id.tvName)
        val count: TextView = v.findViewById(R.id.tvCount)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_world_cat, p, false))
    override fun getItemCount() = cats.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val (label, pair) = cats[pos]
        h.icon.setImageResource(pair.first)
        h.name.text = label
        h.count.text = "${pair.second} entri"
        h.itemView.setOnClickListener { onClick(label) }
    }
}

/** Entri worldbuilding. */
class WorldEntryAdapter(private val items: List<WorldEntry>, private val onClick: (String) -> Unit) :
    RecyclerView.Adapter<WorldEntryAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.tvName)
        val desc: TextView = v.findViewById(R.id.tvDesc)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_world_entry, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val e = items[pos]
        h.name.text = e.name
        h.desc.text = e.desc
        h.itemView.setOnClickListener { onClick(e.id) }
    }
}

/** Event timeline. */
class TimelineAdapter(private val items: List<TimelineEvent>, private val onClick: (String) -> Unit) :
    RecyclerView.Adapter<TimelineAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val period: TextView = v.findViewById(R.id.tvPeriod)
        val name: TextView = v.findViewById(R.id.tvName)
        val desc: TextView = v.findViewById(R.id.tvDesc)
        val rel: TextView = v.findViewById(R.id.tvRel)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_timeline, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val e = items[pos]
        h.period.text = e.period.uppercase()
        h.name.text = e.name
        h.desc.text = e.desc
        h.rel.text = if (e.rel.isEmpty()) "" else "Terkait: " + e.rel.joinToString(" · ")
        h.rel.visibility = if (e.rel.isEmpty()) View.GONE else View.VISIBLE
        h.itemView.setOnClickListener { onClick(e.id) }
    }
}

/** Kartu catatan. [onDelete] null = tombol hapus tidak ditampilkan (mis. daftar catatan di tab Series). */
class NoteAdapter(
    private val items: List<Note>,
    private val onDelete: ((Note) -> Unit)? = null,
    private val onClick: (String) -> Unit
) :
    RecyclerView.Adapter<NoteAdapter.VH>() {
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tvTitle)
        val body: TextView = v.findViewById(R.id.tvBody)
        val meta: TextView = v.findViewById(R.id.tvMeta)
        val pin: ImageView = v.findViewById(R.id.ivPin)
        val delete: ImageButton = v.findViewById(R.id.btnDelete)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_note, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val n = items[pos]
        // v0.9.15: catatan tanpa judul/isi tidak tampil kosong (dulu hanya tanggal).
        h.title.text = n.title.ifBlank { "Catatan tanpa judul" }
        h.body.text = n.body.ifBlank { "Belum ada isi. Ketuk untuk mulai menulis." }
        h.body.visibility = View.VISIBLE
        h.meta.text = (if (n.labels.isNotEmpty()) n.labels.joinToString(", ") + " · " else "") +
            (if (n.rel.isNotEmpty()) "Terkait: ${n.rel.take(2).joinToString(", ")}" else "diperbarui ${n.updated}")
        h.pin.visibility = if (n.pinned) View.VISIBLE else View.GONE
        // v0.9.25: hapus langsung dari daftar (pindah ke Tempat Sampah, dengan konfirmasi di layar pemanggil).
        h.delete.visibility = if (onDelete != null) View.VISIBLE else View.GONE
        h.delete.setOnClickListener { onDelete?.invoke(n) }
        h.itemView.setOnClickListener { onClick(n.id) }
    }
}

/** Aktivitas / notifikasi. */
class ActivityAdapter(private val items: List<ActivityItem>, private val onClick: (() -> Unit)? = null) :
    RecyclerView.Adapter<ActivityAdapter.VH>() {
    private fun iconRes(name: String) = when (name) {
        "cloud" -> R.drawable.ic_cloud; "pen" -> R.drawable.ic_pen
        "users" -> R.drawable.ic_users; else -> R.drawable.ic_file_text
    }
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.ivIcon)
        val text: TextView = v.findViewById(R.id.tvText)
        val time: TextView = v.findViewById(R.id.tvTime)
        val dot: View = v.findViewById(R.id.dotUnread)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_activity, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, pos: Int) {
        val a = items[pos]
        h.icon.setImageResource(iconRes(a.icon))
        h.text.text = a.text
        h.time.text = a.time
        h.dot.visibility = if (a.unread) View.VISIBLE else View.GONE
        if (onClick != null) h.itemView.setOnClickListener { onClick?.invoke() }
    }
}
