package com.eskerra.go.data.notifications

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

/** Remembers per workspace that dated notes were scanned once; that first scan is silent. */
internal object DatedNoteBaselineStore {
    fun create(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE dated_baseline (workspace TEXT PRIMARY KEY)")
    }

    fun exists(db: SQLiteDatabase, workspace: String): Boolean = db.rawQuery(
        "SELECT 1 FROM dated_baseline WHERE workspace = ?",
        arrayOf(workspace)
    ).use { it.moveToFirst() }

    fun record(db: SQLiteDatabase, workspace: String) {
        val values = ContentValues().apply { put("workspace", workspace) }
        check(
            db.insertWithOnConflict(
                "dated_baseline",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            ) != -1L
        )
    }
}

fun NotificationSnapshotStore.resetDatedBaseline(workspace: String) {
    writableDatabase.delete("dated_baseline", "workspace = ?", arrayOf(workspace))
}
