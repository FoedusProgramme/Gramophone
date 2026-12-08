/*
 *     Copyright (C) 2026 Akane Foundation
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.logic.recap

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Storage of the listening history used by the recap.
 *
 * The data never leaves the device unless the user explicitly exports it.
 */
class RecapDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "gramophone_recap.db"
        const val DATABASE_VERSION = 1

        const val TABLE_SESSIONS = "sessions"
        const val COLUMN_UUID = "uuid"
        const val COLUMN_MEDIA_ID = "media_id"
        const val COLUMN_PATH = "path"
        const val COLUMN_TITLE = "title"
        const val COLUMN_ARTIST = "artist"
        const val COLUMN_ALBUM = "album"
        const val COLUMN_GENRE = "genre"
        const val COLUMN_STARTED_AT = "started_at"
        const val COLUMN_ENDED_AT = "ended_at"
        const val COLUMN_MS_PLAYED = "ms_played"
        const val COLUMN_DURATION_MS = "duration_ms"
        const val COLUMN_COMPLETED = "completed"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SESSIONS (
                $COLUMN_UUID TEXT PRIMARY KEY NOT NULL,
                $COLUMN_MEDIA_ID TEXT,
                $COLUMN_PATH TEXT,
                $COLUMN_TITLE TEXT NOT NULL DEFAULT '',
                $COLUMN_ARTIST TEXT NOT NULL DEFAULT '',
                $COLUMN_ALBUM TEXT NOT NULL DEFAULT '',
                $COLUMN_GENRE TEXT NOT NULL DEFAULT '',
                $COLUMN_STARTED_AT INTEGER NOT NULL,
                $COLUMN_ENDED_AT INTEGER NOT NULL,
                $COLUMN_MS_PLAYED INTEGER NOT NULL DEFAULT 0,
                $COLUMN_DURATION_MS INTEGER,
                $COLUMN_COMPLETED INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX idx_sessions_started_at ON $TABLE_SESSIONS ($COLUMN_STARTED_AT)"
        )
        db.execSQL(
            "CREATE INDEX idx_sessions_media_id ON $TABLE_SESSIONS ($COLUMN_MEDIA_ID)"
        )
        db.execSQL(
            "CREATE INDEX idx_sessions_path ON $TABLE_SESSIONS ($COLUMN_PATH)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // The recap data is not precious enough to migrate: it is recreated from scratch.
        db.execSQL("DROP TABLE IF EXISTS $TABLE_SESSIONS")
        onCreate(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onUpgrade(db, oldVersion, newVersion)
    }
}
