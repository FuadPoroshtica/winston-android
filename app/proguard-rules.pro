# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class lo.cafe.winston.**$$serializer { *; }
-keepclassmembers class lo.cafe.winston.** { *** Companion; }
-keepclasseswithmembers class lo.cafe.winston.** { kotlinx.serialization.KSerializer serializer(...); }

# commonmark
-dontwarn org.commonmark.**
-keep class org.commonmark.** { *; }

# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
