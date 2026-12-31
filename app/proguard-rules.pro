# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.marea.**$$serializer { *; }
-keepclassmembers class com.marea.** {
    *** Companion;
}
-keepclasseswithmembers class com.marea.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# WorkManager instancia los workers por nombre de clase guardado en su BD
-keep class com.marea.notifications.*Worker { *; }
-keep class com.marea.notifications.MareaNotificationActionReceiver { *; }
-keep class * extends androidx.work.ListenableWorker { *; }
-dontwarn androidx.work.**

# Respaldo Drive y receptores del sistema (instanciados por nombre)
-keep class com.marea.backup.*Worker { *; }
-keep class com.marea.notifications.MareaBootReceiver { *; }
-keep class com.marea.notifications.MareaAlarmReceiver { *; }
-dontwarn com.google.android.gms.**
