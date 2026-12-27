# SquidCloud native — keep serialization + Compose entry points.
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault

# kotlinx.serialization generated serializers
-if @kotlinx.serialization.Serializable class *
-keepclassmembers class <1> {
    static <1>* serializer(...);
}
-keepclassmembers class * {
    *** Companion;
}
-keepclassmembers class **$$serializer { *; }

-keep class live.squidcloud.app.MainActivity { *; }
