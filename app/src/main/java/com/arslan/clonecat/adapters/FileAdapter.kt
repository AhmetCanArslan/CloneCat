package com.arslan.clonecat.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.arslan.clonecat.R
import com.arslan.clonecat.databinding.ItemFileBinding
import com.arslan.clonecat.device.FileEntry
import com.google.android.material.color.MaterialColors

class FileAdapter(
    private val onClick: (FileEntry) -> Unit,
    private val onLongClick: (FileEntry) -> Unit,
    private val onActions: (FileEntry) -> Unit
) : RecyclerView.Adapter<FileAdapter.Holder>() {

    private val files = mutableListOf<FileEntry>()
    private val selectedPaths = mutableSetOf<String>()
    var selectionMode = false
        private set

    fun submit(items: List<FileEntry>) {
        files.clear()
        files.addAll(items)
        selectedPaths.retainAll(items.map { it.relPath }.toSet())
        notifyDataSetChanged()
    }

    fun setSelectionMode(enabled: Boolean) {
        selectionMode = enabled
        if (!enabled) selectedPaths.clear()
        notifyDataSetChanged()
    }

    fun isSelected(entry: FileEntry): Boolean = entry.relPath in selectedPaths

    fun toggle(entry: FileEntry) {
        if (entry.relPath in selectedPaths) selectedPaths.remove(entry.relPath)
        else selectedPaths.add(entry.relPath)
        notifyDataSetChanged()
    }

    fun selectAll() {
        selectedPaths.addAll(files.map { it.relPath })
        notifyDataSetChanged()
    }

    fun selectedCount(): Int = selectedPaths.size

    class Holder(val binding: ItemFileBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemFileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun getItemCount() = files.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val entry = files[position]
        val context = holder.itemView.context
        holder.binding.fileName.text = entry.name
        holder.binding.fileMeta.text = if (entry.isDir) {
            context.getString(R.string.folder_label)
        } else {
            formatSize(entry.size)
        }
        holder.binding.fileIcon.setImageResource(iconOf(entry))
        val selected = isSelected(entry)
        holder.binding.selectCheck.visibility = if (selectionMode) View.VISIBLE else View.GONE
        holder.binding.selectCheck.isChecked = selected
        holder.binding.selectCheck.setOnClickListener { onClick(entry) }
        holder.binding.moreButton.visibility = if (selectionMode) View.GONE else View.VISIBLE
        holder.binding.moreButton.setOnClickListener { onActions(entry) }
        holder.itemView.setBackgroundColor(
            if (selected && selectionMode) {
                MaterialColors.getColor(holder.itemView, com.google.android.material.R.attr.colorPrimaryContainer)
            } else {
                android.graphics.Color.TRANSPARENT
            }
        )
        holder.itemView.setOnClickListener { onClick(entry) }
        holder.itemView.setOnLongClickListener { onLongClick(entry); true }
    }

    private fun iconOf(entry: FileEntry): Int {
        val mime = entry.mime.orEmpty()
        return when {
            entry.isDir -> R.drawable.ic_picon_folder
            mime.startsWith("image/") -> android.R.drawable.ic_menu_gallery
            mime.startsWith("video/") -> R.drawable.ic_picon_movie
            mime.startsWith("audio/") -> android.R.drawable.ic_menu_agenda
            entry.name.endsWith(".apk") -> R.drawable.ic_picon_android
            else -> android.R.drawable.ic_menu_save
        }
    }

    private fun formatSize(size: Long): String {
        if (size < 1024) return "$size B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = size.toDouble() / 1024
        var unit = units[0]
        for (next in units.drop(1)) {
            if (value < 1024) break
            value /= 1024
            unit = next
        }
        return "%.1f %s".format(value, unit)
    }
}
