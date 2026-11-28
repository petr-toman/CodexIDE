package org.codexide.codex;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.codexide.RegressionTests;
import org.codexide.codex.model.Capabilities;
import org.codexide.codex.model.ClientInfo;

public final class ExecutableTests {
    public static void main(final String[] args) throws Exception {
        final Path directory = Files.createTempDirectory("codex ide test ");
        final boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        final Path cli = directory.resolve(windows ? "codex.exe" : "codex");
        final String previousProperty = System.getProperty("codex.executable");
        try {
            Files.writeString(cli, "#!/usr/bin/env python3\nimport sys,json,os\n"
                    + "assert sys.argv[1:] == ['app-server']\nassert os.environ['NO_COLOR'] == '1'\n"
                    + "for line in sys.stdin:\n msg=json.loads(line)\n"
                    + " if msg.get('method')=='initialize':\n"
                    + "  print(json.dumps({'id':msg['id'],'result':{'userAgent':'test-codex','platformOs':'linux'}}),flush=True)\n");
            RegressionTests.require(cli.toFile().setExecutable(true), "fake CLI executable bit");
            RegressionTests.require(cli.toString().equals(CodexExecutable.find("codex", directory.toString())), "PATH lookup");
            RegressionTests.require(cli.toString().equals(CodexExecutable.resolve(cli.toString())), "absolute path with spaces");
            System.setProperty("codex.executable", cli.toString());
            RegressionTests.require(cli.toString().equals(CodexExecutable.resolve("")), "eclipse.ini system-property override");
            try {
                CodexExecutable.resolve(directory.resolve("missing").toString());
                throw new AssertionError("invalid explicit path must not silently fall back");
            } catch (final IOException expected) {
                RegressionTests.require(expected.getMessage().contains("Preferences"), "actionable path error");
            }
            final CodexClientOptions options = new CodexClientOptions();
            CodexExecutable.configure(options, cli.toString());
            if (windows) {
                // A Windows executable cannot use a shebang. Execute the same fake
                // server through Python, keeping its path-with-spaces argument intact.
                options.command(java.util.List.of("python", cli.toString(), "app-server"));
            }
            try (CodexHarnessClient client = CodexHarnessClient.spawn(options, null)) {
                client.start();
                RegressionTests.require("test-codex".equals(client.initialize(
                        new ClientInfo("test", "Test", "1"), new Capabilities()).userAgent()),
                        "stdio handshake with a CLI path containing spaces");
            }
            System.out.println("PASS: executable discovery, eclipse.ini override and app-server stdio handshake");
        } finally {
            if (previousProperty == null) { System.clearProperty("codex.executable"); }
            else { System.setProperty("codex.executable", previousProperty); }
            Files.deleteIfExists(cli); Files.deleteIfExists(directory);
        }
    }
}
