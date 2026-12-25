package com.example.boomdownloader

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.boomdownloader.databinding.ItemDownloadBinding

class DownloadsAdapter(
  private val onCancel: (String) -> Unit,
  private val onRetry: (String) -> Unit,
  private val onOpen: (DownloadItem) -> Unit,
  private val onRemove: (String) -> Unit,
) : ListAdapter<DownloadItem, DownloadsAdapter.ViewHolder>(Diff()) {

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
    val binding = ItemDownloadBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    return ViewHolder(binding)
  }

  override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

  inner class ViewHolder(private val binding: ItemDownloadBinding) : RecyclerView.ViewHolder(binding.root) {
    fun bind(item: DownloadItem) {
      val ctx = binding.root.context
      binding.itemTitle.text = item.title.ifBlank { item.url }
      val statusLabel = when (item.status) {
        DownloadStatus.QUEUED -> ctx.getString(R.string.status_queued)
        DownloadStatus.RUNNING -> ctx.getString(R.string.status_downloading)
        DownloadStatus.SAVING -> ctx.getString(R.string.status_saving)
        DownloadStatus.COMPLETED -> ctx.getString(R.string.status_completed)
        DownloadStatus.FAILED -> ctx.getString(R.string.status_failed)
        DownloadStatus.CANCELED -> ctx.getString(R.string.status_canceled)
      }
      binding.itemLabel.text = "${item.option.title} · $statusLabel · ${if (item.aria2c) "aria2c ×${item.connections}" else "HTTP"}"
      binding.itemProgress.max = 100
      binding.itemProgress.progress = item.percent.toInt().coerceIn(0, 100)
      binding.itemProgress.isIndeterminate = item.status == DownloadStatus.RUNNING && item.percent <= 0f
      binding.itemStats.text = listOfNotNull(
        item.detail.ifBlank { null },
        item.outputName?.let { "Downloads/${Storage.FOLDER}/$it" },
        item.error,
      ).joinToString("\n")

      val inProgress = item.status == DownloadStatus.QUEUED ||
        item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.SAVING
      binding.btnCancel.visibility = if (inProgress) View.VISIBLE else View.GONE
      binding.btnRetry.visibility = if (item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELED) View.VISIBLE else View.GONE
      binding.btnOpen.visibility = if (item.status == DownloadStatus.COMPLETED && item.uri != null) View.VISIBLE else View.GONE

      binding.btnCancel.setOnClickListener { onCancel(item.id) }
      binding.btnRetry.setOnClickListener { onRetry(item.id) }
      binding.btnOpen.setOnClickListener { onOpen(item) }
      binding.root.setOnLongClickListener {
        onRemove(item.id)
        true
      }
    }
  }

  private class Diff : DiffUtil.ItemCallback<DownloadItem>() {
    override fun areItemsTheSame(a: DownloadItem, b: DownloadItem) = a.id == b.id
    override fun areContentsTheSame(a: DownloadItem, b: DownloadItem) = a == b
  }
}
