# Aturan proyek untuk AI agent

- Bahasa & UI: Kotlin + Jetpack Compose + Material 3. Jangan memakai XML layout atau AppCompat.
- Package: `com.media.usbrecorder`. Kode di `app/src/main/java/zzpkg/zzapp/zzname/` (layar di `ui/`).
- Versi terkunci (sudah terbukti build): AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, Gradle 8.10.2. Jangan diubah tanpa alasan kuat.
- Tambah dependency hanya di `app/build.gradle.kts` dengan versi yang pasti ada di Maven Central/Google.
- Hindari kapt/ksp (Room, Hilt) kecuali benar-benar diperlukan; untuk data sederhana pakai SharedPreferences/DataStore.
- Setiap perubahan harus tetap lolos build GitHub Actions (`.github/workflows/android.yml`). Cek dengan github_actions_status setelah commit.
- Ubah file yang sudah ada dengan edit kecil (github_edit_file), bukan menulis ulang seluruh file.
