# Room keeps its generated implementations; entities/DAOs are referenced by name.
-keep class com.razmera.locator.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**
# Kotlin coroutines / Compose are R8-safe; keep enum names used in payloads.
-keepclassmembers enum * { *; }
