package com.media.usbrecorder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.media.usbrecorder.ui.AppTheme
import com.media.usbrecorder.ui.HomeScreen

class MainActivity : ComponentActivity() {
    private val model: RecorderViewModel by viewModels()
    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) model.startRecording() else android.widget.Toast.makeText(this, "Izin mikrofon diperlukan untuk USB AudioRecord. Aktifkan di Setelan aplikasi jika ditolak permanen.", android.widget.Toast.LENGTH_LONG).show()
    }
    private val notificationRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                HomeScreen(model, onStart = {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        model.startRecording()
                    } else micRequest.launch(Manifest.permission.RECORD_AUDIO)
                }, onAskNotifications = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                })
            }
        }
    }
    override fun onResume() {
        super.onResume()
        model.refreshDevices()
        model.refreshRecordings()
    }
}
