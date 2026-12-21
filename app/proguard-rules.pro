# FoldLedger ProGuard / R8 Rules (M0 Skeleton)
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.* <fields>;
    @androidx.room.* <methods>;
}
# The optional provider is located by its META-INF/services descriptor.
-keep interface com.foldledger.app.core.ai.RuntimeFactory { *; }
-keep class com.foldledger.app.core.ai.LiteRtFactory { public <init>(); }
# The 0.19.0 AAR has no consumer rules for its JNI callbacks.
-keep class com.google.ai.edge.litertlm.** { *; }
