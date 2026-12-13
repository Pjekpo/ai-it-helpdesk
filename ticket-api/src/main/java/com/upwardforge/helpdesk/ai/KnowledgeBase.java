package com.upwardforge.helpdesk.ai;

import java.util.List;

/** Finds the knowledge base articles that best match a piece of text. */
public interface KnowledgeBase {

    List<KbArticle> search(String text, int limit);
}
