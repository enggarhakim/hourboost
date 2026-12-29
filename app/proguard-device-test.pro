# Used only with -PtestRelease. The tests share classes with the app and call a few more functions
# than it does. Protobuf and Bouncy Castle stay shrunk, because they are what the tests check.
-keep class id.nggr.hourboost.** { *; }
-keep class kotlin.** { *; }
-keep class androidx.compose.runtime.** { *; }
-keep class androidx.activity.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class okhttp3.** { *; }
-keep class in.dragonbra.javasteam.steam.** { *; }
-keep class in.dragonbra.javasteam.base.** { *; }
-dontwarn **
