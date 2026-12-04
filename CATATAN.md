# USB Recorder
## Tujuan
Studio rekaman input USB OTG tanpa fallback diam-diam ke mikrofon internal. Kotlin/Compose Material3, Android 8+ (SDK26), target35.
## Struktur
- audio/UsbAudioDevices.kt: identifikasi input USB
- RecorderService.kt: foreground microphone service, routing, PCM16 WAV, pause/resume/stop, level peak, partial wake lock
- RecorderViewModel.kt: StateFlow, file operations & MediaPlayer
- data/WavFiles.kt: metadata dan operasi file
- ui/: dark studio UI; MainActivity: izin
## Build
Gradle 8.10.2, JDK17, Android SDK35. `gradle assembleRelease`. Runner `build_android(path=".",variant="release")`. APK release ditandatangani runner.
## Keputusan
48k stereo → mono → 44.1k stereo → mono pada inisialisasi format. Memakai UNPROCESSED, tidak menjamin bit-perfect/native rate. TYPE_USB_DEVICE/HEADSET/ACCESSORY didukung bila source audio. setPreferredDevice + actual routedDevice sebelum/sesudah pembacaan + routing callback; stop saat USB lepas/rute salah. Buffer awal dibuang. API Android tidak menjamin asal per sampel saat transisi routing.
File privat, SAF export dan FileProvider share; uninstall menghapus arsip. Pause tetap membaca dan membuang audio agar jalur terpantau. Maks WAV <4 GiB. Partial wake lock 12 jam (batas WAV stereo48k sekitar 6.2 jam). Tidak ada login/server. Notifikasi opsional melalui tombol terpisah; izin mikrofon wajib bahkan USB.
Header diperbarui setiap detik; `.part` tersembunyi dari arsip, belum ada recovery UI bila proses dibunuh paksa. Foreground service bukan jaminan anti-force-stop/vendor battery killer. Playback lokal sederhana, bukan background playback service. Meter hanya saat merekam.
## Verifikasi
Build release runner sukses; tinjauan QA kritis sudah diperbaiki. Tidak ada perangkat USB/emulator audio untuk uji fisik; routing, kualitas audio, layar mati, disconnect, izin OS dan playback wajib diuji pada HP.
## Langkah berikutnya
Uji USB class-compliant OTG dengan HP nyata, daya/powered hub, deny permission, Android14/15 foreground policy, pause/stop/disconnect, share/export, header WAV. Tambah recovery file parsial serta instrumented UI tests sebelum publikasi Play Store.
## Pelajaran
- getApplication<Context>() tidak valid → AndroidViewModel membatasi tipe Application → ganti generic Application.
- Nama detik bisa bentrok → gunakan createTempFile unik, kosongkan file, periksa rename final.
- setPreferredDevice bukan bukti rute → cek actual route sebelum/sesudah read + listener fail-closed.
## Status akhir
APK release runner sukses (11 MB, signer CN=9droid Runner, SHA-256 ea62fef7…816c). GitHub Actions run 47291212223 HIJAU (3m47s), artifact app-debug. Repo: github.com/edulazycreator-beep/usb-recorder.
