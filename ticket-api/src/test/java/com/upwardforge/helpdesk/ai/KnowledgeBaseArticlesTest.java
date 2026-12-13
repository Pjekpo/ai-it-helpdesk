package com.upwardforge.helpdesk.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.upwardforge.helpdesk.ticket.TicketCategory;
import com.upwardforge.helpdesk.ticket.TicketPriority;

/**
 * Checks every article in the knowledge-base folder at the top of the repo, so a badly formed
 * article fails the pipeline before it can reach Azure AI Search. Each article is its own test.
 */
class KnowledgeBaseArticlesTest {

    private static final Pattern ARTICLE = Pattern.compile("\\A---\\n(.*?)\\n---\\n(.*)\\z", Pattern.DOTALL);
    private static final List<String> SECTIONS =
            List.of("## Symptoms", "## First-line steps (L1)", "## Admin steps (L2)", "## Escalate when");

    /** Tests run from ticket-api/, so the knowledge base is one folder up. */
    private static Path folder() {
        Path besideTheModule = Path.of("..", "knowledge-base");
        return Files.isDirectory(besideTheModule) ? besideTheModule : Path.of("knowledge-base");
    }

    static Stream<Path> articles() throws IOException {
        try (Stream<Path> files = Files.list(folder())) {
            return files.filter(file -> file.getFileName().toString().endsWith(".md"))
                    .filter(file -> !file.getFileName().toString().equalsIgnoreCase("README.md"))
                    .sorted()
                    .toList().stream();
        }
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file).replace("\r\n", "\n");
    }

    private static Map<String, String> details(String text) {
        Matcher matcher = ARTICLE.matcher(text);
        assertThat(matcher.matches()).as("starts with the id, title, category and keywords block").isTrue();
        Map<String, String> details = new LinkedHashMap<>();
        for (String line : matcher.group(1).split("\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                details.put(line.substring(0, colon).strip(), line.substring(colon + 1).strip());
            }
        }
        return details;
    }

    @Test
    void theKnowledgeBaseCoversTheCommonProblems() throws IOException {
        List<String> ids = articles().map(file -> file.getFileName().toString().replace(".md", "")).toList();

        assertThat(ids).hasSizeGreaterThanOrEqualTo(10)
                .contains("password-reset", "mfa-new-phone", "outlook-password-prompts", "vpn-cannot-connect",
                        "printer-offline");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("articles")
    void theDetailsBlockIsComplete(Path file) throws IOException {
        Map<String, String> details = details(read(file));
        String fileName = file.getFileName().toString();

        assertThat(details.get("id")).as("id matches the file name").isEqualTo(fileName.replace(".md", ""));
        // Azure AI Search only allows these characters in a document key.
        assertThat(details.get("id")).matches("[A-Za-z0-9_-]+");
        assertThat(details.get("title")).isNotBlank();
        assertThat(details.get("keywords")).isNotBlank();
        assertThat(Arrays.stream(TicketCategory.values()).map(Enum::name))
                .as("category is a ticket category").contains(details.get("category"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("articles")
    void theBodyHasTheFourSectionsInOrderAndAUsualPriority(Path file) throws IOException {
        String text = read(file);

        int position = -1;
        for (String section : SECTIONS) {
            int found = text.indexOf("\n" + section + "\n");
            assertThat(found).as(section + " is present and in order").isGreaterThan(position);
            position = found;
        }
        Matcher priority = Pattern.compile("Usual priority: ([A-Z]+)").matcher(text);
        assertThat(priority.find()).as("says what the usual priority is").isTrue();
        assertThat(Arrays.stream(TicketPriority.values()).map(Enum::name)).contains(priority.group(1));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("articles")
    void theArticleFitsInTheTriagePromptAndNeverAsksForSecrets(Path file) throws IOException {
        String text = read(file);

        // Three articles are sent to the model for each ticket, so each one stays short.
        assertThat(text.length()).isLessThan(4_000);
        assertThat(text.toLowerCase()).doesNotContain("send your password", "tell us your password");
    }

    @Test
    void theReadmeListsEveryArticle() throws IOException {
        String readme = read(folder().resolve("README.md"));

        for (Path file : articles().toList()) {
            assertThat(readme).contains("(" + file.getFileName() + ")");
        }
    }
}
