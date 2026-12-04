package org.codexide.codex;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuration for spawning a {@code codex app-server} process. Builder-style
 * setters return {@code this}.
 */
public final class CodexClientOptions {

    private final List<String> command;
    private final Map<String, String> environment;
    private File workingDirectory;
    private String proxyUrl;
    private String proxyBypass;

    public CodexClientOptions proxy(final String url, final String bypass) {
        ProxyEnvironment.validate(url, bypass);
        proxyUrl = url;
        proxyBypass = bypass;
        return this;
    }

    void applyProxy(final Map<String, String> environment) {
        if (proxyUrl != null) {
            ProxyEnvironment.apply(environment, proxyUrl, proxyBypass);
        }
    }

    public CodexClientOptions() {
        this.command = new ArrayList<String>();
        this.command.add("codex");
        this.command.add("app-server");
        this.environment = new LinkedHashMap<String, String>();
    }

    /**
     * Replaces the full command line used to launch the server. Defaults to
     * {@code ["codex", "app-server"]}.
     */
    public CodexClientOptions command(final List<String> value) {
        this.command.clear();
        if (value != null) {
            this.command.addAll(value);
        }
        return this;
    }

    /**
     * Overrides the executable while keeping the {@code app-server} argument.
     */
    public CodexClientOptions executable(final String path) {
        this.command.clear();
        this.command.add(path);
        this.command.add("app-server");
        return this;
    }

    public CodexClientOptions addArgument(final String argument) {
        this.command.add(argument);
        return this;
    }

    public CodexClientOptions environmentVariable(final String key, final String value) {
        this.environment.put(key, value);
        return this;
    }

    public CodexClientOptions workingDirectory(final File directory) {
        this.workingDirectory = directory;
        return this;
    }

    public List<String> command() {
        return command;
    }

    public Map<String, String> environment() {
        return environment;
    }

    public File workingDirectory() {
        return workingDirectory;
    }
}
