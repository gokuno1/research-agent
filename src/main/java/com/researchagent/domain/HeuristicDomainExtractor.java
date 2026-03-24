package com.researchagent.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lexical fallback: domain = salient question tokens after stopword removal. Used when LLM extraction is off or fails.
 */
public final class HeuristicDomainExtractor {

    private static final Set<String> STOPWORDS = Set.of(
            "a", "an", "the", "and", "or", "but", "in", "on", "at", "to", "for", "of", "as", "is", "are", "was",
            "were", "be", "been", "being", "have", "has", "had", "do", "does", "did", "will", "would", "could",
            "should", "may", "might", "must", "shall", "can", "need", "how", "what", "when", "where", "why",
            "which", "who", "whom", "this", "that", "these", "those", "from", "into", "through", "during",
            "before", "after", "above", "below", "between", "under", "again", "further", "then", "once", "here",
            "there", "all", "each", "every", "both", "few", "more", "most", "other", "some", "such", "no", "nor",
            "not", "only", "own", "same", "so", "than", "too", "very", "just", "also", "about", "against",
            "while", "per", "via", "any", "our", "your", "their", "its", "if", "it",
            "we", "you", "they", "them", "his", "her", "she", "he", "with", "without", "among", "within");

    private HeuristicDomainExtractor() {
    }

    public static DomainProfile fromQuestion(String question) {
        if (question == null || question.isBlank()) {
            return DomainProfile.empty();
        }
        String norm = question.toLowerCase(Locale.ROOT).trim();
        List<String> tokens = tokenize(norm);
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        for (String t : tokens) {
            if (t.length() >= 3 && !STOPWORDS.contains(t)) {
                terms.add(t);
            }
        }
        return new DomainProfile(List.copyOf(terms), norm, "");
    }

    private static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                cur.append(c);
            } else {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }
}
