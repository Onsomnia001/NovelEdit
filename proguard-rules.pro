-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlin.** { *; }

-keep class com.example.novelconverter.MainKt { *; }
-keep class com.example.novelconverter.MainWindow { *; }

-keepclassmembers class javax.swing.** { *; }
-keepclassmembers class java.awt.** { *; }

-dontwarn kotlin.**
-dontwarn java.awt.**
-dontwarn javax.swing.**