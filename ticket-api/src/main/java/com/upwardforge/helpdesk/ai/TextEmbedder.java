package com.upwardforge.helpdesk.ai;

import java.util.List;

/** Turns text into a vector, so the knowledge base can be searched by meaning as well as by keyword. */
@FunctionalInterface
public interface TextEmbedder {

    List<Double> embed(String text);
}
