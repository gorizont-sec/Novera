package com.novera.app.ui.adapters

import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.novera.app.R
import com.novera.app.data.Note
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v0.9.25: tombol hapus di kartu Catatan (daftar Catatan).
 * Menguji visibilitas tombol dan bahwa ketukan mengirim catatan yang benar ke pemanggil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteAdapterTest {

    private val note = Note(
        id = "note-1",
        title = "Ide bab 3",
        body = "Adegan di pelabuhan",
        labels = emptyList(),
        pinned = false,
        rel = emptyList(),
        updated = "hari ini"
    )

    private fun bind(adapter: NoteAdapter): View {
        // Tema aplikasi wajib dipakai: item_note.xml memakai atribut tema (selectableItemBackgroundBorderless).
        val ctx = androidx.appcompat.view.ContextThemeWrapper(
            ApplicationProvider.getApplicationContext<android.app.Application>(),
            R.style.Theme_Novera
        )
        val holder = adapter.onCreateViewHolder(FrameLayout(ctx), 0)
        adapter.onBindViewHolder(holder, 0)
        return holder.itemView
    }

    @Test
    fun deleteButton_visibleAndCallsBackWithNote() {
        var deleted: Note? = null
        val adapter = NoteAdapter(listOf(note), onDelete = { deleted = it }) { }
        val btn = bind(adapter).findViewById<View>(R.id.btnDelete)
        assertEquals(View.VISIBLE, btn.visibility)
        btn.performClick()
        assertEquals(note.id, deleted?.id)
    }

    @Test
    fun deleteButton_hiddenWhenNoCallback() {
        var opened: String? = null
        val adapter = NoteAdapter(listOf(note), onClick = { opened = it })
        val row = bind(adapter)
        assertEquals(View.GONE, row.findViewById<View>(R.id.btnDelete).visibility)
        // Tanpa tombol hapus, ketukan pada kartu tetap membuka editor.
        row.performClick()
        assertEquals(note.id, opened)
    }
}
