package org.codexide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;

/** Real parser/file operations in temporary homes; no real CLI config or account is touched. */
public final class ConfigFileTests {
    private static void check(final boolean value, final String message) { RegressionTests.require(value, message); }
    public static void main(final String[] args) throws Exception {
        final Path root = Files.createTempDirectory("codex config tests ");
        try {
            final Path home = root.resolve("user home"), working = root.resolve("working");
            check(CodexConfigFile.resolvePath(null, home.toString(), working).equals(home.resolve(".codex/config.toml")), "default user config");
            check(CodexConfigFile.resolvePath(root.resolve("custom home").toString(), home.toString(), working).equals(root.resolve("custom home/config.toml")), "CODEX_HOME override");
            check(CodexConfigFile.resolvePath("~/custom", home.toString(), working).equals(home.resolve("custom/config.toml")), "tilde in CODEX_HOME");
            check(CodexConfigFile.resolvePath("relative", home.toString(), working).equals(working.resolve("relative/config.toml")), "relative home uses the app-server's inherited working directory");

            final String original = "# Keep my comments\r\nmodel = \"example-model\"\r\n"
                    + "future_option = { enabled = true, values = [1, 2] }\r\n"
                    + "instructions = '''First line\nSecond line'''\r\n"
                    + "[mcp_servers.sap_adt]\r\nurl = \"http://localhost:2234/mcp\"\r\n"
                    + "http_headers = { Authorization = \"Bearer TEST-ONLY\" }\r\n"
                    + "[mcp_servers.php_tools]\r\ncommand = 'docker'\r\nargs = [\"run\", \"--rm\", \"-i\", \"example\"]\r\n";
            check(CodexConfigFile.validate(original).isEmpty(), "real parser accepts comments, unknown Codex keys, multiline strings, HTTP and stdio MCP");
            for (final String invalid : new String[] { "model = \"unclosed", "x=1\nx=2", "[broken", "x=[1 2]", "[a]\nx=1\n[a]\ny=2" }) {
                final var errors = CodexConfigFile.validate(invalid);
                check(!errors.isEmpty() && errors.get(0).line() > 0 && errors.get(0).column() > 0, "syntax/duplicate errors include line and column");
            }
            final Path path = root.resolve("new codex home/config.toml");
            final var missing = CodexConfigFile.load(path);
            check(!missing.existed() && missing.text().isEmpty(), "missing config is editable without creating anything");
            check(!Files.exists(path.getParent()), "read/check never creates directories");
            var loaded = CodexConfigFile.save(missing, original);
            check(Files.readString(path).equals(original), "create saves exact text without reserializing it");
            check(!Files.exists(CodexConfigFile.backupPath(loaded)), "new file has no fabricated original backup");
            final String changed = original.replace("example-model", "another-model");
            var saved = CodexConfigFile.save(loaded, changed);
            check(Files.readString(path).equals(changed), "comments, key order, CRLF and unknown keys survive editing");
            check(Files.readString(CodexConfigFile.backupPath(saved)).equals(original), "backup is exact previous content");
            try { CodexConfigFile.save(saved, "broken = ["); throw new AssertionError("invalid save accepted"); }
            catch (final CodexConfigFile.SyntaxException ex) { check(ex.problem.line() == 1, "save reports parser location"); }
            check(Files.readString(path).equals(changed), "invalid save never touches the file");
            check(Files.readString(CodexConfigFile.backupPath(saved)).equals(original), "invalid save never touches the backup");
            Files.writeString(path, "external = true\n");
            try { CodexConfigFile.save(saved, "ours = true\n"); throw new AssertionError("external edit overwritten"); }
            catch (final IOException expected) { check(expected.getMessage().contains("changed on disk"), "external change requires reload"); }
            check(Files.readString(path).equals("external = true\n"), "external client's edits survive conflict");
            Files.delete(path);
            try { CodexConfigFile.save(saved, "ours = true\n"); throw new AssertionError("external delete overwritten"); }
            catch (final IOException expected) { check(!Files.exists(path), "externally deleted file is not recreated silently"); }

            final byte[] bom = ("\ufeff" + original).getBytes(StandardCharsets.UTF_8);
            Files.write(path, bom);
            var withBom = CodexConfigFile.load(path);
            check(withBom.bom() && withBom.text().equals(original), "UTF-8 BOM is hidden from the editable text");
            CodexConfigFile.save(withBom, changed);
            check(Arrays.equals(Files.readAllBytes(path), ("\ufeff" + changed).getBytes(StandardCharsets.UTF_8)), "UTF-8 BOM is preserved on save");
            try {
                final var permissions = PosixFilePermissions.fromString("rw-------");
                Files.setPosixFilePermissions(path, permissions);
                saved = CodexConfigFile.save(CodexConfigFile.load(path), "private = true\n");
                check(Files.getPosixFilePermissions(path).equals(permissions) && Files.getPosixFilePermissions(CodexConfigFile.backupPath(saved)).equals(permissions), "config and backup keep owner-only permissions");
            } catch (final UnsupportedOperationException expected) { /* Windows uses inherited ACLs. */ }

            final Path link = root.resolve("linked-config.toml");
            boolean linked = false;
            try { Files.createSymbolicLink(link, path); linked = true; }
            catch (final UnsupportedOperationException | IOException expected) { /* Windows runner may lack symlink privilege. */ }
            if (linked) {
                CodexConfigFile.save(CodexConfigFile.load(link), "via_link = true\n");
                check(Files.isSymbolicLink(link) && CodexConfigFile.load(path).text().equals("via_link = true\n"), "symlink survives and its target is updated with BOM preserved");
            }
            Files.write(path, new byte[] { (byte) 0xc3, 0x28 });
            try { CodexConfigFile.load(path); throw new AssertionError("malformed UTF-8 accepted"); }
            catch (final IOException expected) { /* Never silently replace bytes. */ }
            System.out.println("PASS: real TOML parser, config paths, exact text/backup, invalid saves, conflicts, BOM, permissions and symlinks");
        } finally {
            try (var paths = Files.walk(root)) { for (final Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) { Files.delete(path); } }
        }
    }
}
