# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kz.siva.app.** {
    *** Companion;
}
-keepclasseswithmembers class kz.siva.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class kz.siva.app.**$$serializer { *; }
# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Ktor / coroutines
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-keep class kz.siva.app.data.** { *; }
