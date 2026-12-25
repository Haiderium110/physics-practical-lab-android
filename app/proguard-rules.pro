# Keep JavaScriptInterface methods exposed to the bundled WebView page
-keepattributes JavascriptInterface
-keepclassmembers class edu.comsats.physicslab.MainActivity$AndroidBridge {
    @android.webkit.JavascriptInterface <methods>;
}
