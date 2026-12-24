# Shizuku starts the grant/package service in its own process by class name, through a no-arg constructor.
-keep class io.github.raghavsatyadev.wardenplus.GrantUserService { public <init>(); }
-keep class io.github.raghavsatyadev.wardenplus.IGrantService { *; }
-keep class io.github.raghavsatyadev.wardenplus.IGrantService$* { *; }
-keepclassmembers enum io.github.raghavsatyadev.wardenplus.SettingTable { *; }
-keepclassmembers enum io.github.raghavsatyadev.wardenplus.AppHideMode { *; }

-renamesourcefileattribute SourceFile

-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
