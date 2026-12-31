# K-POP Library release rules (keep data entities and JSON models)
-keep class com.kpoplibrary.data.** { *; }

# OkHttp optional TLS providers referenced at runtime
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep annotations used by Room, Kotlin metadata and JSON serialization
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
