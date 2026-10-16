# Release builds are shrunk and obfuscated by R8. Room, WorkManager, OkHttp, kotlinx.serialization and Compose ship their own keep
# rules; what is here is only what this app needs on top of those.

# Crash reports from Google Play: keep the file names and line numbers, which the mapping file turns back into readable ones
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization finds the generated serializer of each @Serializable class (settings, backup manifest, notes) by name
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.naryzach.pocketstudio.** {
    *** Companion;
}
-keepclasseswithmembers class com.naryzach.pocketstudio.** {
    kotlinx.serialization.KSerializer serializer(...);
}
