package org.vaadin.addons.interactivereport.ui.internal;

import java.util.List;
import java.util.function.UnaryOperator;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.ui.Feature;
import org.vaadin.addons.interactivereport.ui.ReportMessages;

/** What the parts of the report need from the report itself. */
public interface ReportContext {

    ReportState state();

    ReportEngine engine();

    ReportMessages messages();

    /** Whether this is an interactive grid, which offers a little more than a report. */
    default boolean grid() {
        return false;
    }

    boolean has(Feature feature);

    /**
     * Applies a change and shows the result.
     *
     * @throws ReportException when the new state cannot be used; the report then stays as it was
     */
    void change(UnaryOperator<ReportState> change);

    /** Like {@link #change}, but shows the problem as a notification. */
    void tryChange(UnaryOperator<ReportState> change);

    default String t(String key, Object... args) {
        return messages().get(key, args);
    }

    default ValueFormatter formatter() {
        return new ValueFormatter(messages().locale());
    }

    default List<ColumnInfo> columns() {
        return engine().columns(state());
    }

    default ColumnInfo column(String id) {
        return columns().stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    default String label(String id) {
        ColumnInfo c = column(id);
        return c == null ? id : c.label();
    }
}
