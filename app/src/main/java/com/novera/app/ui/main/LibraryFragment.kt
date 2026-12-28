package com.novera.app.ui.main

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.Flags
import com.novera.app.data.NovelStore
import com.novera.app.data.Series
import com.novera.app.ui.adapters.SeriesAdapter
import com.novera.app.ui.discover.SearchActivity
import com.novera.app.ui.series.CreateSeriesActivity
import com.novera.app.ui.series.SeriesActivity
import com.novera.app.ui.widget.InfinityRefreshLayout
import com.novera.app.util.Ext
import com.novera.app.util.Jelly
import com.novera.app.util.LibraryLogic
import com.novera.app.util.States

/**
 * LIBRARY — grid/list, filter genre, sort, loading, empty/filter-empty, error+retry, menu konteks per Series.
 *
 * ATURAN (regresi crash NPE 'rvLibrary null'): rvLibrary adalah anak PERMANEN selama siklus hidup view.
 * Keadaan loading/error/kosong HANYA ditampilkan di [stateBox] (libStateContainer, saudara rvLibrary) — jangan pernah
 * memanggil States.show() pada libBody dan jangan melepas/menambah ulang rvLibrary. Callback tertunda dibatalkan di
 * onDestroyView.
 */
class LibraryFragment : Fragment() {

    private var viewMode = 0 // 0 grid, 1 list
    private var filterGenre = LibraryLogic.ALL
    private var sortIdx = 0
    private var loaded = false
    private var loadScheduled = false

    /**
     * v0.9.15: kartu sudah pernah tampil di view ini. Dipakai agar muat ulang
     * (pull-to-refresh) TIDAK mengosongkan kartu dan TIDAK memunculkan
     * "Memuat data…" lagi — tidak ada flicker.
     */
    private var contentShown = false

    private val world get() = NovelStore
    private val handler = Handler(Looper.getMainLooper())

    // Diisi di onViewCreated, dikosongkan di onDestroyView.
    private var rv: RecyclerView? = null
    private var stateBox: FrameLayout? = null
    private var refresh: InfinityRefreshLayout? = null
    private var refreshPending = false

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View =
        i.inflate(R.layout.fragment_library, c, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        rv = v.findViewById(R.id.rvLibrary)
        stateBox = v.findViewById(R.id.libStateContainer)
        refresh = v.findViewById(R.id.libRefresh)
        // v0.9.18: tombol ☰ membuka sidebar.
        v.findViewById<View>(R.id.btnSidebar).setOnClickListener {
            (activity as? MainActivity)?.openSidebar()
        }
        refresh?.onRefresh = {
            // Muat ulang data dari NovelStore TANPA menghapus kartu lama.
            // Indikator ∞ berputar di area header (InfinityRefreshLayout) sampai selesai.
            refreshPending = true
            scheduleLoad(delayMs = 600L)
        }
        v.findViewById<View>(R.id.btnSearch).setOnClickListener { Ext.go(requireContext(), SearchActivity::class.java) }
        v.findViewById<View>(R.id.btnSort).setOnClickListener { showSortSheet() }
        v.findViewById<View>(R.id.segGrid).setOnClickListener { viewMode = 0; render() }
        v.findViewById<View>(R.id.segList).setOnClickListener { viewMode = 1; render() }
        buildChips()
        render()
        observeStore()
    }

    /**
     * v0.9.35: Library kini REAKTIF — setiap Series/Volume/Season/Arc/Bab baru
     * (atau hasil restore) langsung tampil tanpa pindah tab / restart.
     */
    private var renderedVersion = 0L
    private fun observeStore() {
        renderedVersion = com.novera.app.util.StoreBus.current
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                com.novera.app.util.StoreBus.changes.collect { version ->
                    if (version != renderedVersion && view != null && !isHidden) {
                        renderedVersion = version
                        buildChips()
                        render()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        handler.removeCallbacksAndMessages(null)   // jangan render() pada view yang sudah hancur
        loadScheduled = false
        refreshPending = false
        contentShown = false
        refresh?.stopRefreshing()
        rv = null
        stateBox = null
        refresh = null
        super.onDestroyView()
    }

    private fun dip(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun buildChips() {
        val box = view?.findViewById<LinearLayout>(R.id.chips) ?: return
        box.removeAllViews()
        LibraryLogic.genres(world.visibleSeries()).forEach { g ->
            val t = TextView(requireContext())
            t.text = g
            t.setPadding(dip(13), dip(6), dip(13), dip(6))
            t.minWidth = dip(34)
            t.gravity = Gravity.CENTER
            t.textSize = 13f
            t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(requireContext().getColor(if (g == filterGenre) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener { filterGenre = g; buildChips(); render() }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dip(34))
            lp.rightMargin = dip(8)
            box.addView(t, lp)
        }
    }

    private fun showSortSheet() {
        val opts = resources.getStringArray(R.array.sort_library)
        com.google.android.material.bottomsheet.BottomSheetDialog(requireContext()).apply {
            val box = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_sheet)
                setPadding(dip(20), dip(14), dip(20), dip(24))
            }
            box.addView(TextView(requireContext()).apply {
                text = "Urutkan berdasarkan"; textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(requireContext().getColor(R.color.text_primary))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dip(8) })
            opts.forEachIndexed { idx, label ->
                val t = TextView(requireContext()).apply {
                    text = if (idx == sortIdx) "●  $label" else "○  $label"
                    textSize = 14.5f
                    setTextColor(requireContext().getColor(if (idx == sortIdx) R.color.gold_text else R.color.text_primary))
                    minHeight = dip(44)
                    gravity = Gravity.CENTER_VERTICAL
                    setOnClickListener { sortIdx = idx; dismiss(); render() }
                }
                box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            setContentView(box); show()
        }
    }

    /** Satu-satunya pintu penyajian: menentukan keadaan lewat LibraryLogic, lalu menampilkannya secara eksplisit. */
    private fun render() {
        val root = view ?: return
        if (rv == null || stateBox == null) return
        val ctx = requireContext()

        root.findViewById<TextView>(R.id.segGrid).setBackgroundResource(if (viewMode == 0) R.drawable.bg_btn_primary else R.drawable.bg_btn_soft)
        root.findViewById<TextView>(R.id.segGrid).setTextColor(ctx.getColor(if (viewMode == 0) R.color.gold_ink else R.color.text_primary))
        root.findViewById<TextView>(R.id.segList).setBackgroundResource(if (viewMode == 1) R.drawable.bg_btn_primary else R.drawable.bg_btn_soft)
        root.findViewById<TextView>(R.id.segList).setTextColor(ctx.getColor(if (viewMode == 1) R.color.gold_ink else R.color.text_primary))

        val total = world.visibleSeries()
        val filtered = LibraryLogic.filterAndSort(total, filterGenre, sortIdx)
        val state = LibraryLogic.uiState(Flags.failLoad, loaded, total.size, filtered.size)
        root.findViewById<TextView>(R.id.tvCount).text =
            if (state == LibraryLogic.UiState.LOADING || state == LibraryLogic.UiState.ERROR) "" else "${total.size} Series"

        when (state) {
            LibraryLogic.UiState.ERROR -> showState(States.error(ctx) { Flags.failLoad = false; render() })
            // Saat pull-to-refresh: overlay ∞ sudah tampil di tengah layar → jangan
            // menambah loader kedua di dalam wadah keadaan.
            LibraryLogic.UiState.LOADING -> {
                // v0.9.15: bila kartu sudah tampil (mis. pull-to-refresh), biarkan
                // kartu itu di layar. Loader hanya untuk pemuatan PERTAMA.
                if (!contentShown) showState(States.loading(ctx, showLoader = refresh?.isRefreshing != true))
                scheduleLoad()
            }
            LibraryLogic.UiState.EMPTY -> showState(States.empty(ctx, R.drawable.ic_book_open, "Belum ada karya",
                "Semua Series yang kamu buat akan tampil di sini sebagai koleksi pribadimu.",
                getString(R.string.btn_buat_series)) { Ext.go(ctx, CreateSeriesActivity::class.java) })
            LibraryLogic.UiState.FILTER_EMPTY -> showState(States.empty(ctx, R.drawable.ic_book_open,
                "Tidak ada Series bergenre $filterGenre",
                "Coba pilih genre lain atau tampilkan semua Series.",
                "Tampilkan semua") { filterGenre = LibraryLogic.ALL; buildChips(); render() })
            LibraryLogic.UiState.CONTENT -> showContent(filtered)
        }
    }

    /** loading / error / kosong: RecyclerView GONE, wadah keadaan VISIBLE (hanya isi wadah keadaan yang diganti). */
    private fun showState(content: View) {
        rv?.visibility = View.GONE
        val box = stateBox ?: return
        States.show(box, content)
        box.visibility = View.VISIBLE
    }

    /** konten: wadah keadaan dikosongkan & GONE, RecyclerView VISIBLE dengan adapter/layout manager. */
    private fun showContent(list: List<Series>) {
        val recycler = rv ?: return
        val first = !contentShown
        stateBox?.let { it.removeAllViews(); it.visibility = View.GONE }
        recycler.visibility = View.VISIBLE
        recycler.layoutManager = if (viewMode == 0) GridLayoutManager(requireContext(), 2) else LinearLayoutManager(requireContext())
        recycler.adapter = SeriesAdapter(list, if (viewMode == 0) SeriesAdapter.MODE_GRID else SeriesAdapter.MODE_ROW,
            onClick = { sid -> Ext.go(requireContext(), SeriesActivity::class.java, "sid" to sid, "tab" to "overview") })
        contentShown = true
        // Muncul halus saat pertama kali (alpha + geser 6dp), hanya sekali.
        if (first) {
            if (Jelly.reducedMotion(requireContext())) {
                recycler.alpha = 1f; recycler.translationY = 0f
            } else {
                recycler.alpha = 0f
                recycler.translationY = 6 * resources.displayMetrics.density
                recycler.animate().alpha(1f).translationY(0f).setDuration(220L).start()
            }
        }
    }

    /** Dijadwalkan sekali; dibatalkan di onDestroyView; memeriksa siklus hidup view sebelum render(). */
    private fun scheduleLoad(delayMs: Long = 700L) {
        if (loadScheduled) return
        loadScheduled = true
        handler.postDelayed({
            loadScheduled = false
            if (isAdded && view != null) {
                loaded = true
                render()
                if (refreshPending) {
                    refreshPending = false
                    refresh?.stopRefreshing()
                }
            }
        }, delayMs)
    }
}
