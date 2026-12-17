# The WebView shell has no JavaScript bridge.
# JNI entry points are referenced by name from libnative-lib.so and must stay in the APK.
-keep class cn.openwtu.ichaoxingboard.NodeRunner { *; }
