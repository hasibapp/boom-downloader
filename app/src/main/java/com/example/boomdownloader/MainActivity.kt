package com.example.boomdownloader

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.boomdownloader.databinding.ActivityMainBinding
import com.farimarwat.commons.UpdateChannel
import com.farimarwat.commons.UpdateStatus
import com.farimarwat.commons.VideoInfo
import com.farimarwat.commons.YoutubeDLRequest
import com.farimarwat.library.YoutubeDL
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
  private lateinit var binding: ActivityMainBinding
  private val formatsAdapter = FormatsAdapter { option -> startDownload(option) }
  private var currentInfo: VideoInfo? = null
  private var currentUrl: String? = null
  private var pendingDownload: (() -> Unit)? = null

  private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
  private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) pendingDownload?.invoke()
    else toast("Downloads-এ সেভ করতে স্টোরেজ অনুমতি প্রয়োজন")
    pendingDownload = null
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    binding = ActivityMainBinding.inflate(layoutInflater)
    setContentView(binding.root)

    binding.formatRecycler.layoutManager = LinearLayoutManager(this)
    binding.formatRecycler.adapter = formatsAdapter

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    binding.seekConnections.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
      override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) =
        updateConnectionsLabel()
      override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
      override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    })
    updateConnectionsLabel()

    binding.btnPaste.setOnClickListener {
      val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
      if (text.isNotBlank()) {
        binding.inputUrl.setText(text.trim())
        binding.inputUrl.setSelection(text.trim().length)
      } else {
        toast("ক্লিপবোর্ডে কোনো লিংক নেই")
      }
    }

    binding.btnLoad.setOnClickListener { loadFormats() }
    binding.btnUpdate.setOnClickListener { triggerYoutubeDLUpdate() }
    binding.btnDownloads.setOnClickListener {
      startActivity(Intent(this, DownloadsActivity::class.java))
    }

    observeEngine()
  }

  private fun observeEngine() {
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        launch {
          Engine.state.collect { state ->
            binding.engineStatus.text = when (state) {
              Engine.State.Preparing -> getString(R.string.engine_preparing)
              is Engine.State.Ready -> getString(R.string.engine_ready, state.versionName ?: "bundled")
              is Engine.State.Failed -> getString(R.string.engine_failed, state.message)
            }
          }
        }
        launch {
          Engine.updateState.collect { state ->
            binding.btnUpdate.isEnabled = state != Engine.UpdateState.Checking
            binding.updateStatus.text = when (state) {
              Engine.UpdateState.Idle -> getString(R.string.update_idle)
              Engine.UpdateState.Checking -> getString(R.string.update_checking)
              is Engine.UpdateState.Done -> when (state.status) {
                UpdateStatus.DONE -> getString(R.string.update_done, state.versionName ?: "latest")
                UpdateStatus.ALREADY_UP_TO_DATE -> getString(R.string.update_current)
              }
              is Engine.UpdateState.Failed -> getString(R.string.update_failed, state.message)
            }
          }
        }
      }
    }
  }

  private fun updateConnectionsLabel() {
    binding.connectionsLabel.text = getString(R.string.connections_label, connections())
  }

  private fun connections(): Int = binding.seekConnections.progress + 2

  private fun triggerYoutubeDLUpdate() {
    if (Engine.state.value !is Engine.State.Ready) {
      toast("ইঞ্জিন এখনো প্রস্তুত নয়")
      return
    }
    val channel = when (binding.spinnerChannel.selectedItemPosition) {
      1 -> UpdateChannel.NIGHTLY
      2 -> UpdateChannel.MASTER
      else -> UpdateChannel.STABLE
    }
    lifecycleScope.launch { Engine.updateYoutubeDL(this@MainActivity, channel) }
  }

  private fun loadFormats() {
    val url = binding.inputUrl.text?.toString()?.trim().orEmpty()
    if (url.isEmpty()) {
      toast("আগে ভিডিও লিংক পেস্ট করুন")
      return
    }
    if (Engine.state.value !is Engine.State.Ready) {
      toast("ইঞ্জিন এখনো প্রস্তুত নয়")
      return
    }
    binding.loading.visibility = View.VISIBLE
    binding.statusText.visibility = View.VISIBLE
    binding.statusText.text = "ভিডিও তথ্য পড়া হচ্ছে…"
    binding.videoTitle.visibility = View.GONE
    binding.formatRecycler.visibility = View.GONE

    val request = YoutubeDLRequest(url)
      .addOption("--no-playlist")
      .addOption("--no-warnings")
    YoutubeDL.getInstance().getInfo(
      request = request,
      onSuccess = { info ->
        currentInfo = info
        currentUrl = url
        binding.loading.visibility = View.GONE
        binding.videoTitle.text = info.title ?: "ভিডিও"
        binding.videoTitle.visibility = View.VISIBLE
        val options = FormatOptions.from(info)
        formatsAdapter.submitList(options)
        binding.formatRecycler.visibility = View.VISIBLE
        val details = listOfNotNull(
          info.uploader,
          info.duration.takeIf { it > 0 }?.let { "${it / 60}:${"%02d".format(it % 60)}" },
          info.extractorKey,
          "${options.size} টি অপশন",
        )
        binding.statusText.text = details.joinToString(" · ")
      },
      onError = { error ->
        binding.loading.visibility = View.GONE
        binding.statusText.text = FormatOptions.sanitizeError(error)
      },
    )
  }

  private fun startDownload(option: FormatOption) {
    val url = binding.inputUrl.text?.toString()?.trim().orEmpty()
    if (url.isEmpty()) {
      toast("আগে ভিডিও লিংক পেস্ট করুন")
      return
    }
    if (Engine.state.value !is Engine.State.Ready) {
      toast("ইঞ্জিন এখনো প্রস্তুত নয়")
      return
    }
    val action = {
      val title = if (currentUrl == url) currentInfo?.title ?: url else url
      DownloadQueue.enqueue(
        url = url,
        title = title,
        option = option,
        aria2c = binding.switchAria2c.isChecked,
        connections = connections(),
        wifiOnly = binding.switchWifiOnly.isChecked,
      )
      DownloadService.start(this)
      toast("ডাউনলোড কিউতে যোগ হয়েছে")
    }
    val permission = Storage.permission
    if (permission == null || Storage.hasPermission(this)) {
      action()
    } else {
      pendingDownload = action
      storagePermission.launch(permission)
    }
  }

  private fun toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
  }
}
