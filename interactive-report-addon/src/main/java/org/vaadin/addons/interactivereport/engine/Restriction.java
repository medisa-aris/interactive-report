package org.vaadin.addons.interactivereport.engine;

import java.util.List;
import org.vaadin.addons.interactivereport.model.Condition;

/**
 * Narrows a report from outside, for example by smart filters. A row is kept when all conditions of at least one list
 * are true, or when it contains the text.
 *
 * @param anyOf alternatives, each a list of conditions; null when searching for text
 * @param text  text to look for in all columns, or null
 */
public record Restriction(List<List<Condition>> anyOf, String text) {
    public Restriction {
        anyOf = anyOf == null ? null : anyOf.stream().map(List::copyOf).toList();
        if ((anyOf == null || anyOf.isEmpty() || anyOf.stream().anyMatch(List::isEmpty)) && text == null) {
            throw new IllegalArgumentException("A restriction needs conditions or a text");
        }
    }

    public static Restriction anyOf(List<List<Condition>> alternatives) {
        return new Restriction(alternatives, null);
    }

    public static Restriction of(Condition condition) {
        return anyOf(List.of(List.of(condition)));
    }

    public static Restriction search(String text) {
        return new Restriction(null, text);
    }
}
