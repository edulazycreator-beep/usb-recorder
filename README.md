# USB Recorder — Studio Pro 2.0
Kotlin / Jetpack Compose Material3, Android 8+, USB-only recording with foreground service.

- WAV PCM16 or packed PCM24 little-endian; 44.1, 48, 96 kHz; mono/stereo.
- PCM24 requires Android 12/API31+ and a supported USB/AudioRecord format. Unsupported selections fail closed, never silently switch format or microphone.
- Real audio peak-envelope waveform, post-gain dBFS meter and CLIP hold; digital gain −24…+12 dB applied to saved PCM.
- Animated recording indicator, pause/resume, storage/RIFF remaining-time estimate, conservative <4GiB data cap.
- Private archive, playback, rename/delete, share and SAF export. Uninstall deletes private recordings.

Digital gain cannot repair hardware clipping. CLIP flags input full scale or output saturation, not every possible hardware distortion. Android may resample/process audio: AudioRecord/WAV format is not a native/bit-perfect hardware guarantee. USB route checks cannot prove per-sample provenance during a routing transition.

Build: JDK17, Gradle8.10.2, AndroidSDK35: `gradle compileDebugKotlin`, then `gradle assembleRelease`. CI produces debug APK artifacts. Runner release is signed for updates.

Verified: Kotlin compilation and release build. No physical USB soundcard or audio-quality testing was performed. Test device routing/disconnect, PCM24/96kHz, screen-off, permissions and playback on real hardware before production use. Partial `.part` recordings are hidden and have no recovery UI.
