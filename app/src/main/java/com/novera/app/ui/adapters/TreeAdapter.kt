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
import com.novera.app.data.ChKind
import com.novera.app.data.NovelStore
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.ui.series.ArcActivity
import com.novera.app.ui.series.CreateChapterActivity
import com.novera.app.ui.series.SeasonActivity
import com.novera.app.ui.series.VolumeActivity
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.chapterLabel

/**
 * TREE STRUKTUR CERITA: Series → Volume → Season → Prolog/Arc/Bab tanpa Arc/Epilog.
 * Expand/collapse + menu konteks; indentasi cukup & area sentuh besar (bukan drag-only).
 */
class TreeAdapter(
    private val world: NovelStore,
    private val sid: String,
    private val onStructureChanged: () -> Unit = {}
) : RecyclerView.Adapter<TreeAdapter.VH>() {

    data class TNode(
        val type: String, val refId: String, val title: String, val meta: String,
        val status: String?, val depth: Int, val expandable: Boolean, val kind: ChKind? = null
    )

    private val expanded = mutableMapOf<String, Boolean>()
    private var nodes: List<TNode> = build()

    private fun isOpen(id: String) = expanded[id] ?: true

    private fun build(): List<TNode> {
        val list = mutableListOf<TNode>()
        val series = world.seriesById(sid) ?: return list
        if (world.volOf(sid).isEmpty()) return list
        list.add(TNode("series", sid, series.title,
            "${world.docsOf(sid).size} dokumen · ${Ext.fmt(world.wordsOf(sid))} kata",
            series.status, 0, true))
        if (!isOpen("ser-$sid")) return list
        world.volOf(sid).forEach { v ->
            list.add(TNode("volume", v.id, "VOL ${v.no.toString().padStart(2, '0')}  ${v.title}",
                if (v.useSeason && world.seasonsOf(v.id).isNotEmpty()) "Struktur dengan Season" else "Struktur tanpa Season",
                v.status, 1, true))
            if (!isOpen("vol-${v.id}")) return@forEach
            if (v.useSeason) {
                world.seasonsOf(v.id).forEach { se ->
                    val nBab = world.arcsOf(se.id).sumOf { world.chaptersOfArc(it.id).size } + world.looseChapters(v.id).size
                    list.add(TNode("season", se.id, "SEASON ${se.no.toString().padStart(2, '0')}  ${se.title}",
                        "${world.arcsOf(se.id).size} Arc · $nBab Bab", se.status, 2, true))
                    if (!isOpen("sea-${se.id}")) return@forEach
                    world.prologOf(se.id)?.let { p ->
                        list.add(TNode("chapter", p.id, "${chapterLabel(p.no, p.kind)}  ${p.title}",
                            Ext.statusLabel(p.status), p.status, 3, false, p.kind))
                    }
                    world.arcsOf(se.id).forEach { a ->
                        val chs = world.chaptersOfArc(a.id)
                        list.add(TNode("arc", a.id, "ARC ${a.no.toString().padStart(2, '0')}  ${a.title}",
                            "${chs.size} Bab · ${Ext.statusLabel(a.status)}", a.status, 3, true))
                        if (isOpen("arc-${a.id}")) chs.forEach { c ->
                            list.add(TNode("chapter", c.id, "${chapterLabel(c.no, c.kind)}  ${c.title}",
                                "${Ext.fmt(c.words)} kata", c.status, 4, false, c.kind))
                        }
                    }
                    val loose = world.looseChapters(v.id)
                    list.add(TNode("label", "loose-$sid", "BAB TANPA ARC", "", null, 3, false))
                    if (loose.isEmpty()) list.add(TNode("hint", "loose-hint", "Semua Bab sudah dikelompokkan.", "", null, 4, false))
                    loose.forEach { c ->
                        list.add(TNode("chapter", c.id, "${chapterLabel(c.no, c.kind)}  ${c.title}",
                            "${Ext.fmt(c.words)} kata", c.status, 4, false, c.kind))
                    }
                    world.epilogOf(se.id)?.let { e ->
                        list.add(TNode("chapter", e.id, "${chapterLabel(e.no, e.kind)}  ${e.title}",
                            Ext.statusLabel(e.status), e.status, 3, false, e.kind))
                    }
                }
            } else {
                val dir = world.chaptersOfVol(v.id).filter { it.kind == ChKind.BAB }
                list.add(TNode("label", "dir-$sid", "BAB LANGSUNG (TANPA SEASON)", "", null, 2, false))
                dir.forEach { c ->
                    list.add(TNode("chapter", c.id, "${chapterLabel(c.no, c.kind)}  ${c.title}",
                        "${Ext.fmt(c.words)} kata", c.status, 3, false, c.kind))
                }
            }
        }
        return list
    }

    fun refresh() { nodes = build(); notifyDataSetChanged() }

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tw: ImageView = v.findViewById(R.id.ivTw)
        val tile: LinearLayout = v.findViewById(R.id.iconTile)
        val icon: ImageView = v.findViewById(R.id.ivIcon)
        val title: TextView = v.findViewById(R.id.tvTitle)
        val meta: TextView = v.findViewById(R.id.tvMeta)
        val badge: TextView = v.findViewById(R.id.badge)
        val more: ImageButton = v.findViewById(R.id.btnMore)
    }

    override fun onCreateViewHolder(p: ViewGroup, vt: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_tree_node, p, false))

    override fun getItemCount() = nodes.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val n = nodes[pos]
        val ctx = h.itemView.context
        val d = ctx.resources.displayMetrics.density
        h.itemView.setPadding((6 * d).toInt() + (n.depth * 18 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
        when (n.type) {
            "series" -> { h.tile.setBackgroundResource(R.drawable.bg_tile_gold); h.icon.setImageResource(R.drawable.ic_book_open); h.icon.setColorFilter(ctx.getColor(R.color.gold_text)) }
            "volume" -> { h.tile.setBackgroundResource(R.drawable.bg_tile_gold); h.icon.setImageResource(R.drawable.ic_layers); h.icon.setColorFilter(ctx.getColor(R.color.gold_text)) }
            "season" -> { h.tile.setBackgroundResource(R.drawable.bg_tile_cyan); h.icon.setImageResource(R.drawable.ic_folder); h.icon.setColorFilter(ctx.getColor(R.color.cyan)) }
            "arc" -> { h.tile.setBackgroundResource(R.drawable.bg_tile_cyan); h.icon.setImageResource(R.drawable.ic_arc); h.icon.setColorFilter(ctx.getColor(R.color.cyan)) }
            "chapter" -> { h.tile.setBackgroundResource(R.drawable.bg_tile_neutral); h.icon.setImageResource(if (n.kind == ChKind.BAB) R.drawable.ic_file_text else R.drawable.ic_bookmark); h.icon.setColorFilter(ctx.getColor(R.color.text_secondary)) }
            "label" -> {}
            else -> {}
        }
        if (n.type == "label") {
            h.title.text = n.title
            h.title.textSize = 11f
            h.title.setTextColor(ctx.getColor(R.color.text_tertiary))
            h.title.isAllCaps = true
            h.tw.visibility = View.INVISIBLE; h.tile.visibility = View.GONE
            h.meta.visibility = View.GONE; h.badge.visibility = View.GONE; h.more.visibility = View.GONE
            h.itemView.setOnClickListener(null)
            return
        }
        h.title.text = n.title
        h.title.textSize = 14f
        h.title.setTextColor(ctx.getColor(R.color.text_primary))
        h.title.isAllCaps = false
        h.tile.visibility = View.VISIBLE
        h.meta.text = n.meta
        h.meta.visibility = if (n.meta.isBlank()) View.GONE else View.VISIBLE
        if (n.status != null) { h.badge.visibility = View.VISIBLE; Ext.setBadge(h.badge, n.status) } else h.badge.visibility = View.GONE
        h.more.visibility = if (n.type == "hint") View.GONE else View.VISIBLE
        if (n.expandable) {
            h.tw.visibility = View.VISIBLE
            h.tw.setImageResource(if (isOpen(key(n))) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right)
            h.itemView.setOnClickListener { toggle(n) }
            h.tw.setOnClickListener { toggle(n) }
        } else {
            h.tw.visibility = if (n.type == "chapter") View.INVISIBLE else View.GONE
            when (n.type) {
                "chapter" -> h.itemView.setOnClickListener { v -> openChapter(v, n) }
                else -> h.itemView.setOnClickListener { Ext.demoToast(ctx, n.title) }
            }
        }
        h.more.setOnClickListener { v -> showMenu(v, n) }
    }

    private fun key(n: TNode) = when (n.type) {
        "series" -> "ser-${n.refId}"
        "volume" -> "vol-${n.refId}"
        "season" -> "sea-${n.refId}"
        "arc" -> "arc-${n.refId}"
        else -> ""
    }

    private fun toggle(n: TNode) {
        val k = key(n)
        expanded[k] = !isOpen(k)
        refresh()
    }

    private fun openChapter(v: View, n: TNode) {
        Ext.go(v.context, EditorActivity::class.java, "cid" to n.refId)
    }

    private fun showMenu(v: View, n: TNode) {
        val ctx = v.context
        when (n.type) {
            "chapter" -> {
                val c = world.chapter(n.refId) ?: return
                val pm = PopupMenu(ctx, v)
                pm.menu.add("Buka di editor").setOnMenuItemClickListener { openChapter(v, n); true }
                pm.menu.add("Edit detail bab").setOnMenuItemClickListener {
                    Ext.go(ctx, CreateChapterActivity::class.java, "editId" to c.id, "vid" to c.volId); true
                }
                if (c.kind == ChKind.BAB) pm.menu.add("Pindahkan ke Arc…").setOnMenuItemClickListener {
                    Dialogs.moveChapter(ctx, world, c.arcId) { target ->
                        val upd = world.chapters.find { it.id == c.id }
                        if (upd != null) {
                            upd.arcId = target
                            world.update(upd)
                        }
                        Ext.demoToast(ctx, "Bab dipindahkan")
                        refresh(); onStructureChanged()
                    }; true
                }
                pm.menu.add("Duplikasi (demo)").setOnMenuItemClickListener { Ext.demoToast(ctx, "Duplikasi Bab"); true }
                pm.menu.add("Hapus…").setOnMenuItemClickListener {
                    Dialogs.confirm(ctx, "Hapus ${chapterLabel(c.no, c.kind)}?",
                        "Dokumen \u201c${c.title}\u201d dipindahkan ke Tempat Sampah. Naskahnya tetap tersimpan dan bisa kamu pulihkan dari menu Tempat Sampah.") {
                        // v0.9.23: hapus = pindah ke Tempat Sampah (bukan demo, bukan permanen).
                        world.deleteChapter(c.id)
                        android.widget.Toast.makeText(
                            ctx, ctx.getString(R.string.trash_chapter_deleted), android.widget.Toast.LENGTH_SHORT
                        ).show()
                        refresh(); onStructureChanged()
                    }; true
                }
                pm.show()
            }
            "arc" -> {
                val a = world.arc(n.refId) ?: return
                val pm = PopupMenu(ctx, v)
                pm.menu.add("Buka detail Arc").setOnMenuItemClickListener { Ext.go(ctx, ArcActivity::class.java, "aid" to a.id); true }
                pm.menu.add("Tambah Bab").setOnMenuItemClickListener {
                    val vid2 = a.seasonId?.let { world.season(it)?.volId } ?: a.volumeId ?: "v1"
                    Ext.go(ctx, CreateChapterActivity::class.java, "aid" to a.id, "vid" to vid2); true
                }
                pm.menu.add("Hapus Arc…").setOnMenuItemClickListener {
                    Dialogs.confirm(ctx, "Hapus Arc?",
                        "Arc \u201c${a.title}\u201d akan dihapus sebagai pengelompokan. Bab di dalamnya TIDAK ikut terhapus — mereka berpindah ke daftar \u201cBab tanpa Arc\u201d.") {
                        Ext.demoToast(ctx, "Arc dihapus (demo) — Bab aman")
                        refresh(); onStructureChanged()
                    }; true
                }
                pm.show()
            }
            "volume" -> Ext.go(ctx, VolumeActivity::class.java, "vid" to n.refId)
            "season" -> Ext.go(ctx, SeasonActivity::class.java, "seid" to n.refId)
        }
    }
}
