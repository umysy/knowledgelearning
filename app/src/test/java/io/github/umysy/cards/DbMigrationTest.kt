package io.github.umysy.cards

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.umysy.cards.data.CardsDb
import io.github.umysy.cards.data.RoomProgressStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 装着旧版本应用的手机升级后，原来的进度和复习记录都要还在。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DbMigrationTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    /** 按导出的版本 1 表结构建一个旧数据库，存一张复习过的卡。 */
    private fun writeVersion1() {
        val schema = JSONObject(File("schemas/io.github.umysy.cards.data.CardsDb/1.json").readText()).getJSONObject("database")
        val path = app.getDatabasePath("cards.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO progress VALUES ('psy.bias.anchoring','REVIEW',NULL,12.5,5.0,1900000000000,1800000000000,1,0,0)")
            db.execSQL("INSERT INTO review_log (cardId, grade, at) VALUES ('psy.bias.anchoring','GOOD',1800000000000)")
            db.version = 1
        }
    }

    @Test fun upgradeKeepsProgressAndLogs() = runBlocking {
        writeVersion1()
        val db = CardsDb.open(app)
        val store = RoomProgressStore(db)
        val p = store.all().getValue("psy.bias.anchoring")
        assertEquals(12.5, p.fsrs!!.stability)
        assertEquals(true, p.starred)
        assertNull(p.answerKey)
        assertEquals(1, store.logs().size)
        db.close()
    }
}
