package org.vaadin.addons.interactivereport.export;

import java.util.List;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Highlight;

/** What a file writer receives: headings first, then rows in order. */
interface ExportLayout {

    /** @param group heading above the label, or null */
    record Heading(String group, String label, ColumnType type, String format) {
    }

    /** A value with its formatted text and highlight, if any. */
    record Cell(Object value, String text, Highlight highlight) {
    }

    enum RowKind {
        DATA, TOTAL
    }

    void begin(String title, List<Heading> headings) throws java.io.IOException;

    void breakHeading(String text) throws java.io.IOException;

    void row(RowKind kind, List<Cell> cells) throws java.io.IOException;

    /** A remark below the data, such as a note that rows were left out. */
    void note(String text) throws java.io.IOException;

    void end() throws java.io.IOException;
}
