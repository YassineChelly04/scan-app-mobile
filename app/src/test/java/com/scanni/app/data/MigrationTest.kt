package com.scanni.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.scanni.app.data.db.ScanniDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** People updating from 1.x must keep every folder and document. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MigrationTest {

    @Test
    fun `folders from version 1 survive and get different colours`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        createVersion1(context)

        val db = ScanniDatabase.create(context)
        val folders = db.folderDao().observeAll().first()
        val documents = db.documentDao().observeAll().first()
        db.close()

        assertEquals(listOf("Rent", "Health"), folders.map { it.name })
        assertEquals(listOf(0, 1), folders.map { it.color })
        assertEquals(listOf("Lease"), documents.map { it.title })
    }

    /** The exported schema, minus the one column version 2 added. */
    private fun createVersion1(context: Context) {
        val schema = File("schemas/com.scanni.app.data.db.ScanniDatabase/2.json").readText()
        val database = JSONObject(schema).getJSONObject("database")
        val file = context.getDatabasePath("scanni.db").apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = database.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                fun sql(o: JSONObject) = o.getString("createSql").replace("\${TABLE_NAME}", table)
                db.execSQL(sql(entity).replace(Regex(", `color` INTEGER NOT NULL( DEFAULT 0)?"), ""))
                entity.optJSONArray("indices")?.let { all ->
                    for (k in 0 until all.length()) db.execSQL(sql(all.getJSONObject(k)))
                }
            }
            db.execSQL("INSERT INTO folders (id, name, createdAt) VALUES ('a', 'Rent', 1), ('b', 'Health', 2)")
            db.execSQL("INSERT INTO documents (id, title, folderId, createdAt, updatedAt) VALUES ('d', 'Lease', 'a', 1, 1)")
            db.version = 1
        }
    }
}
