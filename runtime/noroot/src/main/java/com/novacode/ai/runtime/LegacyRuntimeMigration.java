package com.novacode.ai.runtime;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;

final class LegacyRuntimeMigration {
    static void readyMarker(Context context) {
        File root = LinuxEnvironment.root(context);
        File old = new File(root, ".luma-ready");
        File current = new File(root, ".novacode-ready");
        if (!current.exists() && old.isFile() && !Files.isSymbolicLink(old.toPath())) old.renameTo(current);
    }

    static void shell(Context context) throws Exception {
        File root = LinuxEnvironment.root(context);
        File bashrc = new File(root, "root/.bashrc");
        if (Files.isRegularFile(bashrc.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            String original = new String(Files.readAllBytes(bashrc.toPath()), StandardCharsets.UTF_8);
            String updated = original.replaceAll("(?m)^# BEGIN LUMA SHELL TOOLS\\r?\\n\\[\\[ ! -r /opt/luma/shell/init\\.sh \\]\\] \\|\\| source /opt/luma/shell/init\\.sh\\r?\\n# END LUMA SHELL TOOLS\\r?\\n?", "");
            if (!original.equals(updated)) RuntimeAssets.write(bashrc, updated.getBytes(StandardCharsets.UTF_8));
        }
        File profile = new File(root, "etc/profile.d/luma.sh");
        if (Files.isRegularFile(profile.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            String text = new String(Files.readAllBytes(profile.toPath()), StandardCharsets.UTF_8);
            if (text.contains("/opt/luma/") && text.contains("LUMA_NATIVE_SOCKET")) Files.delete(profile.toPath());
        }
    }
}
