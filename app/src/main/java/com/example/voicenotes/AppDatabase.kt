package com.example.voicenotes

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [VoiceNote::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun voiceNoteDao(): VoiceNoteDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                val instanceBuilding = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java, "voice_notes_db"
                ).build()
                instance = instanceBuilding
                instanceBuilding
            }
        }
    }
}