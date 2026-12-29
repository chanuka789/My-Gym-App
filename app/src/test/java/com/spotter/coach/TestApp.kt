package com.spotter.coach

import android.content.Context
import androidx.room.Room
import com.spotter.coach.data.SpotterDao
import com.spotter.coach.data.SpotterDb

/** Same app, with a database in memory. */
class TestApp : SpotterApp(), androidx.work.Configuration.Provider {
    override val workManagerConfiguration get() = androidx.work.Configuration.Builder().build()
    private val mem by lazy { Room.inMemoryDatabaseBuilder(this as Context, SpotterDb::class.java).allowMainThreadQueries().build() }
    override val dao: SpotterDao by lazy { mem.dao() }
    /** Tests answer in the place of DeepSeek. */
    var fake: com.spotter.coach.coach.DeepSeek? = null; override val deepSeek get() = fake ?: super.deepSeek; override suspend fun apiKey() = if (fake != null) "k" else null
}
