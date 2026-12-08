# Razorpay checkout
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-keepattributes JavascriptInterface
-keepattributes *Annotation*
-dontwarn com.razorpay.**
-keep class com.razorpay.** { *; }
-optimizations !method/inlining/
-keepclasseswithmembers class * { public void onPayment*(...); }

# kotlinx.serialization models
-keepattributes InnerClasses
-keep,includedescriptorclasses class com.parichayam.cafe.**$$serializer { *; }
-keepclassmembers class com.parichayam.cafe.** { *** Companion; }
-keepclasseswithmembers class com.parichayam.cafe.** { kotlinx.serialization.KSerializer serializer(...); }

# Firebase models are mapped manually (no reflection), nothing extra needed.
-dontwarn proguard.annotation.**
