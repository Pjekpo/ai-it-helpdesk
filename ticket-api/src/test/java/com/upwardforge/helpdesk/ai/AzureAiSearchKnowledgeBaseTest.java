package com.upwardforge.helpdesk.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Checks the exact hybrid search request sent to Azure AI Search and how the results are read.
 * A mock server stands in for Azure, and the embedding is a fixed vector.
 */
class AzureAiSearchKnowledgeBaseTest {

    private static final String SEARCH_URL =
            "https://uf-search.search.windows.net/indexes/helpdesk-kb/docs/search?api-version=2024-07-01";

    private final List<String> embeddedTexts = new ArrayList<>();
    private MockRestServiceServer azure;
    private AzureAiSearchKnowledgeBase knowledgeBase;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        azure = MockRestServiceServer.bindTo(builder).build();
        TextEmbedder embedder = text -> {
            embeddedTexts.add(text);
            return List.of(0.1, 0.2, 0.3);
        };
        knowledgeBase = new AzureAiSearchKnowledgeBase(builder,
                new AiProperties.Search("https://uf-search.search.windows.net/", "query-key", "helpdesk-kb"),
                embedder);
    }

    @Test
    void sendsOneHybridQueryWithKeywordsAndTheVector() {
        azure.expect(requestTo(SEARCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "query-key"))
                .andExpect(jsonPath("$.search").value("My printer says offline can t print"))
                .andExpect(jsonPath("$.vectorQueries.length()").value(1))
                .andExpect(jsonPath("$.vectorQueries[0].kind").value("vector"))
                .andExpect(jsonPath("$.vectorQueries[0].fields").value("contentVector"))
                .andExpect(jsonPath("$.vectorQueries[0].k").value(3))
                .andExpect(jsonPath("$.vectorQueries[0].vector.length()").value(3))
                .andExpect(jsonPath("$.vectorQueries[0].vector[1]").value(0.2))
                .andExpect(jsonPath("$.select").value("id,title,category,content"))
                .andExpect(jsonPath("$.top").value(3))
                .andRespond(withSuccess("""
                        {"value": [
                          {"@search.score": 0.033, "id": "printer-offline", "title": "Printer shows as offline",
                           "category": "PRINTING", "content": "Restart the print spooler."},
                          {"@search.score": 0.016, "id": "printer-add-network", "title": "Add a network printer",
                           "category": "PRINTING", "content": "Add the printer by name."}]}""",
                        MediaType.APPLICATION_JSON));

        List<KbArticle> articles = knowledgeBase.search("My printer says \"offline\" - can't print!", 3);

        assertThat(articles).containsExactly(
                new KbArticle("printer-offline", "Printer shows as offline", "PRINTING", "Restart the print spooler."),
                new KbArticle("printer-add-network", "Add a network printer", "PRINTING", "Add the printer by name."));
        // The vector half of the search is made from the text as the user wrote it.
        assertThat(embeddedTexts).containsExactly("My printer says \"offline\" - can't print!");
        azure.verify();
    }

    @Test
    void noMatchesGivesAnEmptyList() {
        azure.expect(requestTo(SEARCH_URL))
                .andRespond(withSuccess("{\"value\": []}", MediaType.APPLICATION_JSON));

        assertThat(knowledgeBase.search("coffee machine", 3)).isEmpty();
    }

    @Test
    void aLongTicketIsCutBeforeItIsSearched() {
        azure.expect(requestTo(SEARCH_URL))
                .andRespond(withSuccess("{\"value\": []}", MediaType.APPLICATION_JSON));

        knowledgeBase.search("word ".repeat(1_000), 3);

        assertThat(embeddedTexts).singleElement().asString().hasSize(1_000);
    }

    @Test
    void anHttpErrorBecomesAnAiFailureThatNamesTheStatusButNeverTheKey() {
        azure.expect(requestTo(SEARCH_URL))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> knowledgeBase.search("printer offline", 3))
                .isInstanceOf(AiServiceException.class)
                .hasMessage("Azure AI Search returned HTTP 403.")
                .hasMessageNotContaining("query-key");
    }

    @Test
    void searchOperatorsAreRemovedFromTheKeywordQuery() {
        // The accented e (written as a unicode escape) shows that letters from any language are kept.
        assertThat(AzureAiSearchKnowledgeBase.keywordsOnly("Can't sign-in (MFA) +urgent* \"now\" | caf\u00e9 365"))
                .isEqualTo("Can t sign in MFA urgent now caf\u00e9 365");
    }
}
