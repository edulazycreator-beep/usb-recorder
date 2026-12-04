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

## Riwayat
- 2026-12-04 07:46: Buatkan saya aplikasi android
- 2026-12-04 07:56: Kembangkan apalagi di UI nya?
- 2026-12-04 08:00: lanjutkan
- 2026-12-04 08:01: masukan 24 bit /96khz

## Studio Pro 2.0.0 (versionCode 2)
- Selector persisten 44.1/48/96 kHz, mono/stereo, PCM16/PCM24 packed. PCM24 memerlukan API31 (konstanta bukan tersedia pada API26); Android8–11 tetap PCM16. Tidak ada fallback format otomatis: validasi advertised capabilities jika tersedia, inisialisasi dan actual AudioRecord format harus sesuai. Ini menggantikan urutan fallback lama.
- Capture buffer direct dipakai ulang; decode signed native-endian PCM16/24, gain −24…+12 dB, saturasi dan tulis little-endian WAV. Gain bukan preamp, tidak memulihkan clipping hardware. API Android mungkin resampling; tidak mengklaim native/bit-perfect.
- Meter post-gain dBFS, CLIP input full-scale/output saturation hold 1.5s, waveform envelope peak audio nyata 96 blok (bukan sinyal sintetis), animasi recording ring, estimasi ruang/RIFF dengan cadangan 16MiB. CLIP bukan detektor seluruh jenis distorsi hardware.
- RIFF data dibatasi 0xFFFFFF00 byte, final odd-length PCM24 mono ditambah pad yang tidak dihitung pada data-size; header rate/byte-rate/block-align/bits/duration arsip mengikuti format.
- Routing fail-closed tetap sebelum/sesudah read dan callback. Nonblocking read polling 5ms dengan timeout 3s menjaga stop/disconnect tidak menunggu blocking read. Pause membaca tanpa menulis. Foreground, arsip, rename/delete, playback/share/SAF dipertahankan.
- QA statis: tidak ada blocker; perbaikan polling read, pemilihan ulang perangkat setelah sesi, dan konsistensi estimasi diterapkan.
- Verifikasi: compileDebugKotlin sukses setelah integrasi/perbaikan; runner assembleRelease sukses, APK 11MB. Belum diuji soundcard fisik/emulator/UI screenshot. Uji 24/96, disconnect/stop, playback PCM24 pada perangkat, route transitions dan layar mati masih wajib.

## Pelajaran tambahan
- PCM24_PACKED tersedia API31, bukan minSDK26 → gate di service/ViewModel/UI dan fail-closed sebelum membangun AudioRecord.
- PCM24 mono dapat menghasilkan data ganjil → tambahkan padding final dan hitung RIFF size terpisah dari data size.
- Blocking read berisiko menunda stop saat HAL macet → nonblocking polling dengan timeout/cancellation.
- Shell tidak memiliki alias python → gunakan python3 sebelum compile; error kontrak Session hilang setelah patch benar-benar dijalankan.
