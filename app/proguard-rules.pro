# kotlinx.serialization: conserva los serializadores generados
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.jamonete.aediles.** {
    *** Companion;
}
-keepclasseswithmembers class com.jamonete.aediles.** {
    kotlinx.serialization.KSerializer serializer(...);
}
