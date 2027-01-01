package org.vaadin.addons.interactivereport.filter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a user entered in the smart filters. Immutable.
 *
 * @param texts    searched texts; a row must contain all of them
 * @param selected chosen options by column id; a row must match one option of every column
 */
public record SmartFilterState(List<String> texts, Map<String, List<String>> selected) {
    public static final SmartFilterState EMPTY = new SmartFilterState(List.of(), Map.of());

    public SmartFilterState {
        texts = texts == null ? List.of() : texts.stream().distinct().toList();
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (selected != null) {
            selected.forEach((column, options) -> {
                if (!options.isEmpty()) {
                    copy.put(column, options.stream().distinct().toList());
                }
            });
        }
        selected = Collections.unmodifiableMap(copy);
    }

    public boolean isEmpty() {
        return texts.isEmpty() && selected.isEmpty();
    }

    public List<String> selected(String column) {
        return selected.getOrDefault(column, List.of());
    }

    public SmartFilterState withText(String text) {
        List<String> list = new ArrayList<>(texts);
        list.add(text);
        return new SmartFilterState(list, selected);
    }

    public SmartFilterState withoutText(String text) {
        return new SmartFilterState(texts.stream().filter(t -> !t.equals(text)).toList(), selected);
    }

    /** Replaces the options of a column; an empty list removes the filter. */
    public SmartFilterState withSelected(String column, List<String> options) {
        Map<String, List<String>> map = new LinkedHashMap<>(selected);
        if (options.isEmpty()) {
            map.remove(column);
        } else {
            map.put(column, options);
        }
        return new SmartFilterState(texts, map);
    }

    public SmartFilterState add(String column, String option) {
        List<String> options = new ArrayList<>(selected(column));
        options.add(option);
        return withSelected(column, options);
    }
}
