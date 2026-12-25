package com.example.boomdownloader

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.boomdownloader.databinding.ActivityDownloadsBinding
import kotlinx.coroutines.launch

class DownloadsActivity : AppCompatActivity() {
  private lateinit var binding: ActivityDownloadsBinding
  private val adapter = DownloadsAdapter(
    onCancel = { DownloadQueue.cancel(it) },
    onRetry = { id ->
      DownloadQueue.retry(id)
      DownloadService.start(this)
    },
    onOpen = { item -> item.uri?.let { Storage.open(this, it) } },
    onRemove = { DownloadQueue.remove(it) },
  )

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    binding = ActivityDownloadsBinding.inflate(layoutInflater)
    setContentView(binding.root)

    binding.downloadRecycler.layoutManager = LinearLayoutManager(this)
    binding.downloadRecycler.adapter = adapter
    binding.btnBack.setOnClickListener { finish() }

    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        DownloadQueue.items.collect { items ->
          adapter.submitList(items)
          binding.emptyText.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
      }
    }
  }
}
