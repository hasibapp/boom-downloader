package com.example.boomdownloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.farimarwat.commons.YoutubeDLRequest
import com.farimarwat.library.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadService : Service() {
  companion object {
    private const val CHANNEL_ID = "boom_downloads"
    private const val NOTIFICATION_ID = 1001
    private const val ACTION_START = "com.example.boomdownloader.START"
    private const val ACTION_CANCEL_ALL = "com.example.boomdownloader.CANCEL_ALL"

    fun start(context: Context) {
      val intent = Intent(context, DownloadService::class.java).setAction(ACTION_START)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
      else context.startService(intent)
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val pumpMutex = Mutex()
  private val canceled = ConcurrentHashMap<String, Boolean>()
  private var activeJob: Job? = null
  private var subscriberJob: Job? = null
  private var started = false

  override fun onCreate() {
    super.onCreate()
    createChannel()
    startForeground(NOTIFICATION_ID, buildNotification(null))
    started = true
    DownloadQueue.onCancel = { id -> cancelActive(id) }
    DownloadQueue.onQueueChanged = { refreshNotification() }
    subscriberJob = scope.launch {
      DownloadQueue.items.collectLatest { refreshNotification(); pump() }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_CANCEL_ALL) DownloadQueue.cancelAll()
    scope.launch { pump() }
    return START_NOT_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    started = false
    DownloadQueue.onCancel = null
    DownloadQueue.onQueueChanged = null
    subscriberJob?.cancel()
    activeJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }

  private fun cancelActive(id: String) {
    if (DownloadQueue.items.value.firstOrNull { it.id == id }?.processId == id ||
      DownloadQueue.activeItem()?.id == id
    ) {
      canceled[id] = true
      YoutubeDL.getInstance().destroyProcessById(id)
      activeJob?.cancel()
    }
  }

  private suspend fun pump() = pumpMutex.withLock {
    if (activeJob?.isActive == true) return@withLock
    val item = DownloadQueue.nextQueued() ?: run {
      if (started && DownloadQueue.items.value.none {
          it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.SAVING
        }
      ) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
      return@withLock
    }

    val engineState = Engine.state.first {
      it is Engine.State.Ready || it is Engine.State.Failed
    }
    if (engineState is Engine.State.Failed) {
      DownloadQueue.update(item.id) {
        it.copy(status = DownloadStatus.FAILED, error = "ইঞ্জিন প্রস্তুত নয়: ${engineState.message}")
      }
      return@withLock
    }

    if (item.wifiOnly && !isWifiConnected()) {
      DownloadQueue.update(item.id) {
        it.copy(status = DownloadStatus.FAILED, error = "Wi-Fi সংযোগ নেই")
      }
      return@withLock
    }

    canceled.remove(item.id)
    DownloadQueue.update(item.id) {
      it.copy(status = DownloadStatus.RUNNING, percent = 0f, detail = "শুরু হচ্ছে…", error = null)
    }

    val workDir = withContext(Dispatchers.IO) { Storage.newWorkDir(this@DownloadService) }
    val request = YoutubeDLRequest(item.url).apply {
      item.option.ytArgs.forEach { addOption(it) }
      addOption("-o", File(workDir, "%(title).80B.%(ext)s").absolutePath)
      addOption("--no-mtime")
      addOption("--no-playlist")
      addOption("--no-cache-dir")
      if (item.aria2c) {
        val aria2c = File(applicationInfo.nativeLibraryDir, "libaria2c.so")
        if (aria2c.exists()) {
          addOption("--downloader", aria2c.absolutePath)
          addOption(
            "--downloader-args",
            "aria2c:-x ${item.connections} -k 1M --min-split-size=1M --max-tries=3",
          )
        }
      }
    }

    var endedOk = false
    val job = YoutubeDL.getInstance().download(
      request = request,
      pId = item.id,
      progressCallBack = { percent, downloaded, line ->
        if (canceled[item.id] != true) {
          val text = line.trim().takeLast(140)
          val size = if (downloaded > 0) " · ${formatBytes(downloaded)}" else ""
          DownloadQueue.update(item.id) {
            it.copy(percent = percent, detail = text + size)
          }
        }
      },
      onStartProcess = { id ->
        DownloadQueue.update(item.id) { it.copy(processId = id) }
      },
      onEndProcess = { endedOk = true },
      onError = { error ->
        val isCancel = canceled[item.id] == true || error is YoutubeDL.CanceledException
        workDir.deleteRecursively()
        DownloadQueue.update(item.id) {
          it.copy(
            status = if (isCancel) DownloadStatus.CANCELED else DownloadStatus.FAILED,
            detail = if (isCancel) "বাতিল করা হয়েছে" else "ফেল হয়েছে",
            error = if (isCancel) null else FormatOptions.sanitizeError(error),
          )
        }
      },
    )
    activeJob = job
    job.join()
    activeJob = null

    if (endedOk && canceled[item.id] != true) {
      DownloadQueue.update(item.id) {
        it.copy(status = DownloadStatus.SAVING, percent = 100f, detail = "Downloads-এ সেভ হচ্ছে…")
      }
      val result = withContext(Dispatchers.IO) { publishResult(item, workDir) }
      if (canceled[item.id] == true) {
        DownloadQueue.update(item.id) { it.copy(status = DownloadStatus.CANCELED, detail = "বাতিল করা হয়েছে") }
      } else {
        DownloadQueue.update(item.id) { result(it) }
      }
    }
  }

  private suspend fun publishResult(item: DownloadItem, workDir: File): (DownloadItem) -> DownloadItem {
    return try {
      val file = withContext(Dispatchers.IO) {
        workDir.listFiles()?.filter { it.isFile }?.maxByOrNull { it.length() }
      }
      if (file == null) {
        workDir.deleteRecursively()
        return { it.copy(status = DownloadStatus.FAILED, error = "yt-dlp কোনো ফাইল তৈরি করেনি", detail = "ফেল হয়েছে") }
      }
      val uri = Storage.publish(this@DownloadService, file)
      workDir.deleteRecursively()
      { it.copy(status = DownloadStatus.COMPLETED, percent = 100f, outputName = file.name, uri = uri, detail = "সম্পন্ন") }
    } catch (e: Exception) {
      workDir.deleteRecursively()
      { it.copy(status = DownloadStatus.FAILED, error = "সেভ করা যায়নি: ${e.message}", detail = "ফেল হয়েছে") }
    }
  }

  private fun isWifiConnected(): Boolean {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return cm.allNetworks.any { network ->
      val caps = cm.getNetworkCapabilities(network) ?: return@any false
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
  }

  private fun createChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        getString(R.string.channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply { description = getString(R.string.channel_desc) }
      getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
  }

  private fun refreshNotification() {
    if (!started) return
    val items = DownloadQueue.items.value
    val active = items.firstOrNull {
      it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.SAVING
    }
    val title = active?.title ?: "Boom Downloader"
    val waiting = items.count { it.status == DownloadStatus.QUEUED }
    val text = when {
      active != null -> when (active.status) {
        DownloadStatus.SAVING -> "Downloads/${Storage.FOLDER}-এ সেভ হচ্ছে…"
        else -> "${"%.0f".format(active.percent)}% · ${active.detail.ifBlank { "ডাউনলোড হচ্ছে" }}"
      }
      waiting > 0 -> "$waiting টি ডাউনলোড অপেক্ষমাণ"
      else -> "প্রস্তুত"
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    ) {
      NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(active, title, text, waiting))
    }
  }

  private fun buildNotification(
    active: DownloadItem?,
    title: String = "Boom Downloader",
    text: String = "প্রস্তুত",
    waiting: Int = 0,
  ): Notification {
    val contentIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, DownloadsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val cancelIntent = PendingIntent.getService(
      this,
      1,
      Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL_ALL),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_download)
      .setContentTitle(title)
      .setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setProgress(100, active?.percent?.toInt() ?: 0, active?.status == DownloadStatus.RUNNING && active.percent <= 0f)
      .setOngoing(active != null || waiting > 0)
      .setOnlyAlertOnce(true)
      .setContentIntent(contentIntent)
      .addAction(android.R.drawable.ic_delete, "সব বাতিল", cancelIntent)
      .build()
  }

  private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    else -> "%d KB".format(bytes / 1024)
  }
}
