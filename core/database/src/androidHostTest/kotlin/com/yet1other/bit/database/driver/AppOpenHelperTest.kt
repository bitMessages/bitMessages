package com.yet1other.bit.database.driver

import android.content.ContextWrapper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import kotlin.test.Test
import kotlin.test.assertSame
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

class AppOpenHelperTest {
    /**
     * Without a handler SQLCipher takes its default one, which can delete a damaged `app.db`. With the codec it does
     * not today, so nothing else would show the loss.
     */
    @Test
    fun theConnectionOfTheAppHasTheHandlerThatKeepsTheFile() {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
        val helper =
            AppOpenHelper(
                SupportSQLiteOpenHelper.Configuration(ContextWrapper(null), "app.db", callback),
                ByteArray(DatabaseKey.SIZE),
            )
        val handler =
            SQLiteOpenHelper::class.java.getDeclaredField("mErrorHandler").apply { isAccessible = true }.get(helper)
        assertSame(KeepsTheFile, handler)
    }
}
