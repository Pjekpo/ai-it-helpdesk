package com.upwardforge.helpdesk.ai;

import java.util.Map;

/** Asks a chat model a question and gets back JSON text that follows the given JSON schema. */
@FunctionalInterface
public interface StructuredChat {

    String complete(String systemPrompt, String userPrompt, String schemaName, Map<String, Object> jsonSchema);
}
