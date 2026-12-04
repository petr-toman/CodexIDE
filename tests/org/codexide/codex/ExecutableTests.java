package org.codexide.codex;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.codexide.RegressionTests;
import org.codexide.codex.model.Capabilities;
import org.codexide.codex.model.ClientInfo;

public final class ExecutableTests {
    public static void main(final String[] args) throws Exception {
        final java.util.Map<String, String> inherited = new java.util.LinkedHashMap<>();
        inherited.put("Http_Proxy", "http://old.example:80");
        inherited.put("ALL_PROXY", "socks5://old.example:1080");
        inherited.put("NO_PROXY", "old.example");
        inherited.put("PATH", "unchanged");
        new CodexClientOptions().applyProxy(inherited);
        RegressionTests.require(inherited.containsKey("Http_Proxy"), "default preserves inherited environment");
        new CodexClientOptions().proxy("http://proxy.example:8080", ProxyEnvironment.DEFAULT_BYPASS).applyProxy(inherited);
        RegressionTests.require(!inherited.containsKey("Http_Proxy"), "mixed-case stale proxy removed");
        RegressionTests.require("http://proxy.example:8080".equals(inherited.get("ALL_PROXY")), "stale all proxy replaced");
        RegressionTests.require(ProxyEnvironment.DEFAULT_BYPASS.equals(inherited.get("no_proxy")), "local bypass retained");
        RegressionTests.require("unchanged".equals(inherited.get("PATH")), "unrelated environment retained");
        for (final String invalid : new String[] {"", "proxy:8080", "ftp://proxy.example", "http://user:secret@proxy.example", "http://proxy.example/path"}) {
            try {
                ProxyEnvironment.validate(invalid, "");
                throw new AssertionError("invalid proxy accepted");
            } catch (final IllegalArgumentException expected) { }
        }
        final Path directory = Files.createTempDirectory("codex ide test ");
        final boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        final Path cli = directory.resolve(windows ? "codex.exe" : "codex");
        final String previousProperty = System.getProperty("codex.executable");
        try {
            Files.writeString(cli, "#!/usr/bin/env python3\nimport sys,json,os\n"
                    + "assert sys.argv[1:] == ['app-server']\nassert os.environ['NO_COLOR'] == '1'\n"
                    + "assert os.environ['HTTPS_PROXY'] == 'http://proxy.example:8080'\n"
                    + "assert os.environ['NO_PROXY'] == 'localhost,127.0.0.1,::1'\n"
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
            options.proxy("http://proxy.example:8080", ProxyEnvironment.DEFAULT_BYPASS);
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
