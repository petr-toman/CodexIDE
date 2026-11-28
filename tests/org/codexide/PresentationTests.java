package org.codexide;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.codexide.codex.model.ThreadItem;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/** Document boundaries and attachment protocol checks without an Eclipse runtime. */
public final class PresentationTests {
    public static void main(final String[] args) throws Exception {
        final String code = "WRITE 'a|b'.\n\n  WRITE '```'.\n";
        final String markdown = "## Result\n\nA **bold** paragraph.\n\n```abap\n" + code + "```\n\n"
                + "| Object | Use |\n| :--- | ---: |\n| `a|b` | A \\| B |\n\nDone.";
        final List<MessageBlocks.Block> blocks = MessageBlocks.parse(markdown);
        RegressionTests.require(blocks.size() == 4, "prose/code/table/prose boundaries");
        RegressionTests.require(code.equals(blocks.get(1).text()) && "abap".equals(blocks.get(1).language()), "code whitespace, language and literal backticks preserved");
        RegressionTests.require(blocks.get(2).rows().get(1).equals(List.of("`a|b`", "A | B")), "table escaped and inline-code pipes");
        RegressionTests.require(blocks.get(2).alignments().equals(List.of(-1, 1)), "table column alignment");
        final List<MessageBlocks.Block> unfinished = MessageBlocks.parse("Before\n~~~~text\na\n```\nb");
        RegressionTests.require(unfinished.size() == 2 && "a\n```\nb".equals(unfinished.get(1).text()), "streaming fence closes only with matching marker");
        RegressionTests.require(MessageBlocks.parse("```text\na\n```\n").get(0).text().equals("a\n"), "copy code includes source final newline");
        RegressionTests.require(MessageBlocks.parse("x | y\nnot a separator\n").get(0).kind() == MessageBlocks.Kind.TEXT, "ordinary pipes remain prose");

        final Path dir = Files.createTempDirectory("codexide-file-input-");
        try {
            final Path file = Files.writeString(dir.resolve("report with spaces.abap"), "REPORT ztest.");
            RegressionTests.require(ComposerAttachments.readableFiles(List.of(dir.toString(), file.toString(), file.toString())).equals(List.of(file.toString())), "only readable regular files, deduplicated");
            RegressionTests.require("localImage".equals(ComposerAttachments.input("Image.PNG").type()), "image input remains multimodal");
            final JSONObject reference = ComposerAttachments.input(file.toString()).toJson();
            RegressionTests.require("mention".equals(reference.optString("type", "")) && file.toString().equals(reference.optString("path", "")), "document uses supported file mention with full path");
            final JSONArray wire = new JSONArray(); wire.add(reference);
            final QueuedMessage queued = new QueuedMessage("Check", "context", List.of(file.toString()));
            final OutgoingSubmission original = new OutgoingSubmission(queued, wire, Set.of("old"));
            final OutgoingSubmission restored = OutgoingSubmission.fromJson(original.toJson());
            final JSONObject received = new JSONObject(); received.put("id", "new"); received.put("type", "userMessage"); received.put("content", wire);
            RegressionTests.require(restored.matches(ThreadItem.fromJson(received)), "file-reference submission survives recovery and matches history");
            RegressionTests.require(restored.message.images().equals(List.of(file.toString())), "attachment paths survive draft/queue recovery");
            Files.delete(file);
        } finally { Files.delete(dir); }
        System.out.println("PASS: structured markdown, streaming fences, tables and local attachment protocol/recovery");
    }
}
