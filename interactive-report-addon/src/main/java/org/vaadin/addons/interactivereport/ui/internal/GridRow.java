package org.vaadin.addons.interactivereport.ui.internal;

import java.util.List;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.ReportRow;

/** A line in the grid: data, the heading of a control break, or totals. */
sealed interface GridRow {

    record Data(long index, ReportRow row, List<Highlight> highlights) implements GridRow {
    }

    record Break(long index, String label) implements GridRow {
    }

    /**
     * Totals for one function.
     *
     * @param values text by column id
     */
    record Total(String key, String function, java.util.Map<String, String> values, boolean grand)
            implements GridRow {
    }
}
