package org.codexide.codex;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Resolves a CLI for GUI applications, which need not inherit a login shell's PATH. */
public final class CodexExecutable {
    private CodexExecutable() { }

    public static String resolve(final String configured) throws IOException {
        final String explicit = firstNonBlank(configured, System.getProperty("codex.executable"),
                System.getenv("CODEX_EXECUTABLE"));
        if (explicit != null) {
            final String found = find(explicit, System.getenv("PATH"));
            if (found == null) {
                throw new IOException("Codex executable not found or not executable: " + explicit
                        + ". Choose it in Preferences > Codex > Connection.");
            }
            return found;
        }
        if (isWindows()) { return "codex"; } // Preserve the native Windows launcher lookup.
        final String found = find("codex", System.getenv("PATH"));
        if (found != null) { return found; }
        if (isMac()) {
            for (final String candidate : new String[] { "/opt/homebrew/bin/codex", "/usr/local/bin/codex",
                    System.getProperty("user.home") + "/.local/bin/codex" }) {
                final String local = find(candidate, null);
                if (local != null) { return local; }
            }
            final String login = fromLoginShell();
            if (login != null) { return login; }
        }
        // Keep the platform's normal process lookup on Windows/Linux.
        return "codex";
    }

    /** Package-visible for tests with a synthetic PATH. Never interprets the value as shell code. */
    static String find(final String executable, final String path) {
        if (executable == null || executable.isBlank()) { return null; }
        if (executable.contains("/") || executable.contains("\\")) {
            return usable(new File(executable));
        }
        if (path != null) {
            for (final String entry : path.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
                if (entry.isBlank()) { continue; } // Never search a writable current directory.
                for (final String suffix : isWindows() ? new String[] { ".exe", ".cmd", "" } : new String[] { "" }) {
                    final String result = usable(new File(entry, executable + suffix));
                    if (result != null) { return result; }
                }
            }
        }
        return null;
    }

    private static String usable(final File file) {
        return file.isFile() && (isWindows() || file.canExecute()) ? file.getAbsolutePath() : null;
    }

    /** Preserve the environment and make Homebrew Node available to npm-installed CLI wrappers. */
    public static void configure(final CodexClientOptions options, final String configured) throws IOException {
        final String executable = resolve(configured);
        options.executable(executable);
        if (isMac()) {
            final Set<String> entries = new LinkedHashSet<String>();
            final File parent = new File(executable).getParentFile();
            if (parent != null) { entries.add(parent.getPath()); }
            entries.add("/opt/homebrew/bin");
            entries.add("/usr/local/bin");
            final String current = System.getenv("PATH");
            if (current != null) {
                for (final String entry : current.split(":")) {
                    if (!entry.isBlank()) { entries.add(entry); }
                }
            }
            entries.add("/usr/bin"); entries.add("/bin"); entries.add("/usr/sbin"); entries.add("/sbin");
            options.environmentVariable("PATH", String.join(":", entries));
        }
        // CLI output is consumed by a GUI, not a terminal emulator.
        options.environmentVariable("NO_COLOR", "1").environmentVariable("TERM", "dumb");
    }

    private static String fromLoginShell() throws IOException {
        // A temporary file avoids a pipe deadlock if a shell startup file prints a large banner.
        final Path output = Files.createTempFile("codexide-shell-", ".txt");
        Process process = null;
        try {
            process = new ProcessBuilder("/bin/zsh", "-lc",
                    "printf '\\nCODEXIDE_EXECUTABLE=%s\\n' \"$(whence -p codex)\"")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(output.toFile()).start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) { return null; }
            if (Files.size(output) > 65536) { return null; }
            final String prefix = "CODEXIDE_EXECUTABLE=";
            for (final String line : Files.readString(output, StandardCharsets.UTF_8).split("\\R")) {
                if (line.startsWith(prefix)) { return find(line.substring(prefix.length()), null); }
            }
            return null;
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while locating Codex", ex);
        } finally {
            if (process != null && process.isAlive()) { process.destroyForcibly(); }
            Files.deleteIfExists(output);
        }
    }

    private static String firstNonBlank(final String... values) {
        for (final String value : values) {
            if (value != null && !value.isBlank()) { return value.trim(); }
        }
        return null;
    }
    private static boolean isMac() { return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac"); }
    private static boolean isWindows() { return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows"); }
}
