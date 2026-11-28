package org.codexide;

import java.io.File;
import java.util.List;
import java.util.Locale;
import org.codexide.codex.model.InputItem;

/** The app-server accepts images directly and other local files as explicit mentions. */
final class ComposerAttachments {
    private ComposerAttachments() { }

    static InputItem input(final String path) {
        final String lower = path.toLowerCase(Locale.ROOT);
        return List.of(".png", ".jpg", ".jpeg", ".gif", ".bmp", ".webp").stream().anyMatch(lower::endsWith)
                ? InputItem.localImage(path) : InputItem.mention(new File(path).getName(), path);
    }

    static List<String> readableFiles(final List<String> paths) {
        return paths.stream().filter(p -> p != null && !p.isBlank())
                .map(File::new).filter(f -> f.isFile() && f.canRead())
                .map(File::getAbsolutePath).distinct().toList();
    }
}
