# JNA inspects Structure fields, Callback methods, and Library interfaces by reflection.
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    <fields>;
    <init>(...);
}
-keep class * implements com.sun.jna.Callback { *; }
-keep class * implements com.sun.jna.Library { *; }
-dontwarn java.awt.**
-dontwarn javax.swing.**

# UniFFI-generated bindings, JNA structures, and callback implementations.
-keep class app.pinnace.core.ffi.** { *; }
