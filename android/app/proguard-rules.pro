# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# --- Styleland (1.1.1: R8 açıldı) ---
# Kilitlenme raporlarında satır numarası kalsın (mapping.txt Play'e yüklenir)
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile
# Kendi sınıflarımız: Capacitor eklentileri (@CapacitorPlugin / @PluginMethod yansıma ile çağrılır), etkinlikler, alıcılar
-keep class app.styleland.social.** { *; }
# Capacitor köprüsü ve WebView JavaScript arayüzü
-keep class com.getcapacitor.** { *; }
-keep @com.getcapacitor.annotation.CapacitorPlugin public class * { *; }
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
# Uygulama kapalıyken bildirim (UnifiedPush + gömülü FCM dağıtıcısı)
-keep class org.unifiedpush.** { *; }
-dontwarn org.unifiedpush.**
-dontwarn com.google.firebase.**
