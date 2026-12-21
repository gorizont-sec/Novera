package com.novera.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.novera.app.data.ChKind
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.TrashEntryEntity
import com.novera.app.data.repository.NovelRepository
import com.novera.app.data.repository.RoomNovelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * Room in-memory test (JVM/Robolectric) — berjalan di `testDebugUnitTest` CI.
 * Fokus: CRUD, relasi, delete semantics, UUID, roster per Volume, cascade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoveraDatabaseTest {

    private lateinit var db: NoveraDatabase
    private lateinit var repo: NovelRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NoveraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = RoomNovelRepository(db, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createAndRead_seriesVolumeSeasonArcChapter() = runBlocking {
        val series = repo.createSeries("The Infinite Chronicle")
        val volume = repo.createVolume(series.id, "The Beginning", 1)
        val season = repo.createSeason(volume.id, "First Journey", 1)
        val arc = repo.createArc(volume.id, season.id, "A New Beginning", 1)
        val chapter = repo.createChapter(
            volumeId = volume.id,
            seasonId = season.id,
            arcId = arc.id,
            kind = ChKind.BAB,
            number = 1,
            title = "Hari Pertama",
            content = "Isi bab"
        )

        val structure = repo.observeVolumeStructure(volume.id).first()
        assertNotNull(structure)
        assertEquals(volume.id, structure!!.volume.id)
        assertEquals(1, structure.seasons.size)
        assertEquals(1, structure.arcs.size)
        assertEquals(1, structure.chapters.size)
        assertEquals("BAB", chapter.kind)
        assertEquals(1, chapter.contentFormatVersion)
        assertEquals("Isi bab", db.structureDao().getChapter(chapter.id)?.content)
    }

    @Test
    fun deleteArc_keepsChapterAndDetachesIt() = runBlocking {
        val series = repo.createSeries("Arc Test")
        val volume = repo.createVolume(series.id, "Volume", 1)
        val season = repo.createSeason(volume.id, "Season", 1)
        val arc = repo.createArc(volume.id, season.id, "Arc", 1)
        val chapter = repo.createChapter(volume.id, season.id, arc.id, ChKind.BAB, 1, "Bab")

        repo.deleteArcSafely(arc.id)

        assertNull(db.structureDao().getArc(arc.id))
        val kept = db.structureDao().getChapter(chapter.id)
        assertNotNull(kept)
        assertNull(kept!!.arcId)
        assertEquals(season.id, kept.seasonId)
    }

    @Test
    fun deleteSeason_keepsArcAndChapter_butDetachesThem() = runBlocking {
        val series = repo.createSeries("Season Test")
        val volume = repo.createVolume(series.id, "Volume", 1)
        val season = repo.createSeason(volume.id, "Season", 1)
        val arc = repo.createArc(volume.id, season.id, "Arc", 1)
        val chapter = repo.createChapter(volume.id, season.id, arc.id, ChKind.BAB, 1, "Bab")

        repo.deleteSeasonSafely(season.id)

        assertNull(db.structureDao().getSeason(season.id))
        assertNotNull(db.structureDao().getArc(arc.id))
        assertNull(db.structureDao().getArc(arc.id)?.seasonId)
        assertNotNull(db.structureDao().getChapter(chapter.id))
        assertNull(db.structureDao().getChapter(chapter.id)?.seasonId)
    }

    @Test
    fun removeRoster_doesNotDeleteGlobalCharacter() = runBlocking {
        val series = repo.createSeries("Roster Test")
        val v1 = repo.createVolume(series.id, "Volume 1", 1)
        val v2 = repo.createVolume(series.id, "Volume 2", 2)
        val arka = repo.createCharacter(series.id, "Arka")
        val lira = repo.createCharacter(series.id, "Lira")
        val vayra = repo.createCharacter(series.id, "Vayra")

        repo.addRoster(v1.id, arka.id, "Protagonis")
        repo.addRoster(v1.id, lira.id, "Deuteragonis")
        repo.addRoster(v2.id, vayra.id, "Antagonis")

        val rosterV1 = repo.observeRoster(v1.id).first()
        assertEquals(2, rosterV1.size)
        assertTrue(rosterV1.any { it.characterId == arka.id })
        assertFalse(rosterV1.any { it.characterId == vayra.id })

        repo.removeRoster(v1.id, arka.id)
        assertEquals(1, db.characterDao().countRoster(v1.id))
        assertNotNull(db.characterDao().getCharacter(arka.id))
        assertEquals(3, db.characterDao().countInSeries(series.id))
    }

    @Test
    fun deleteVolume_cascadesStructure_butKeepsGlobalCharacter() = runBlocking {
        val series = repo.createSeries("Cascade Test")
        val volume = repo.createVolume(series.id, "Volume", 1)
        val season = repo.createSeason(volume.id, "Season", 1)
        val arc = repo.createArc(volume.id, season.id, "Arc", 1)
        val chapter = repo.createChapter(volume.id, season.id, arc.id, ChKind.BAB, 1, "Bab")
        val character = repo.createCharacter(series.id, "Arka")
        val appearance = repo.createAppearance(character.id, volume.id, "Versi 1")
        repo.addRoster(volume.id, character.id, "Protagonis", appearance.id)

        repo.deleteVolume(volume.id)

        assertNull(db.structureDao().getVolume(volume.id))
        assertNull(db.structureDao().getSeason(season.id))
        assertNull(db.structureDao().getArc(arc.id))
        assertNull(db.structureDao().getChapter(chapter.id))
        assertEquals(0, db.characterDao().countRoster(volume.id))
        assertNotNull(db.characterDao().getCharacter(character.id))
        assertNull(db.characterDao().getAppearance(appearance.id)?.volumeId)
    }

    @Test
    fun deleteSeries_cascadesAllOwnedRows() = runBlocking {
        val series = repo.createSeries("Delete Test")
        val volume = repo.createVolume(series.id, "Volume", 1)
        val chapter = repo.createChapter(volume.id, null, null, ChKind.BAB, 1, "Bab")
        val character = repo.createCharacter(series.id, "Arka")
        val note = repo.createNote("Catatan", seriesId = series.id)

        repo.deleteSeries(series.id)

        assertNull(db.seriesDao().getById(series.id))
        assertNull(db.structureDao().getVolume(volume.id))
        assertNull(db.structureDao().getChapter(chapter.id))
        assertNull(db.characterDao().getCharacter(character.id))
        // Catatan adalah milik pengguna: Series dihapus, catatan tetap ada dengan seriesId null.
        assertNotNull(db.noteDao().getById(note.id))
        assertNull(db.noteDao().getById(note.id)?.seriesId)
    }

    /** v0.9.24: Catatan yang dihapus menyimpan isi dan asal Series di Tempat Sampah. */
    @Test
    fun trashEntry_keepsNoteFieldsForRestore() = runBlocking {
        val series = repo.createSeries("Catatan Test")
        val note = repo.createNote("Ide Bab 3", "Isi catatan", seriesId = series.id, pinned = true)
        val entry = TrashEntryEntity(
            id = Ids.newId(), kind = "note", title = note.title, subtitle = "Catatan",
            ownerId = note.ownerId, seriesId = note.seriesId, pinned = note.pinned,
            content = note.body, deletedAt = 1L
        )

        repo.addTrash(entry)
        repo.deleteNote(note.id)

        assertNull(repo.note(note.id))
        val stored = repo.trashEntry(entry.id)
        assertNotNull(stored)
        assertEquals("note", stored!!.kind)
        assertEquals("Isi catatan", stored.content)
        assertEquals(series.id, stored.seriesId)
        assertTrue(stored.pinned)

        val restored = NoteEntity(
            id = Ids.newId(), ownerId = stored.ownerId ?: "local", seriesId = stored.seriesId,
            title = stored.title, body = stored.content, pinned = stored.pinned
        )
        repo.updateNote(restored)
        val back = repo.note(restored.id)
        assertNotNull(back)
        assertEquals("Isi catatan", back!!.body)
        assertTrue(back.pinned)
        assertEquals(series.id, back.seriesId)
    }

    @Test
    fun idsAreUuidAndNeverRowCountBased() = runBlocking {
        val a = repo.createSeries("A")
        val b = repo.createSeries("B")
        assertNotEquals(a.id, b.id)
        assertEquals(a.id, UUID.fromString(a.id).toString())
        assertEquals(b.id, UUID.fromString(b.id).toString())
    }

    @Test
    fun crossReferences_areStoredPerOwner() = runBlocking {
        val series = repo.createSeries("Ref Test")
        val character = repo.createCharacter(series.id, "Arka")
        val ref = repo.addCrossRef(
            ownerType = "CHARACTER",
            ownerId = character.id,
            targetType = "WORLD_ENTRY",
            targetId = "w1",
            label = "Kota Auralin"
        )

        val refs = repo.observeCrossReferences("CHARACTER", character.id).first()
        assertEquals(1, refs.size)
        assertEquals(ref.id, refs.first().id)

        repo.deleteCrossRefsForOwner("CHARACTER", character.id)
        assertTrue(repo.observeCrossReferences("CHARACTER", character.id).first().isEmpty())
    }
}
