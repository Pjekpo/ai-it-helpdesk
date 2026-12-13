package com.upwardforge.helpdesk.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** AI triage only switches on when every Azure setting it needs is present. */
class AiPropertiesTest {

    private static AiProperties.OpenAi openAi(String endpoint, String key, String chat, String embedding) {
        return new AiProperties.OpenAi(endpoint, key, chat, embedding, "");
    }

    private static final AiProperties.OpenAi OPENAI =
            openAi("https://uf-ai.openai.azure.com", "key", "triage-chat", "kb-embed");
    private static final AiProperties.Search SEARCH =
            new AiProperties.Search("https://uf-search.search.windows.net", "key", "helpdesk-kb");

    @Test
    void configuredWhenEverySettingIsPresent() {
        assertThat(new AiProperties(OPENAI, SEARCH).isConfigured()).isTrue();
    }

    @Test
    void theReasoningEffortIsOptional() {
        AiProperties.OpenAi noEffort = new AiProperties.OpenAi("https://uf-ai.openai.azure.com", "key",
                "triage-chat", "kb-embed", null);

        assertThat(new AiProperties(noEffort, SEARCH).isConfigured()).isTrue();
    }

    @Test
    void notConfiguredWhenAnyOpenAiSettingIsBlank() {
        assertThat(new AiProperties(openAi("", "key", "chat", "embed"), SEARCH).isConfigured()).isFalse();
        assertThat(new AiProperties(openAi("https://x", " ", "chat", "embed"), SEARCH).isConfigured()).isFalse();
        assertThat(new AiProperties(openAi("https://x", "key", null, "embed"), SEARCH).isConfigured()).isFalse();
        assertThat(new AiProperties(openAi("https://x", "key", "chat", ""), SEARCH).isConfigured()).isFalse();
    }

    @Test
    void notConfiguredWhenAnySearchSettingIsBlank() {
        assertThat(new AiProperties(OPENAI, new AiProperties.Search("", "key", "kb")).isConfigured()).isFalse();
        assertThat(new AiProperties(OPENAI, new AiProperties.Search("https://x", "", "kb")).isConfigured()).isFalse();
        assertThat(new AiProperties(OPENAI, new AiProperties.Search("https://x", "key", " ")).isConfigured()).isFalse();
    }

    @Test
    void notConfiguredWhenAWholeSectionIsMissing() {
        assertThat(new AiProperties(null, SEARCH).isConfigured()).isFalse();
        assertThat(new AiProperties(OPENAI, null).isConfigured()).isFalse();
    }
}
