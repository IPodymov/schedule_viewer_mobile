package com.example.shedule_viewer

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

class AndroidCache(
    context: Context,
) : Cache {
    private val queries =
        PlannerDb(
            AndroidSqliteDriver(PlannerDb.Schema, context, "planner.db"),
        ).cacheQueries

    override fun get(key: String) =
        queries.read(key).executeAsOneOrNull()?.let {
            Entry(it.payload, it.saved)
        }

    override fun put(
        key: String,
        entry: Entry,
    ) {
        queries.put(key, entry.payload, entry.saved)
    }

    override fun clearPrivate() {
        queries.clearPrivate()
    }
}
