package com.example.voicenotes

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.voicenotes.databinding.ItemVoiceNoteBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VoiceNoteAdapter(
    private var notes: List<VoiceNote>,
    private val onItemClicked: (Int, VoiceNote) -> Unit,
    private val onDeleteClicked: (VoiceNote) -> Unit
) : RecyclerView.Adapter<VoiceNoteAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemVoiceNoteBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemVoiceNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val note = notes[position]
        holder.binding.tvTitle.text = note.title
        
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        holder.binding.tvDate.text = sdf.format(Date(note.timestamp))

        holder.itemView.setOnClickListener { onItemClicked(position, note) }
        holder.binding.btnDelete.setOnClickListener { onDeleteClicked(note) }
    }

    override fun getItemCount() = notes.size

    fun getNotes() = notes

    fun updateData(newNotes: List<VoiceNote>) {
        this.notes = newNotes
        notifyDataSetChanged()
    }
}