package com.media.usbrecorder.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.media.usbrecorder.RecorderState
import com.media.usbrecorder.RecorderViewModel
import com.media.usbrecorder.audio.InputDevice
import com.media.usbrecorder.data.Recording
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

@Composable
fun HomeScreen(model: RecorderViewModel = viewModel(), onStart: () -> Unit = {}, onAskNotifications: () -> Unit = {}) {
    val context = LocalContext.current
    val inputs by model.inputs.collectAsStateWithLifecycle()
    val selectedId by model.selectedId.collectAsStateWithLifecycle()
    val recordings by model.recordings.collectAsStateWithLifecycle()
    val usbConnected by model.usbConnected.collectAsStateWithLifecycle()
    val message by model.toast.collectAsStateWithLifecycle()
    val playing by model.playingId.collectAsStateWithLifecycle()
    val playProgress by model.playPosition.collectAsStateWithLifecycle()
    val session by RecorderState.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showPicker by remember { mutableStateOf(false) }
    var exportRecording by remember { mutableStateOf<Recording?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) exportRecording?.let { model.export(it, uri) }
        exportRecording = null
    }
    DisposableEffect(context) {
        val manager = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { model.refreshDevices() }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { model.refreshDevices() }
        }
        manager.registerAudioDeviceCallback(callback, null)
        onDispose { manager.unregisterAudioDeviceCallback(callback) }
    }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message!!)
            model.consumeToast()
        }
    }
    val selected = inputs.firstOrNull { it.id == selectedId && it.isUsb }
    Scaffold(containerColor = Ink, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Mint), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.GraphicEq, null, tint = Ink)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("USB RECORDER", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp))
                        Text("FIELD AUDIO STUDIO  /  PCM WAV", style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (usbConnected) Mint else Danger))
                        Spacer(Modifier.width(8.dp))
                        Text(if (usbConnected) "USB INPUT READY" else "USB INPUT OFFLINE", style = MaterialTheme.typography.labelMedium, color = if (usbConnected) Mint else Danger, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { model.refreshDevices() }) { Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Pindai") }
                    }
                    Surface(shape = RoundedCornerShape(18.dp), color = Panel, modifier = Modifier.fillMaxWidth().clickable { showPicker = true }) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Usb, null, tint = Mint)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("SUMBER INPUT", style = MaterialTheme.typography.labelSmall, color = Muted)
                                Text(selected?.name ?: "Tidak ada input USB", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(selected?.typeLabel ?: "Sambungkan via OTG & pindai", style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            Icon(Icons.Default.KeyboardArrowDown, "Pilih input", tint = Muted)
                        }
                    }
                    if (!usbConnected) Text("Input internal tidak dipakai. Sambungkan USB audio interface/sound card yang didukung Android USB host.", style = MaterialTheme.typography.bodySmall, color = Danger)
                }
            }
            item {
                Surface(shape = RoundedCornerShape(24.dp), color = Panel) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("RECORDING DECK", style = MaterialTheme.typography.labelMedium, color = Muted, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            Text(if (session.active) if (session.paused) "● PAUSED" else "● REC" else "STANDBY", color = if (session.active) Danger else Mint, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(formatClock(session.seconds), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Light, color = Color.White)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text("INPUT LEVEL", style = MaterialTheme.typography.labelSmall, color = Muted)
                                Spacer(Modifier.weight(1f))
                                Text(if (session.active) if (session.level > 0f) "%.1f dBFS".format(20 * kotlin.math.log10(session.level)) else "−∞ dBFS" else "— dBFS", style = MaterialTheme.typography.labelSmall, color = Mint)
                            }
                            LinearProgressIndicator(progress = { session.level.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(13.dp).clip(RoundedCornerShape(6.dp)), color = if (session.level > 0.88f) Danger else Mint, trackColor = Color(0xFF303A3D))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { listOf("-∞", "-30", "-18", "-12", "-6", "0").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Muted) } }
                        }
                        if (session.active) Text(session.route.ifBlank { session.message }, color = Muted, style = MaterialTheme.typography.bodySmall)
                        else Text(session.message, color = if (session.message.contains("gagal", true) || session.message.contains("terputus", true)) Danger else Muted, style = MaterialTheme.typography.bodySmall)
                        if (!session.active) {
                            Button(onClick = { onStart() }, enabled = usbConnected, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.FiberManualRecord, null); Spacer(Modifier.width(8.dp)); Text("MULAI REKAM", fontWeight = FontWeight.Bold) }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { if (session.paused) model.resumeRecording() else model.pauseRecording() }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(14.dp)) { Icon(if (session.paused) Icons.Default.PlayArrow else Icons.Default.Pause, null); Spacer(Modifier.width(5.dp)); Text(if (session.paused) "LANJUT" else "JEDA") }
                                Button(onClick = { model.stopRecording() }, modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Ink), shape = RoundedCornerShape(14.dp)) { Icon(Icons.Default.Stop, null); Spacer(Modifier.width(5.dp)); Text("STOP") }
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ARSIP REKAMAN", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("${recordings.size} FILE", style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            if (recordings.isEmpty()) item {
                Surface(shape = RoundedCornerShape(18.dp), color = Panel, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.GraphicEq, null, tint = Muted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Belum ada rekaman", color = Muted)
                        Text("Hasil WAV akan tersimpan di sini", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
            items(recordings, key = { it.file.absolutePath }) { recording ->
                RecordingRow(recording, playing == recording.file.absolutePath, playProgress,
                    onPlay = { if (!session.active) model.togglePlayback(recording) },
                    onRename = { model.rename(recording, it) },
                    onDelete = { model.delete(recording) },
                    onShare = { model.share(recording) },
                    onExport = { exportRecording = recording; exportLauncher.launch(recording.name) })
            }
            item { TextButton(onClick = onAskNotifications) { Text("Aktifkan notifikasi kontrol rekaman") } }
            item { Text("WAV PCM16 • disimpan di aplikasi • ekspor melalui folder pilihan atau bagikan file", style = MaterialTheme.typography.labelSmall, color = Muted) }
        }
    }
    if (showPicker) AlertDialog(onDismissRequest = { showPicker = false }, title = { Text("Pilih input USB") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val usb = inputs.filter { it.isUsb }
            if (usb.isEmpty()) Text("Belum ada input USB. Pastikan OTG aktif dan perangkat dikenali Android.")
            usb.forEach { device ->
                Surface(onClick = { model.select(device.id); showPicker = false }, shape = RoundedCornerShape(12.dp), color = if (device.id == selectedId) Mint.copy(alpha = 0.15f) else Color.Transparent) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Usb, null, tint = Mint)
                        Spacer(Modifier.width(8.dp))
                        Column { Text(device.name, fontWeight = FontWeight.Medium); Text("${device.typeLabel} • ID ${device.id}", style = MaterialTheme.typography.bodySmall, color = Muted) }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { showPicker = false }) { Text("Tutup") } })
}

@Composable
private fun RecordingRow(recording: Recording, isPlaying: Boolean, progress: Float, onPlay: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit, onShare: () -> Unit, onExport: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var name by remember(recording.name) { mutableStateOf(recording.name.removeSuffix(".wav")) }
    Surface(shape = RoundedCornerShape(18.dp), color = Panel) {
        Column {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A3E31)).clickable { onPlay() }, contentAlignment = Alignment.Center) { Icon(if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, "Putar", tint = Mint) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(recording.name.removeSuffix(".wav"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${recording.durationLabel}  •  ${recording.sizeLabel}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Text(recording.formatLabel, style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                Box { IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Opsi rekaman", tint = Muted) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Ganti nama") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; rename = true })
                        DropdownMenuItem(text = { Text("Bagikan WAV") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = { menu = false; onShare() })
                        DropdownMenuItem(text = { Text("Ekspor ke folder…") }, leadingIcon = { Icon(Icons.Default.FileUpload, null) }, onClick = { menu = false; onExport() })
                        DropdownMenuItem(text = { Text("Hapus") }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = Danger) }, onClick = { menu = false; delete = true })
                    }
                }
            }
            if (isPlaying) LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(3.dp), color = Mint)
        }
    }
    if (rename) AlertDialog(onDismissRequest = { rename = false }, title = { Text("Ganti nama rekaman") }, text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nama file") }) }, confirmButton = { TextButton(onClick = { onRename(name); rename = false }) { Text("Simpan") } }, dismissButton = { TextButton(onClick = { rename = false }) { Text("Batal") } })
    if (delete) AlertDialog(onDismissRequest = { delete = false }, title = { Text("Hapus rekaman?") }, text = { Text("${recording.name} akan dihapus secara permanen.") }, confirmButton = { TextButton(onClick = { onDelete(); delete = false }) { Text("Hapus", color = Danger) } }, dismissButton = { TextButton(onClick = { delete = false }) { Text("Batal") } })
}

private fun formatClock(seconds: Long): String = "%02d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60)
