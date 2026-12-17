# Keep JS interfaces used by the in-app verification WebView.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
