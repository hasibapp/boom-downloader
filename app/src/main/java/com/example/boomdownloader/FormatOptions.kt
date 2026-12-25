package com.example.boomdownloader

import com.farimarwat.commons.VideoInfo
import java.io.Serializable

/** One yt-dlp download choice shown in the format list. */
data class FormatOption(
  val title: String,
  val detail: String,
  val ytArgs: List<String>,
) : Serializable {
  companion object {
    private const val serialVersionUID = 1L
  }
}

object FormatOptions {
  fun from(info: VideoInfo): List<FormatOption> {
    val options = mutableListOf<FormatOption>()

    options += FormatOption(
      title = "সেরা ভিডিও (MP4 / মার্জ)",
      detail = "সর্বোচ্চ মানের ভিডিও + অডিও, FFmpeg দিয়ে এক ফাইলে",
      ytArgs = listOf(
        "-f", "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b[ext=mp4]/b",
        "--merge-output-format", "mp4/mkv",
      ),
    )

    val heights = info.formats
      ?.mapNotNull { it.height.takeIf { h -> h > 0 } }
      ?.distinct()
      ?.sortedDescending()
      ?: emptyList()

    for (height in listOf(1080, 720, 480, 360)) {
      if (height in heights) {
        options += FormatOption(
          title = "${height}p ভিডিও",
          detail = "ভিডিও + অডিও মার্জ করা",
          ytArgs = listOf(
            "-f", "bv*[height<=$height]+ba/b[height<=$height]/bv*+ba/b",
            "--merge-output-format", "mp4/mkv",
          ),
        )
      }
    }

    // Individual video-only formats (yt-dlp merges best audio automatically when "+ba" is appended).
    info.formats
      ?.filter { it.vcodec != null && it.vcodec != "none" && it.height > 0 && !it.formatId.isNullOrBlank() }
      ?.distinctBy { "${it.height}-${it.ext}-${it.fps}" }
      ?.sortedWith(compareByDescending<com.farimarwat.commons.VideoFormat> { it.height }.thenByDescending { it.tbr })
      ?.take(4)
      ?.forEach { f ->
        val label = listOfNotNull(
          "${f.height}p",
          f.fps.takeIf { it > 0 }?.let { "${it}fps" },
          f.ext,
          f.formatNote,
        ).joinToString(" · ")
        options += FormatOption(
          title = "ফরম্যাট ${f.formatId}",
          detail = label,
          ytArgs = listOf(
            "-f", "${f.formatId}+ba/b",
            "--merge-output-format", "mp4/mkv",
          ),
        )
      }

    options += FormatOption(
      title = "সেরা অডিও (MP3)",
      detail = "FFmpeg দিয়ে MP3-তে রূপান্তর",
      ytArgs = listOf("-x", "--audio-format", "mp3", "--audio-quality", "0"),
    )

    return options
  }

  fun sanitizeError(e: Throwable): String {
    val text = e.message ?: e.toString()
    val errors = text.lines().filter { it.startsWith("ERROR") || it.contains("ERROR:") }
    return (errors.ifEmpty { text.lines().filter { it.isNotBlank() }.takeLast(3) })
      .joinToString("\n")
      .take(400)
  }
}
