# ChessAssist - Android Chess Analysis Overlay

Real-time chess engine analysis (Stockfish UCI) and human-like move suggestions (Maia Neural Network via TensorFlow Lite) with visual arrow overlays on top of chess applications (Chess.com, Lichess, Chess24, etc.).

## Features

- **Stockfish Integration**: Native C++ Stockfish 16+ compiled via NDK with JNI wrapper
- **Maia Neural Network**: Human-like move predictions using Maia 3 (1100/1500/1900 Elo models) via TensorFlow Lite
- **Visual Overlay**: Floating arrows with cubic Bézier curves, evaluation bar, win percentage
- **Accessibility Service**: Real-time FEN detection from Chess.com, Lichess, Chess24
- **Auto-Play**: Human-like gesture injection with configurable delays and randomization
- **MultiPV Support**: Shows alternative lines with different colored arrows
- **Settings UI**: Comprehensive configuration for engine, overlay, and auto-play

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│              ChessAssist Accessibility Service              │
│  • Monitors WindowContentChange / Node updates              │
│  • Detects FEN from node content / accessibility tree       │
│  • Coordinates move execution via click/swipe gestures      │
└──────────────────────────────┬──────────────────────────────┘
                               ▼
┌─────────────────────────────────────────────────────────────┐
│              ChessAssist Overlay Service                    │
│  • TYPE_APPLICATION_OVERLAY Window                          │
│  • Custom ChessBoardOverlayView (Arrow rendering, Eval bar) │
│  • Settings Panel & Control Toggle                          │
└──────────────────────────────┬──────────────────────────────┘
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                    Engine Manager                           │
│  • Stockfish JNI Wrapper (C++ Stockfish compiled via NDK)   │
│  • Maia TFLite Interpreter (Maia 3 Maia1100/1500/1900)      │
│  • Async UCI job queue and MultiPV parsing                  │
└─────────────────────────────────────────────────────────────┘
```

## Requirements

- Android Studio Koala (2024.1.2) or later
- Android NDK r26+
- JDK 17+
- Gradle 8.5+
- Min SDK: 24 (Android 7.0)
- Target SDK: 34 (Android 14)

## Building

### 1. Download Stockfish Source

```bash
cd ChessAssist
chmod +x download_stockfish.sh
./download_stockfish.sh
```

This downloads Stockfish 16.1 source to `app/src/main/cpp/stockfish/`

### 2. Add Maia TFLite Models

Place the converted Maia 3 `.tflite` models in:
```
app/src/main/assets/models/
├── maia_1100.tflite
├── maia_1500.tflite
└── maia_1900.tflite
```

**Note**: Maia models need to be converted from the original `.mlpackage` or PyTorch format to TensorFlow Lite with input shape `[1, 64, 96]` and outputs for policy (4672 moves) and value (3: win/draw/loss).

### 3. Build APK

```bash
# Debug build
./gradlew assembleDebug

# Release build
./gradlew assembleRelease
```

## Installation & Setup

1. Install the APK on your device
2. Open ChessAssist app
3. Grant **Display over other apps** permission (Settings → Apps → ChessAssist → Display over other apps)
4. Enable **Accessibility Service** (Settings → Accessibility → ChessAssist Analysis → Turn ON)
5. Configure engine/overlay settings as desired

## Usage

1. Open Chess.com, Lichess, or Chess24 app
2. Start a game (live, puzzle, vs bot)
3. ChessAssist overlay appears automatically showing:
   - **Green arrow**: Best move (Stockfish)
   - **Blue arrow**: Second best move (MultiPV)
   - **Purple arrows**: Maia human-like predictions
   - **Evaluation bar**: Right side, white advantage at bottom
   - **Win %**: Top center

## Configuration

### Engine Settings
- **Search Depth**: 1-50 (default 20)
- **ELO Limit**: 0 (unlimited) to 3000
- **Threads**: 1-8 (default 2)
- **Hash Size**: 16-128 MB (default 64)
- **MultiPV Lines**: 1-6 (default 3)

### Maia Settings
- **Model**: Maia 1100 / 1500 / 1900
- **Show Maia Arrows**: Toggle neural network predictions

### Overlay Settings
- **Show Evaluation Bar**: Right side bar
- **Show Win %**: Top center percentage
- **Arrow Thickness**: 2-18 dp
- **Eval Bar Width**: 12-48 dp

### Auto-Play Settings
- **Enable Auto-Play**: Toggle automatic move playing
- **Min/Max Delay**: Human-like delay range (ms)
- **Jitter**: Randomness factor
- **Second Best Prob**: Chance to play 2nd best move
- **Maia Prob**: Chance to play Maia suggestion

## Supported Apps

| App | Package | Detection Method |
|-----|---------|------------------|
| Chess.com | `com.chess` | WebView content descriptions |
| Lichess | `org.lichess` | Piece content descriptions |
| Chess24 | `com.chess24` | Generic board detection |
| Chess King | `com.chessking` | Generic |
| Chessify | `com.softwareschmiede.chess` | Generic |
| ChessBase | `com.chessbase.chessbase` | Generic |
| ChessTempo | `com.chesstempo` | Generic |

## Project Structure

```
ChessAssist/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── cpp/
│   │   │   │   ├── CMakeLists.txt          # NDK build config
│   │   │   │   ├── stockfish_jni.cpp       # JNI wrapper
│   │   │   │   └── stockfish/              # Stockfish source (downloaded)
│   │   │   ├── java/com/chessassist/app/
│   │   │   │   ├── engine/
│   │   │   │   │   ├── StockfishEngine.kt  # Stockfish wrapper
│   │   │   │   │   └── MaiaEngine.kt       # TFLite Maia wrapper
│   │   │   │   ├── overlay/
│   │   │   │   │   ├── ChessBoardOverlayView.kt  # Custom view
│   │   │   │   │   └── OverlayService.kt         # Overlay service
│   │   │   │   ├── accessibility/
│   │   │   │   │   └── ChessAccessibilityService.kt  # FEN detection
│   │   │   │   ├── autoplay/
│   │   │   │   │   └── AutoPlayManager.kt    # Gesture injection
│   │   │   │   ├── settings/
│   │   │   │   │   ├── SettingsManager.kt    # DataStore settings
│   │   │   │   │   └── SettingsActivity.kt   # Settings UI
│   │   │   │   ├── ChessAssistApplication.kt
│   │   │   │   └── BootReceiver.kt
│   │   │   ├── assets/models/                # Maia .tflite models
│   │   │   ├── res/
│   │   │   │   ├── layout/activity_settings.xml
│   │   │   │   ├── values/strings.xml, colors.xml, themes.xml
│   │   │   │   └── xml/accessibility_service_config.xml
│   │   │   └── AndroidManifest.xml
│   │   └── build.gradle.kts
│   ├── proguard-rules.pro
│   └── build.gradle.kts
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/wrapper/gradle-wrapper.properties
├── download_stockfish.sh
└── README.md
```

## Developing

### Adding New Chess App Support

1. Add package name to `accessibility_service_config.xml`
2. Add detection logic in `ChessAccessibilityService.kt`:
   ```kotlin
   "com.newapp" -> detectNewApp(root)
   ```
3. Implement `detectNewApp()` returning `BoardInfo`

### Converting Maia Models

```python
# Example conversion script (conceptual)
import torch
import tensorflow as tf

# Load Maia PyTorch model
model = torch.load("maia_1500.pt")

# Convert to TFLite
converter = tf.lite.TFLiteConverter.from_keras_model(tf_model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]
tflite_model = converter.convert()

with open("maia_1500.tflite", "wb") as f:
    f.write(tflite_model)
```

## Troubleshooting

### Overlay not appearing
- Check "Display over other apps" permission
- Ensure OverlayService is running (Settings → Start Overlay)
- Check logcat for `OverlayService` tags

### No FEN detected
- Enable Accessibility Service
- Check supported app package names
- Verify app is in foreground
- Check logcat for `ChessAccessibility` tags

### Engine not responding
- Verify Stockfish compiled correctly (check `libchessassist_jni.so` in APK)
- Check NDK build logs
- Ensure JNI methods match Kotlin declarations

### Maia model not loading
- Verify `.tflite` files in `assets/models/`
- Check model input/output shapes match `[1, 64, 96]` / `[1, 4672]` + `[1, 3]`
- Check logcat for `MaiaEngine` tags

## License

This project is for educational purposes. Stockfish is GPLv3. Maia models are CC-BY-NC 4.0. TensorFlow Lite is Apache 2.0.

## Credits

- [Stockfish](https://stockfishchess.org/) - Chess engine
- [Maia Chess](https://maia.chess/) - Human-like neural networks
- [TensorFlow Lite](https://www.tensorflow.org/lite) - On-device ML
- [Android Accessibility Service](https://developer.android.com/guide/topics/ui/accessibility/services) - System integration