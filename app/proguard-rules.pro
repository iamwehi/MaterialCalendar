# Glance draws the widget with WorkManager, and all of these are created by name.
# The rules that come with the libraries keep the classes, but not their constructors.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
