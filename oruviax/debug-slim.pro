# The instrumented glass checks identify the native and fallback views by name.
-keepnames class com.mi.couiopen17.ChromeNativeGlassView
-keepnames class com.mi.couiopen17.ChromeBuiltinMaterialView
-keepnames class com.mi.couiopen17.CouiOpen17AppBarBlurView
# The instrumentation APK subclasses the application to isolate onboarding and root checks.
-keep class com.mi.oruviax.access.OruviaApplication { *; }
