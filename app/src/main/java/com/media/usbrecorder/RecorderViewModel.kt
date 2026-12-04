package com.media.usbrecorder

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.media.usbrecorder.audio.InputDevice
import com.media.usbrecorder.audio.UsbAudioDevices
import com.media.usbrecorder.data.Recording
import com.media.usbrecorder.data.WavFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class RecorderViewModel(app: Application) : AndroidViewModel(app) {

    private val _inputs = MutableStateFlow<List<InputDevice>>(emptyList())
    val inputs: StateFlow<List<InputDevice>> = _inputs.asStateFlow()

    private val _selectedId = MutableStateFlow(-1)
    val selectedId: StateFlow<Int> = _selectedId.asStateFlow()

    private val _recordings = MutableStateFlow<List<Recording>>(emptyList())
    val recordings: StateFlow<List<Recording>> = _recordings.asStateFlow()

    private val _usbConnected = MutableStateFlow(false)
    val usbConnected: StateFlow<Boolean> = _usbConnected.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _playingId = MutableStateFlow<String?>(null)
    val playingId: StateFlow<String?> = _playingId.asStateFlow()

    private val _playPosition = MutableStateFlow(0f)
    val playPosition: StateFlow<Float> = _playPosition.asStateFlow()

    private var player: MediaPlayer? = null

    init {
        refreshDevices()
        refreshRecordings()
        viewModelScope.launch {
            while (true) {
                delay(1000)
                if (RecorderState.state.value.revision != lastRevision) {
                    lastRevision = RecorderState.state.value.revision
                    refreshRecordings()
                }
            }
        }
    }

    private var lastRevision = 0

    fun refreshDevices() {
        val ctx = getApplication<Application>()
        val list = UsbAudioDevices.listInputs(ctx)
        _inputs.value = list
        _usbConnected.value = list.any { it.isUsb }
        val usb = list.filter { it.isUsb }
        if (_selectedId.value !in usb.map { it.id }) {
            _selectedId.value = usb.firstOrNull()?.id ?: -1
        }
        if (usb.isEmpty()) {
            becomeToast("Input USB tidak terdeteksi. Sambungkan audio interface / sound card lewat OTG.")
        }
    }

    fun select(id: Int) = run { _selectedId.value = id }

    fun refreshRecordings() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            _recordings.value = WavFiles.list(ctx)
        }
    }

    fun startRecording() {
        val ctx = getApplication<Application>()
        val id = _selectedId.value
        if (id < 0) {
            becomeToast("Pilih input USB terlebih dahulu. Mikrofon internal sengaja tidak dipakai.")
            return
        }
        val device = UsbAudioDevices.findById(ctx, id)
        if (device == null || !device.isUsb) {
            becomeToast("Perangkat USB tidak lagi tersedia. Colok ulang lalu muat ulang daftar.")
            return
        }
        stopPlayback()
        val intent = Intent(ctx, RecorderService::class.java).apply {
            action = "start"
            putExtra("device", id)
        }
        try { ctx.startForegroundService(intent) } catch (e: Exception) { becomeToast("Tidak dapat memulai layanan. Buka aplikasi dan periksa izin mikrofon: ${e.message}") }
    }

    private fun send(action: String) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, RecorderService::class.java).setAction(action)
        ctx.startService(intent)
    }

    fun pauseRecording() = send("pause")
    fun resumeRecording() = send("resume")
    fun stopRecording() = send("stop")

    fun rename(recording: Recording, newName: String) {
        val result = WavFiles.rename(recording.file, newName)
        becomeToast(if (result == null) "Ganti nama gagal. Nama kosong atau sudah dipakai." else "Nama diperbarui")
        refreshRecordings()
    }

    fun delete(recording: Recording) {
        if (_playingId.value == recording.file.absolutePath) stopPlayback()
        val ok = WavFiles.delete(recording.file)
        becomeToast(if (ok) "Rekaman dihapus" else "Gagal menghapus rekaman")
        refreshRecordings()
    }

    fun share(recording: Recording) {
        val ctx = getApplication<Application>()
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", recording.file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/x-wav"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, "Bagikan ${recording.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            becomeToast("Gagal berbagi: ${e.message}")
        }
    }

    fun shareTarget(recording: Recording): android.net.Uri =
        FileProvider.getUriForFile(getApplication(), "${getApplication<Application>().packageName}.files", recording.file)

    fun export(recording: Recording, target: android.net.Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val ok = try {
                ctx.contentResolver.openOutputStream(target)?.use { out ->
                    recording.file.inputStream().use { it.copyTo(out) }
                } != null
            } catch (_: Exception) {
                false
            }
            becomeToast(if (ok) "WAV diekspor" else "Ekspor gagal")
        }
    }

    fun togglePlayback(recording: Recording) {
        if (_playingId.value == recording.file.absolutePath) {
            stopPlayback(); return
        }
        stopPlayback()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(recording.file.absolutePath)
            mp.prepare()
            mp.setOnCompletionListener { stopPlayback() }
            mp.start()
            player = mp
            _playingId.value = recording.file.absolutePath
            trackProgress()
        } catch (e: Exception) {
            becomeToast("Tidak bisa memutar: ${e.message}")
        }
    }

    private fun trackProgress() {
        viewModelScope.launch {
            while (player?.isPlaying == true) {
                val mp = player
                if (mp == null || mp.duration <= 0) break
                _playPosition.value = mp.currentPosition.toFloat() / mp.duration
                delay(200)
            }
        }
    }

    fun stopPlayback() {
        player?.let { runCatching { it.stop(); it.release() } }
        player = null
        _playingId.value = null
        _playPosition.value = 0f
    }

    fun currentFileOf(recording: Recording): File = recording.file

    private fun becomeToast(msg: String) {
        _toast.value = msg
    }

    fun consumeToast() {
        _toast.value = null
    }

    override fun onCleared() {
        stopPlayback()
        super.onCleared()
    }
}
