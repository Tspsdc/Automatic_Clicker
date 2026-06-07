package com.example.autoclicker.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.autoclicker.R
import com.example.autoclicker.model.Script
import android.widget.ImageButton
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScriptAdapter(
    private val onPlayClick: (Script) -> Unit,
    private val onDeleteClick: (Script) -> Unit,
    private val onRenameClick: (Script) -> Unit,
    private val onExportClick: (Script) -> Unit
) : ListAdapter<Script, ScriptAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_script, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val view: android.view.View) : RecyclerView.ViewHolder(view) {
        private val tvName: TextView = view.findViewById(R.id.tv_script_name)
        private val tvInfo: TextView = view.findViewById(R.id.tv_script_info)
        private val btnPlay: ImageButton = view.findViewById(R.id.btn_script_play)
        private val btnExport: ImageButton = view.findViewById(R.id.btn_script_export)
        private val btnDelete: ImageButton = view.findViewById(R.id.btn_script_delete)

        fun bind(script: Script) {
            tvName.text = script.name

            val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
            val dateStr = dateFormat.format(Date(script.createdAt))
            val loopStr = if (script.loopCount <= 0) "无限" else "${script.loopCount}次"
            tvInfo.text = "${script.events.size} 个操作 | ${loopStr}循环 | $dateStr"

            btnPlay.setOnClickListener { onPlayClick(script) }
            btnExport.setOnClickListener { onExportClick(script) }
            btnDelete.setOnClickListener { onDeleteClick(script) }
            view.setOnLongClickListener {
                onRenameClick(script)
                true
            }
        }
    }

    object DiffCallback : DiffUtil.ItemCallback<Script>() {
        override fun areItemsTheSame(oldItem: Script, newItem: Script): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Script, newItem: Script): Boolean =
            oldItem == newItem
    }
}
