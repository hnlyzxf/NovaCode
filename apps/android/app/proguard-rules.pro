-keep class com.termux.terminal.JNI {
    public static native <methods>;
}

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keep public class com.novacode.ai.runtime.MainActivity
-keep public class com.novacode.ai.runtime.SetupActivity
-keep public class com.novacode.ai.runtime.ShellService

-keep class com.novacode.ai.ghostty.GhosttyNative { *; }
-keep class com.novacode.ai.ghostty.GhosttyTerminalEmulator { *; }
-keep class com.novacode.ai.ghostty.GhosttyImageDecoder { *; }

-keep class com.termux.view.TerminalPreviewScreen { public *; }
-keep class com.termux.view.BundledTerminalFonts {
    public static void initialize(android.content.res.AssetManager);
}

-keep class org.scilab.forge.jlatexmath.** { *; }

-keep class com.novacode.ai.GuiProduct { *; }

-keep class moe.shizuku.api.BinderContainer { *; }
-keep public class rikka.shizuku.ShizukuProvider { *; }

-keep interface androidx.compose.ui.text.Paragraph { *; }

-keepclassmembers class androidx.compose.ui.text.MultiParagraph {
    private final androidx.compose.ui.text.MultiParagraphIntrinsics intrinsics;
    private final float width;
    private final float height;
    private final int lineCount;
    private final java.util.List placeholderRects;
    private final java.util.List paragraphInfoList;
}
