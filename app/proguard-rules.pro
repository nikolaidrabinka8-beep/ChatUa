# Room и Compose приносят собственные consumer-правила.

-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Міст JS ↔ Android для міні-гри «Ялинка»
-keepclassmembers class com.chatua.app.ui.game.GameBridge {
    @android.webkit.JavascriptInterface <methods>;
}
