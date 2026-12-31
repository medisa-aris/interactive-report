package org.vaadin.addons.interactivereport.model;

import java.util.regex.Pattern;

/** Colours a row or a single cell when its condition holds. A lower sequence wins over a higher one. */
public record Highlight(String id, int sequence, String name, boolean wholeRow, String background, String color,
        Condition condition, boolean enabled) {

    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");

    public Highlight {
        // Colours end up in a style sheet, so nothing but #rrggbb is accepted.
        if (background != null && !HEX.matcher(background).matches()
                || color != null && !HEX.matcher(color).matches()) {
            throw new IllegalArgumentException("Colours must look like #rrggbb");
        }
        id = id == null ? Filter.newId() : id;
        if (!id.matches("[0-9a-zA-Z-]{1,40}")) {
            throw new IllegalArgumentException("Invalid highlight id");
        }
    }

    public Highlight withEnabled(boolean value) {
        return new Highlight(id, sequence, name, wholeRow, background, color, condition, value);
    }
}
