package com.upwardforge.helpdesk.ai;

/** One knowledge base article: a written fix for a common IT problem. */
public record KbArticle(String id, String title, String category, String content) {
}
