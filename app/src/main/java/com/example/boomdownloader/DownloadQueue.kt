package com.example.boomdownloader

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

enum class DownloadStatus { QUEUED, RUNNING, SAVING, COMPLETED, FAILED, CANCELED }

data class DownloadItem(
  val id: String = UUID.randomUUID().toString(),
  val url: String,
  val title: String,
  val option: FormatOption,
  val aria2c: Boolean = true,
  val connections: Int = 6,
  val wifiOnly: Boolean = false,
  val status: DownloadStatus = DownloadStatus.QUEUED,
  val percent: Float = 0f,
  val detail: String = "",
  val error: String? = null,
  val outputName: String? = null,
  val uri: Uri? = null,
  val processId: String? = null,
  val createdAt: Long = System.currentTimeMillis(),
)

/** Shared queue observed by MainActivity, DownloadsActivity and DownloadService. */
object DownloadQueue {
  private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
  val items: StateFlow<List<DownloadItem>> = _items

  @Volatile
  var onCancel: ((String) -> Unit)? = null

  @Volatile
  var onQueueChanged: (() -> Unit)? = null

  fun enqueue(
    url: String,
    title: String,
    option: FormatOption,
    aria2c: Boolean,
    connections: Int,
    wifiOnly: Boolean,
  ): DownloadItem {
    val item = DownloadItem(
      url = url,
      title = title,
      option = option,
      aria2c = aria2c,
      connections = connections.coerceIn(2, 8),
      wifiOnly = wifiOnly,
    )
    _items.update { it + item }
    onQueueChanged?.invoke()
    return item
  }

  fun retry(id: String): DownloadItem? {
    val old = _items.value.firstOrNull { it.id == id } ?: return null
    _items.update { list -> list.filterNot { it.id == id } }
    return enqueue(old.url, old.title, old.option, old.aria2c, old.connections, old.wifiOnly)
  }

  fun remove(id: String) {
    _items.update { list -> list.filterNot { it.id == id } }
  }

  fun clearFinished() {
    _items.update { list ->
      list.filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.SAVING }
    }
  }

  fun activeItem(): DownloadItem? =
    _items.value.firstOrNull { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.SAVING }

  fun nextQueued(): DownloadItem? =
    _items.value.firstOrNull { it.status == DownloadStatus.QUEUED }

  fun cancel(id: String) {
    val item = _items.value.firstOrNull { it.id == id } ?: return
    if (item.status == DownloadStatus.QUEUED) {
      update(id) { it.copy(status = DownloadStatus.CANCELED, detail = "বাতিল করা হয়েছে") }
    } else if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.SAVING) {
      onCancel?.invoke(id)
    }
  }

  fun cancelAll() {
    _items.value
      .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.SAVING }
      .forEach { cancel(it.id) }
  }

  fun update(id: String, transform: (DownloadItem) -> DownloadItem) {
    _items.update { list -> list.map { if (it.id == id) transform(it) else it } }
    onQueueChanged?.invoke()
  }
}
