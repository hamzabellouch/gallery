# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in the Android SDK proguard-android-optimize.txt
# You can edit the include flags and the other lines as needed.

# Keep Gallery Application & Data Models
-keep class com.tkno.gallery.data.model.** { *; }
-keep class com.tkno.gallery.GalleryApplication { *; }
-keep class com.tkno.gallery.App { *; }
