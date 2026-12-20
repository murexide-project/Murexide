-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keep class com.seanproctor.lua.** { *; }
-keepclassmembers class com.juhao.murexide.ui.live.LiveRoomActivity$LiveJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
