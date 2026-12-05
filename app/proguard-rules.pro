# Stockfish JNI
-keep class com.chessassist.app.engine.StockfishEngine { *; }

# TensorFlow Lite
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Kotlin Coroutines
-keep class kotlinx.coroutines.** { *; }

# Room
-keep class androidx.room.** { *; }
-keep class com.chessassist.app.data.** { *; }

# DataStore
-keep class androidx.datastore.** { *; }

# Material Components
-keep class com.google.android.material.** { *; }

# Keep annotations
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# Keep native methods
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep JNI classes
-keep class com.chessassist.app.engine.** { *; }
-keep class com.chessassist.app.overlay.** { *; }
-keep class com.chessassist.app.accessibility.** { *; }
-keep class com.chessassist.app.autoplay.** { *; }
-keep class com.chessassist.app.settings.** { *; }

# Prevent obfuscation of accessibility service
-keep public class com.chessassist.app.accessibility.ChessAccessibilityService

# Prevent obfuscation of overlay service
-keep public class com.chessassist.app.overlay.OverlayService

# Prevent obfuscation of settings activity
-keep public class com.chessassist.app.settings.SettingsActivity

# Prevent obfuscation of application class
-keep public class com.chessassist.app.ChessAssistApplication

# Prevent obfuscation of boot receiver
-keep public class com.chessassist.app.BootReceiver