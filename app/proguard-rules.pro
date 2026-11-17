# smbj uses optional dependencies resolved reflectively / not present on Android.
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-dontwarn sun.security.**
-dontwarn org.slf4j.**
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
