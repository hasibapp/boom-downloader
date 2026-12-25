package com.example.boomdownloader

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.boomdownloader.databinding.ItemFormatBinding

class FormatsAdapter(
  private val onDownload: (FormatOption) -> Unit,
) : ListAdapter<FormatOption, FormatsAdapter.ViewHolder>(Diff()) {

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
    val binding = ItemFormatBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    return ViewHolder(binding)
  }

  override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

  inner class ViewHolder(private val binding: ItemFormatBinding) : RecyclerView.ViewHolder(binding.root) {
    fun bind(option: FormatOption) {
      binding.formatTitle.text = option.title
      binding.formatDetail.text = option.detail
      binding.btnDownload.setOnClickListener { onDownload(option) }
    }
  }

  private class Diff : DiffUtil.ItemCallback<FormatOption>() {
    override fun areItemsTheSame(a: FormatOption, b: FormatOption) = a.title == b.title && a.detail == b.detail
    override fun areContentsTheSame(a: FormatOption, b: FormatOption) = a == b
  }
}
