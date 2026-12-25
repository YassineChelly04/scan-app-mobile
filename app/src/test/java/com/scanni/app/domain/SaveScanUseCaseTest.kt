package com.scanni.app.domain

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.scanni.app.core.geometry.Quad
import com.scanni.app.data.DocumentRepositoryImpl
import com.scanni.app.data.db.ScanniDatabase
import com.scanni.app.data.files.PageFileStore
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.domain.model.OcrScript
import com.scanni.app.domain.model.ScanFilter
import com.scanni.app.domain.ocr.OcrScheduler
import com.scanni.app.domain.processing.PageProcessor
import com.scanni.app.domain.usecase.SaveScanUseCase
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SaveScanUseCaseTest {

    private lateinit var db: ScanniDatabase
    private lateinit var files: PageFileStore
    private lateinit var repository: DocumentRepositoryImpl
    private var renders = 0
    private var failAt = -1

    private val scheduler = object : OcrScheduler {
        override fun scheduleDocument(documentId: String, script: OcrScript?) = Unit
        override fun cancelDocument(documentId: String) = Unit
    }
    private val processor = object : PageProcessor {
        override suspend fun render(originalPath: String, quad: Quad?, rotationDeg: Int, filter: ScanFilter, maxDimension: Int): Bitmap {
            if (++renders == failAt) throw OutOfMemoryError("test")
            return Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888)
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, ScanniDatabase::class.java).allowMainThreadQueries().build()
        files = PageFileStore(context)
        repository = DocumentRepositoryImpl(db, files, scheduler)
    }

    @After
    fun tearDown() = db.close()

    private fun pages(count: Int) = List(count) {
        val photo = files.newSessionFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        CapturedPage("p$it", photo.path, 20, 30, null, Quad.FULL, 0, ScanFilter.AUTO)
    }

    @Test
    fun `a save that fails halfway keeps every photo and can be tried again`() = runBlocking {
        val save = SaveScanUseCase(repository, files, processor, scheduler)
        val pages = pages(3)
        failAt = 2

        assertTrue(runCatching { save("Lease", null, pages) }.isFailure)
        assertTrue(pages.all { File(it.originalPath).exists() })
        assertEquals(0, repository.observeDocuments(null).first().size)

        val id = save("Lease", null, pages)
        assertEquals(3, repository.getPages(id).size)
    }

    @Test
    fun `a deleted document can be brought back until the time is up`() = runBlocking {
        val id = SaveScanUseCase(repository, files, processor, scheduler)("Lease", null, pages(1))
        val clock = StandardTestDispatcher()
        val pending = PendingDeletes(repository, CoroutineScope(clock), undoMs = 6_000)

        pending.delete(setOf(id))
        clock.scheduler.advanceTimeBy(5_000)
        pending.undo()
        clock.scheduler.advanceTimeBy(10_000)
        assertNotNull(repository.getDocument(id))

        pending.delete(setOf(id))
        clock.scheduler.advanceTimeBy(6_001)
        clock.scheduler.runCurrent()
        // The database works on its own thread; wait for it to answer.
        repeat(50) {
            if (repository.getDocument(id) != null) Thread.sleep(20)
            clock.scheduler.runCurrent()
        }
        assertNull(repository.getDocument(id))
    }
}
