package com.novera.app.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.ChKind
import com.novera.app.data.Flags
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.ActivityAdapter
import com.novera.app.ui.adapters.ArcAdapter
import com.novera.app.ui.adapters.ChapterAdapter
import com.novera.app.ui.adapters.NoteAdapter
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.ui.series.ArcActivity
import com.novera.app.ui.series.SeriesActivity
import com.novera.app.ui.notes.NoteEditActivity
import com.novera.app.util.Ext

/** PLANNING — pekerjaan yang sedang berjalan, arc perencanaan, catatan tersemat, target opsional. */
class PlanningFragment : Fragment() {

    private val world get() = NovelStore

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View =
        i.inflate(R.layout.fragment_planning, c, false)

    private var renderedVersion = 0L

    override fun onViewCreated(v: View, s: Bundle?) {
        renderedVersion = com.novera.app.util.StoreBus.current
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                com.novera.app.util.StoreBus.changes.collect { version ->
                    if (version != renderedVersion && view != null && !isHidden) {
                        renderedVersion = version
                        renderPlanning(requireView())
                    }
                }
            }
        }
        renderPlanning(v)
    }

    private fun renderPlanning(v: View) {
        val sid = world.visibleSeries().firstOrNull()?.id
        // v0.9.18: tombol ☰ membuka sidebar.
        v.findViewById<View>(R.id.btnSidebar).setOnClickListener {
            (activity as? MainActivity)?.openSidebar()
        }
        v.findViewById<View>(R.id.btnHideTarget).setOnClickListener {
            v.findViewById<View>(R.id.cardTarget).visibility = View.GONE
            Ext.toast(requireContext(), "Target disembunyikan — tidak ada paksaan produktivitas")
        }

        if (sid == null) {
            v.findViewById<View>(R.id.cardTarget).visibility = View.GONE
            v.findViewById<View>(R.id.planContent).visibility = View.GONE
            com.novera.app.util.States.show(
                v.findViewById<android.view.ViewGroup>(R.id.planState),
                com.novera.app.util.States.empty(requireContext(), com.novera.app.R.drawable.ic_compass,
                    "Belum ada pekerjaan", "Buat Series dan Bab untuk mulai melihat rencana di sini.",
                    "Buat Series") { Ext.go(requireContext(), com.novera.app.ui.series.CreateSeriesActivity::class.java) })
            return
        }

        v.findViewById<View>(R.id.planContent).visibility = View.VISIBLE

        val drafts = world.recentChapters(sid)
        v.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvPlanChapters).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = ChapterAdapter(drafts) { cid -> Ext.go(requireContext(), EditorActivity::class.java, "cid" to cid) }
        }
        val plannedArcs = world.arcs.filter { it.status == "direncanakan" }
        v.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvPlanArcs).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = ArcAdapter(plannedArcs) { aid -> Ext.go(requireContext(), ArcActivity::class.java, "aid" to aid) }
        }
        val pinned = world.notes.filter { it.pinned }
        v.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvPlanNotes).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = NoteAdapter(pinned) { nid -> Ext.go(requireContext(), NoteEditActivity::class.java, "nid" to nid) }
        }
        v.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvPlanActivity).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = ActivityAdapter(world.activity) {
                Ext.go(requireContext(), SeriesActivity::class.java, "sid" to sid, "tab" to "overview")
            }
        }
    }
}
