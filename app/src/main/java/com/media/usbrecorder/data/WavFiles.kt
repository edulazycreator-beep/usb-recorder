package com.media.usbrecorder.data

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Metadata satu file rekaman WAV di penyimpanan privat aplikasi. */
data class Recording(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val bits: Int,
    val modified: Long
) {
    val durationLabel: String
        get() {
            val total = (durationMs / 1000).coerceAtLeast(0)
            return "%02d:%02d".format(total / 60, total % 60)
        }

    val sizeLabel: String
        get() = when {
            sizeBytes >= 1024L * 1024L -> "%.1f MB".format(sizeBytes / 1048576.0)
            sizeBytes >= 1024L -> "%d KB".format(sizeBytes / 1024)
            else -> "$sizeBytes B"
        }

    val formatLabel: String
        get() = "${sampleRate / 1000f} kHz • ${if (channels == 1) "Mono" else "Stereo"} • PCM$bits"
}

object WavFiles {

    fun folder(context: Context): File = File(context.filesDir, "recordings").apply { mkdirs() }

    fun list(context: Context): List<Recording> =
        folder(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".wav", true) }
            ?.map { it.toRecording() }
            ?.sortedByDescending { it.modified }
            ?: emptyList()

    fun rename(file: File, newName: String): File? {
        val safe = newName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (safe.isBlank()) return null
        val target = File(file.parentFile, if (safe.endsWith(".wav", true)) safe else "$safe.wav")
        if (target.exists()) return null
        return if (file.renameTo(target)) target else null
    }

    fun delete(file: File): Boolean = file.delete()

    private fun File.toRecording(): Recording {
        var rate = 48000
        var channels = 2
        var bits = 16
        var dataSize = 0L
        try {
            RandomAccessFile(this, "r").use { raf ->
                val header = ByteArray(44)
                if (raf.read(header) == 44) {
                    val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                    channels = buf.getShort(22).toInt().coerceAtLeast(1)
                    bits = buf.getShort(34).toInt().takeIf { it in listOf(16,24) } ?: 16
                    rate = buf.getInt(24).coerceAtLeast(8000)
                    dataSize = buf.getInt(40).toLong() and 0xFFFFFFFFL
                    if (dataSize == 0L) dataSize = (raf.length() - 44).coerceAtLeast(0)
                }
            }
        } catch (_: Exception) {
        }
        val duration = if (rate > 0 && channels > 0) dataSize * 1000 / (rate.toLong() * channels * (bits/8)) else 0L
        return Recording(this, name, length(), duration, rate, channels, bits, lastModified())
    }
}
