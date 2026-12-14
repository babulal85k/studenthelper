# StudentHelper R8 Optimization Rules (tight, targeted keeps only — no broad package-wide rules)

# Keep Kotlinx Serialization generated serializers & companion serializer() entry points
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class **
-keep class <1>$Companion {
    public kotlinx.serialization.KSerializer serializer(...);
}

# PdfBox-Android optional JPEG2000 & desktop/logging classes
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
-dontwarn org.apache.commons.logging.**
-dontwarn org.bouncycastle.**
-dontwarn javax.xml.**
-dontwarn java.awt.**
