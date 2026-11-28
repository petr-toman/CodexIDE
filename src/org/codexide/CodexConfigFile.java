package org.codexide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;

import org.tomlj.Toml;
import org.tomlj.TomlVersion;

/** Raw user-level config editing. Never serializes parsed TOML or calls the agent. */
final class CodexConfigFile {
    record Document(Path requestedPath, Path target, boolean existed, byte[] original, String text, boolean bom) { }
    record Problem(int line, int column, String message) { }
    static final class SyntaxException extends IOException {
        private static final long serialVersionUID = 1L;
        final Problem problem;
        SyntaxException(final Problem problem) {
            super("Invalid TOML at line " + problem.line() + ", column " + problem.column() + ": " + problem.message());
            this.problem = problem;
        }
    }

    static Path defaultPath() {
        return resolvePath(System.getenv("CODEX_HOME"), System.getProperty("user.home"), Path.of(System.getProperty("user.dir")));
    }

    static Path resolvePath(final String codexHome, final String userHome, final Path workingDirectory) {
        String home = codexHome == null || codexHome.isBlank() ? Path.of(userHome, ".codex").toString() : codexHome;
        if (home.equals("~")) { home = userHome; }
        else if (home.startsWith("~/") || home.startsWith("~\\")) { home = Path.of(userHome).resolve(home.substring(2)).toString(); }
        Path path = Path.of(home);
        if (!path.isAbsolute()) { path = workingDirectory.resolve(path); }
        return path.resolve("config.toml").toAbsolutePath().normalize();
    }

    static Document load(final Path requestedPath) throws IOException {
        final Path requested = requestedPath.toAbsolutePath().normalize();
        final boolean existed = Files.exists(requested, LinkOption.NOFOLLOW_LINKS);
        final Path target = existed ? requested.toRealPath() : requested;
        final byte[] bytes = existed ? Files.readAllBytes(target) : new byte[0];
        final boolean bom = bytes.length >= 3 && bytes[0] == (byte) 0xef && bytes[1] == (byte) 0xbb && bytes[2] == (byte) 0xbf;
        // Report malformed UTF-8 instead of silently replacing characters on the next save.
        final String text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes, bom ? 3 : 0, bytes.length - (bom ? 3 : 0))).toString();
        return new Document(requested, target, existed, bytes, text, bom);
    }

    static List<Problem> validate(final String text) {
        return Toml.parse(text, TomlVersion.V1_0_0).errors().stream()
                .map(error -> new Problem(error.position().line(), error.position().column(), error.getMessage())).toList();
    }

    static Path backupPath(final Document document) {
        return document.target().resolveSibling(document.target().getFileName() + ".codexide.bak");
    }

    static Document save(final Document loaded, final String text) throws IOException {
        final List<Problem> problems = validate(text);
        if (!problems.isEmpty()) { throw new SyntaxException(problems.get(0)); }
        verifyUnchanged(loaded);
        if (loaded.existed() && loaded.text().equals(text)) { return loaded; }
        final byte[] body = text.getBytes(StandardCharsets.UTF_8);
        final byte[] bytes;
        if (loaded.bom()) {
            bytes = new byte[body.length + 3]; bytes[0] = (byte) 0xef; bytes[1] = (byte) 0xbb; bytes[2] = (byte) 0xbf;
            System.arraycopy(body, 0, bytes, 3, body.length);
        } else { bytes = body; }
        final Path parent = loaded.target().getParent();
        if (!Files.exists(parent)) {
            try { Files.createDirectories(parent, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))); }
            catch (final UnsupportedOperationException ex) { Files.createDirectories(parent); }
        }
        // Save a recoverable byte-for-byte original before replacing the real file. Copying the
        // attributes onto our temporary files also preserves existing permissions where supported.
        if (loaded.existed()) { replace(backupPath(loaded), loaded.original(), loaded.target()); }
        verifyUnchanged(loaded);
        replace(loaded.target(), bytes, loaded.existed() ? loaded.target() : null);
        return load(loaded.requestedPath());
    }

    private static void verifyUnchanged(final Document loaded) throws IOException {
        final Document current = load(loaded.requestedPath());
        if (current.existed() != loaded.existed() || !current.target().equals(loaded.target())
                || !Arrays.equals(current.original(), loaded.original())) {
            throw new IOException("config.toml changed on disk. Reload it before saving; your edits have not been written.");
        }
    }

    private static void replace(final Path target, final byte[] bytes, final Path attributesFrom) throws IOException {
        final Path temporary = Files.createTempFile(target.getParent(), ".codexide-config-", ".tmp");
        try {
            if (attributesFrom != null) { Files.copy(attributesFrom, temporary, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES); }
            else {
                try { Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-------")); }
                catch (final UnsupportedOperationException ex) { /* Windows inherits the user's directory ACL. */ }
            }
            Files.write(temporary, bytes);
            try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (final AtomicMoveNotSupportedException ex) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }
}
