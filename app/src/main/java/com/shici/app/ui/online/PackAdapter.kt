package com.shici.app.ui.online

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.shici.app.data.PackInfo
import com.shici.app.databinding.ItemPackBinding

class PackAdapter(private val onAction: (PackInfo) -> Unit) :
    RecyclerView.Adapter<PackAdapter.Holder>() {

    private val items = mutableListOf<PackInfo>()
    private val downloaded = mutableSetOf<String>()
    private var downloadingId: String? = null

    fun submit(packs: List<PackInfo>) {
        items.clear()
        items.addAll(packs)
        notifyDataSetChanged()
    }

    fun setDownloaded(ids: Set<String>) {
        downloaded.clear()
        downloaded.addAll(ids)
        notifyDataSetChanged()
    }

    fun setDownloading(id: String?) {
        downloadingId = id
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemPackBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    inner class Holder(private val binding: ItemPackBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(pack: PackInfo) {
            binding.tvName.text = pack.name
            binding.tvCount.text = "${pack.count} 词"
            binding.tvDesc.text = pack.desc
            binding.tvMeta.text = "约 ${pack.sizeKb} KB · 下载后离线可用"

            val isDownloaded = downloaded.contains(pack.id)
            val isDownloading = downloadingId == pack.id

            binding.btnAction.isEnabled = !isDownloaded && !isDownloading
            binding.btnAction.text = when {
                isDownloaded -> "已下载"
                isDownloading -> "下载中…"
                else -> "下载"
            }
            binding.btnAction.setOnClickListener {
                if (!isDownloaded && !isDownloading) onAction(pack)
            }
        }
    }
}
