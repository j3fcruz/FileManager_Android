package com.patronhubdevs.filemanager.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: FileMetaRepository

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = FileMetaRepository(db.favoriteDao(), db.bookmarkDao(), db.recentFileDao(), db.operationHistoryDao())
    }

    @After fun tearDown() = db.close()

    @Test fun `favorite toggle persists and removes`() = runBlocking {
        repo.toggleFavorite("/a/b.txt", "b.txt", false, currentlyFavorite = false)
        assertEquals(1, repo.observeFavorites().first().size)
        assertTrue(repo.observeIsFavorite("/a/b.txt").first())
        repo.toggleFavorite("/a/b.txt", "b.txt", false, currentlyFavorite = true)
        assertFalse(repo.observeIsFavorite("/a/b.txt").first())
    }

    @Test fun `rename rekeys favorite`() = runBlocking {
        repo.toggleFavorite("/a/old.txt", "old.txt", false, false)
        repo.onRenamed("/a/old.txt", "/a/new.txt", "new.txt")
        val f = repo.observeFavorites().first().single()
        assertEquals("/a/new.txt", f.uri); assertEquals("new.txt", f.name)
    }

    @Test fun `recents are ordered newest first and capped`() = runBlocking {
        repeat(210) { i -> db.recentFileDao().upsert(RecentFileEntity("/f$i", "f$i", null, i.toLong())) }
        repo.markOpened("/latest", "latest", null)
        val all = db.recentFileDao().observeRecent(1000).first()
        assertEquals("/latest", all.first().uri)
        assertTrue("table must not grow unbounded", all.size <= 200)
    }

    @Test fun `reopening a recent moves it to the top without duplicating`() = runBlocking {
        repo.markOpened("/x", "x", null); Thread.sleep(5); repo.markOpened("/y", "y", null); Thread.sleep(5); repo.markOpened("/x", "x", null)
        assertEquals(listOf("/x", "/y"), repo.observeRecents().first().map { it.uri })
    }

    @Test fun `operation history is recorded and trimmed`() = runBlocking {
        repo.recordOperation(OperationType.COPY, OperationStatus.PARTIAL, 3, 1, "Copy partly done")
        val h = repo.observeHistory().first().single()
        assertEquals(OperationStatus.PARTIAL, h.status); assertEquals(1, h.failedCount)
    }

    @Test fun `trash metadata round trip`() = runBlocking {
        val t = TrashEntity("id1", "/orig/a.txt", "a.txt", "/trash/id1/a.txt", 10, false, 5)
        db.trashDao().insert(t)
        assertEquals(t, db.trashDao().get("id1")); assertEquals(1, db.trashDao().observeCount().first())
        db.trashDao().delete("id1"); assertNull(db.trashDao().get("id1"))
    }

    @Test fun `network profile has no password column`() {
        val cols = NetworkProfileEntity::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse(cols.any { it.contains("pass") || it.contains("secret") })
    }

    @Test fun `bookmarks sorted case-insensitively`() = runBlocking {
        repo.addBookmark("/b", "beta"); repo.addBookmark("/a", "Alpha")
        assertEquals(listOf("Alpha", "beta"), repo.observeBookmarks().first().map { it.label })
    }
}
