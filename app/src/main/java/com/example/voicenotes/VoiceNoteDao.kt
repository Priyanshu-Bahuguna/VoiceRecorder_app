package com.example.voicenotes

import androidx.room.*

@Dao
interface VoiceNoteDao {
    @Query("SELECT * FROM voice_notes ORDER BY timestamp DESC")
    fun getAllNotes(): List<VoiceNote>

    @Query("SELECT * FROM voice_notes WHERE title LIKE :searchQuery ORDER BY timestamp DESC")
    fun searchNotes(searchQuery: String): List<VoiceNote>

    @Insert
    fun insertNote(note: VoiceNote)

    @Delete
    fun deleteNote(note: VoiceNote)
}