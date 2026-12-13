package com.upwardforge.helpdesk.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;

/**
 * Searches the knowledge base index in Azure AI Search.
 *
 * Each search is a hybrid query: the text is matched by keyword, and its embedding is matched
 * against the article vectors. Azure AI Search merges the two rankings, so an article is found
 * whether the ticket uses the same words as the article or only means the same thing.
 */
public class AzureAiSearchKnowledgeBase implements KnowledgeBase {

    static final String API_VERSION = "2024-07-01";

    /** Long tickets are cut to this length for the search. The start of a ticket says what is wrong. */
    private static final int MAX_QUERY_LENGTH = 1000;

    private final RestClient http;
    private final String index;
    private final TextEmbedder embedder;

    public AzureAiSearchKnowledgeBase(RestClient.Builder builder, AiProperties.Search settings,
                                      TextEmbedder embedder) {
        this.http = builder
                .baseUrl(AzureOpenAiClient.withoutTrailingSlash(settings.endpoint()))
                .defaultHeader("api-key", settings.apiKey())
                .build();
        this.index = settings.index();
        this.embedder = embedder;
    }

    @Override
    public List<KbArticle> search(String text, int limit) {
        String query = text.length() > MAX_QUERY_LENGTH ? text.substring(0, MAX_QUERY_LENGTH) : text;

        Map<String, Object> vectorQuery = new LinkedHashMap<>();
        vectorQuery.put("kind", "vector");
        vectorQuery.put("vector", embedder.embed(query));
        vectorQuery.put("fields", "contentVector");
        vectorQuery.put("k", limit);

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("search", keywordsOnly(query));
        request.put("vectorQueries", List.of(vectorQuery));
        request.put("select", "id,title,category,content");
        request.put("top", limit);

        JsonNode response;
        try {
            response = http.post()
                    .uri("/indexes/{index}/docs/search?api-version={version}", index, API_VERSION)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            throw new AiServiceException("Azure AI Search returned HTTP " + ex.getStatusCode().value() + ".", ex);
        } catch (RestClientException ex) {
            throw new AiServiceException("Azure AI Search could not be reached.", ex);
        }

        List<KbArticle> articles = new ArrayList<>();
        if (response != null) {
            for (JsonNode hit : response.path("value")) {
                articles.add(new KbArticle(
                        hit.path("id").asString(""),
                        hit.path("title").asString(""),
                        hit.path("category").asString(""),
                        hit.path("content").asString("")));
            }
        }
        return articles;
    }

    /**
     * Keeps letters, digits and spaces for the keyword half of the search. Characters such as
     * + - | " * ( ) are operators in Azure AI Search's query language, and a ticket should never
     * be read as a query. The vector half of the search still uses the full text.
     */
    static String keywordsOnly(String text) {
        return text.replaceAll("[^\\p{L}\\p{N}\\s]", " ").replaceAll("\\s+", " ").strip();
    }
}
