package com.mirrordiscipline.tracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [CollectionRow::class, AppRow::class, MessageRow::class, VisitRow::class],
    version = 1,
    exportSchema = true,
)
abstract class MirrorDb : RoomDatabase() {
    abstract fun dao(): MirrorDao

    companion object {
        // A new file name: the first MIRROR version used "mirror.db" with a different layout, which is
        // left untouched on the device rather than converted.
        const val FILE = "mirror2.db"

        @Volatile private var instance: MirrorDb? = null

        // Never add destructive migration here: it would erase the user's configuration.
        // Every future change to the tables needs an explicit Migration.
        fun get(context: Context): MirrorDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MirrorDb::class.java, FILE)
                .build().also { instance = it }
        }
    }
}
