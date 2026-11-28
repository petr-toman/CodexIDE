# Bundled TOML parser

`tomlj-2.2.0.jar` is the unmodified `org.tomlj:tomlj:2.2.0` artifact from Maven Central:

https://repo.maven.apache.org/maven2/org/tomlj/tomlj/2.2.0/tomlj-2.2.0.jar

SHA-256: `e1fc98734f3b4285b4f87d1f1f473300c83791f2fb406feb86bca67e371896e7`

The download was verified against Maven Central's published SHA-512 checksum. TomlJ bundles
its relocated ANTLR runtime, so no additional runtime installation or network access is needed.
The parser is private to this plugin's classpath; the standalone `org.codexide.codex` client
still has no external dependencies. Both the Eclipse p2 installer and PDE include the library.

- Project: https://github.com/tomlj/tomlj
- TomlJ: Apache License 2.0, included in `LICENSE-TOMLJ.txt`.
- Embedded ANTLR runtime: BSD 3-Clause, included in `LICENSE-ANTLR.txt`.

Only TOML 1.0 syntax validation is enabled. No Codex JSON schema is enforced and no parsed
document is reserialized: saves use the exact edited text, preserving comments and unknown keys.
