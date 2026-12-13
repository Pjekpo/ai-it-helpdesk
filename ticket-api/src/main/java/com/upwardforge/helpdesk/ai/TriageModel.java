package com.upwardforge.helpdesk.ai;

import java.util.List;

/** Suggests a category, priority and fix for a ticket, using the knowledge base articles it is given. */
public interface TriageModel {

    TriageSuggestion suggest(String title, String description, List<KbArticle> articles);
}
