# GeissDrop — Mobile MilkDrop / Geiss Music Player & Live Wallpaper

**GeissDrop** is a native Android music player and real-time visualizer that ports the open-source **Geiss / MilkDrop** engine to mobile using **Kotlin**, **Jetpack Compose**, and **OpenGL ES 2.0**.

---

## Key Features

- **OpenGL ES 2.0 Geiss / MilkDrop Pipeline**
  - Dual ping-pong Framebuffer Object (FBO) feedback warp mesh (`20×16`) with GPU spatial warp fields, `decay`, `zoomexp`, `darken_center`, inner/outer borders (`ib_*`, `ob_*`), and motion vectors (`mv_*`).
  - Compiled `ns-eel` AST expression engine (`MilkExpressionCompiler`) supporting `per_frame_init`, `per_frame`, `per_pixel`, custom waves (`wavecode_0..3`), and custom shapes (`shapecode_0..3`).
  - 8 built-in waveform modes + composite post-processing (`fGammaAdj`, video echo orientation flips, `bBrighten`, `bDarken`, `bSolarize`, `bInvert`) with smooth preset crossfading.
- **AI Preset Generator (Firebase AI Logic + Gemini)**
  - Describe any visual mood or beat-reactive effect directly inside the Preset Library to generate a valid, compiled `.milk` preset via **Gemini 3.8 Flash** (`Firebase.ai` + App Check).
- **Hybrid Real-Time Audio Engine & 512-Point FFT**
  - Play local device audio files (`.mp3`, `.wav`, `.flac`, `.ogg`, `.m4a`, `.aac`) decoded to stereo PCM via `MediaExtractor` + `MediaCodec`, or play 6 built-in real-time 44.1 kHz DSP synthesizer tracks.
  - Precomputed Radix-2 Cooley-Tukey FFT feeds `bass`, `mid`, `treb`, and smoothed `*_att` baselines with zero audio-recording permissions required.
- **Background 1-by-1 `.zip` Archive Unpacking**
  - Import `.zip` packs containing `.milk` presets and/or audio files; entries stream sequentially on a background coroutine and appear live in the Preset Browser and Music Queue as each file unpacks.
- **Android Live Wallpaper API (`WallpaperService`)**
  - Set GeissDrop as an interactive, touch-reactive, offset-aware OpenGL ES Live Wallpaper from the top HUD or Preset Browser.
- **Portrait & Horizontal (Landscape) Adaptive HUD**
  - Automatically switches between a vertical glass transport deck in portrait and a compact single-row horizontal studio console in landscape, respecting `WindowInsets.safeDrawing`.

---

## Building & Testing

This project uses Gradle Kotlin DSL (`compileSdk = 36`, `minSdk = 24`, Java 11).

```bash
# Build debug APK
gradle :app:assembleDebug

# Run JVM & Robolectric unit tests (MilkDrop AST compiler, .milk parser, ZIP unpacker)
gradle :app:testDebugUnitTest
```

Continuous Integration is configured in [`.github/workflows/build.yml`](.github/workflows/build.yml) to restore `debug.keystore`, run `:app:testDebugUnitTest`, assemble the debug APK, and publish build artifacts on every push or pull request.

> **Note on AI Preset Generation:** AI preset generation uses **Firebase AI Logic** (`com.google.firebase:firebase-ai`) protected by **Firebase App Check** (`google-services.json` and `recaptcha_site_key` in `res/values/firebase_applet_config.xml`), requiring no client-side API key in `.env`.

---

## Credits & Upstream Links

- **Ryan Geiss — Geiss & Winamp MilkDrop**: Original creator of the Geiss plugin, MilkDrop architecture, and `.milk` equation model — [geisswerks.com/milkdrop](https://www.geisswerks.com/milkdrop/)
- **projectM Open-Source Visualizer**: Cross-platform open-source MilkDrop engine and preset community — [github.com/projectM-visualizer/projectm](https://github.com/projectM-visualizer/projectm)
- **Android WallpaperService API**: Official Android Live Wallpaper service documentation — [developer.android.com/reference/android/service/wallpaper/WallpaperService](https://developer.android.com/reference/android/service/wallpaper/WallpaperService)
- **Firebase AI Logic for Android**: Gemini SDK & App Check integration — [firebase.google.com/docs/ai-logic](https://firebase.google.com/docs/ai-logic)
- **Built-in Preset Inspirations**: Inspired by classic presets from Ryan Geiss, Rovastar, Flexi, Zylot, and Krash.
