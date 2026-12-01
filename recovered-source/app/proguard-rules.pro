# Keep Room entities, Hilt entry points, and SQLite contract classes intact under R8
-keepclassmembers class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement

