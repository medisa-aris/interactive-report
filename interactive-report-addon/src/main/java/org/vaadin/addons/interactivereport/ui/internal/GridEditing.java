package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.Grid.Column;
import com.vaadin.flow.component.grid.contextmenu.GridContextMenu;
import com.vaadin.flow.component.html.Hr;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.data.binder.Binder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.vaadin.addons.interactivereport.edit.ColumnEditor;
import org.vaadin.addons.interactivereport.edit.EditSession;
import org.vaadin.addons.interactivereport.edit.RowOperation;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.ReportRow;

/** Connects the unsaved changes of an interactive grid with the Vaadin Grid: cell editors, row menu and selection. */
public final class GridEditing {

    /** What the editing needs from the interactive grid around it. */
    public interface Host {
        /** Shows the rows again, for example after a row was added. */
        void render();

        /** Called when the changes or the selection are different. */
        void changed();

        /** Shows one row as a form. */
        void openRow(ReportRow row, long index);
    }

    private final ReportContext ctx;
    private final Host host;
    private final EditSession session;
    private final Map<String, ColumnEditor> editors;
    private final Map<String, Component> fields = new HashMap<>();
    private Grid<GridRow> grid;
    private List<ColumnInfo> columns = List.of();
    private boolean editMode;
    private String focus;

    /** @param session null for a grid without editing */
    public GridEditing(ReportContext ctx, Host host, EditSession session, Map<String, ColumnEditor> editors) {
        this.ctx = ctx;
        this.host = host;
        this.session = session;
        this.editors = editors;
    }

    public EditSession session() {
        return session;
    }

    /** Data of the past cannot be changed. */
    public boolean active() {
        return session != null && ctx.state().flashbackMinutes() == null;
    }

    public boolean editMode() {
        return editMode && active();
    }

    public void setEditMode(boolean value) {
        editMode = value;
        if (!value) {
            stop();
        }
    }

    // ---- used by the grid view ----

    List<GridRow.Data> newRows() {
        List<GridRow.Data> result = new ArrayList<>();
        if (active()) {
            session.newRows().forEach(r -> result.add(new GridRow.Data(-1, r, List.of())));
        }
        return result;
    }

    public boolean hasNewRows() {
        return !newRows().isEmpty();
    }

    Object value(ReportRow row, ColumnInfo c) {
        return c.computed() && isNew(row) ? null : session == null || c.computed() ? row.get(c.id())
                : session.value(row, c.id());
    }

    private boolean isNew(ReportRow row) {
        return session != null && session.isNew(row);
    }

    String rowPart(ReportRow row) {
        if (session == null || !session.isChanged(row)) {
            return null;
        }
        return (session.isDeleted(row) ? "ir-deleted" : session.isNew(row) ? "ir-new" : "ir-edited")
                + (session.hasErrors(row) ? " ir-bad-row" : "");
    }

    String cellPart(ReportRow row, ColumnInfo c) {
        if (session == null) {
            return null;
        }
        return session.error(row, c.id()) != null ? "ir-invalid"
                : session.isChanged(row, c.id()) ? "ir-changed" : null;
    }

    private String tooltip(ReportRow row, ColumnInfo c) {
        String error = session.error(row, c.id());
        return error != null ? error : session.rowError(row);
    }

    /** Prepares a grid whose columns have just been added. */
    void install(Grid<GridRow> newGrid, List<ColumnInfo> shown) {
        grid = newGrid;
        columns = shown;
        fields.clear();
        grid.setSelectionMode(Grid.SelectionMode.MULTI);
        grid.setItemSelectableProvider(r -> r instanceof GridRow.Data);
        if (grid.getSelectionModel() instanceof com.vaadin.flow.component.grid.GridMultiSelectionModel<?> m) {
            m.setSelectionColumnFrozen(true);
        }
        grid.addSelectionListener(e -> host.changed());
        rowMenu();
        if (session == null) {
            return;
        }
        grid.getEditor().setBinder(new Binder<>());
        for (ColumnInfo c : shown) {
            Column<GridRow> column = grid.getColumnByKey(c.id());
            column.setTooltipGenerator(r -> r instanceof GridRow.Data d ? tooltip(d.row(), c) : null);
            column.getElement().setAttribute("data-column", c.id());
            if (!c.computed()) {
                column.setEditorComponent(r -> editorComponent(r, c));
            }
        }
        grid.getEditor().addOpenListener(e -> {
            Component f = fields.get(focus);
            if (f != null) {
                // The field gets its place in the page after this response.
                f.getElement().executeJs("setTimeout(() => { this.focus(); this.inputElement?.select?.(); })");
            }
        });
        grid.addItemClickListener(e -> {
            if (editMode() && e.getColumn() != null) {
                start(e.getItem(), e.getColumn().getKey());
            }
        });
        grid.addItemDoubleClickListener(e -> {
            if (!editMode() && e.getColumn() != null) {
                start(e.getItem(), e.getColumn().getKey());
            }
        });
        grid.getElement().executeJs("window.Vaadin.InteractiveGrid.init(this)");
        grid.getElement().addEventListener("ir-edit", e -> {
            var d = e.getEventData();
            key(d.get("event.detail.action").asString(), d.get("event.detail.wrap").asBoolean(),
                    d.get("event.detail.key").asString(), d.get("event.detail.column").asString());
        }).addEventData("event.detail.action").addEventData("event.detail.wrap").addEventData("event.detail.key")
                .addEventData("event.detail.column");
    }

    // ---- editing cells ----

    private Component editorComponent(GridRow r, ColumnInfo c) {
        if (!(r instanceof GridRow.Data d) || !session.canEdit(d.row(), c.id())) {
            fields.remove(c.id());
            return new Span(r instanceof GridRow.Data d ? text(d.row(), c) : "");
        }
        Component[] field = new Component[1];
        field[0] = CellFields.create(ctx, c, editors.get(c.id()), session.value(d.row(), c.id()), v -> {
            session.set(d.row(), c.id(), v);
            CellFields.error(field[0], session.error(d.row(), c.id()));
            host.changed();
        });
        field[0].addClassName("ir-cell-field");
        if (field[0] instanceof com.vaadin.flow.component.HasAriaLabel a) {
            a.setAriaLabel(c.label());
        } else if (field[0] instanceof HasLabel) {
            field[0].getElement().setAttribute("aria-label", c.label());
        }
        CellFields.error(field[0], session.error(d.row(), c.id()));
        fields.put(c.id(), field[0]);
        return field[0];
    }

    String text(ReportRow row, ColumnInfo c) {
        Object v = value(row, c);
        return v instanceof Boolean ? ctx.t("value." + v) : ctx.formatter().format(v, c.format());
    }

    /** Opens the editors of a row and puts the cursor in the given column, or the first one that can be edited. */
    private void start(GridRow r, String column) {
        if (!active() || !(r instanceof GridRow.Data d) || r.equals(grid.getEditor().getItem())) {
            return;
        }
        List<String> possible = columns.stream().map(ColumnInfo::id).filter(c -> session.canEdit(d.row(), c)).toList();
        if (possible.isEmpty()) {
            return;
        }
        focus = possible.contains(column) ? column : possible.getFirst();
        grid.getEditor().editItem(r);
    }

    /** Closes the cell editors. The changes stay, to be saved later. */
    public void stop() {
        if (grid != null && session != null && grid.getEditor().isOpen()) {
            grid.getEditor().closeEditor();
        }
    }

    private void key(String action, boolean wrap, String rowKey, String column) {
        if (action.equals("start")) {
            GridRow r = grid.getDataCommunicator().getKeyMapper().get(rowKey);
            if (r != null) {
                start(r, column);
            }
            return;
        }
        GridRow now = grid.getEditor().getItem();
        stop();
        if (action.equals("stop") || now == null || !isPaged()) {
            return;
        }
        List<GridRow> rows = grid.getListDataView().getItems().toList();
        int step = action.equals("up") ? -1 : 1;
        for (int i = rows.indexOf(now) + step; i >= 0 && i < rows.size(); i += step) {
            if (rows.get(i) instanceof GridRow.Data d && !session.isDeleted(d.row())) {
                String target = wrap ? columns.get(step > 0 ? 0 : columns.size() - 1).id() : focus;
                start(rows.get(i), target);
                return;
            }
        }
    }

    private boolean isPaged() {
        return grid.getDataProvider() instanceof com.vaadin.flow.data.provider.ListDataProvider<?>;
    }

    /** Starts editing a row that was just added. */
    public void editFirstNewRow() {
        List<GridRow.Data> rows = newRows();
        if (!rows.isEmpty() && grid != null) {
            start(rows.getFirst(), null);
        }
    }

    // ---- rows ----

    public List<ReportRow> selection() {
        return grid == null ? List.of() : grid.getSelectedItems().stream()
                .filter(GridRow.Data.class::isInstance).map(r -> ((GridRow.Data) r).row()).toList();
    }

    private void rowMenu() {
        GridContextMenu<GridRow> menu = new GridContextMenu<>(grid);
        menu.setDynamicContentProvider(c -> {
            menu.removeAll();
            if (!(c.item() instanceof GridRow.Data d)) {
                return false;
            }
            ReportRow row = d.row();
            entry(menu, VaadinIcon.FORM, "grid.singleRow", () -> host.openRow(row, d.index()));
            if (active()) {
                boolean deleted = session.isDeleted(row);
                if (canAdd()) {
                    entry(menu, VaadinIcon.PLUS, "grid.addRow", this::add);
                    if (!deleted) {
                        entry(menu, VaadinIcon.COPY_O, "grid.duplicate", () -> duplicate(List.of(row)));
                    }
                }
                if (!deleted && session.can(row, RowOperation.DELETE)) {
                    entry(menu, VaadinIcon.TRASH, "grid.delete", () -> delete(List.of(row)));
                }
                if (session.isChanged(row)) {
                    menu.addComponent(new Hr());
                    entry(menu, VaadinIcon.ARROW_BACKWARD, "grid.revert", () -> revert(List.of(row)));
                }
            }
            return true;
        });
    }

    private void entry(GridContextMenu<GridRow> menu, VaadinIcon icon, String key, Runnable action) {
        Icon i = new Icon(icon);
        i.addClassName("ir-menu-icon");
        var item = menu.addItem(ctx.t(key), e -> attempt(action));
        item.addComponentAsFirst(i);
    }

    /** Runs an action and shows a problem as a notification. */
    public void attempt(Runnable action) {
        try {
            action.run();
        } catch (ReportException e) {
            Notification.show(e.getMessage(), 6000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.ERROR);
        }
    }

    public boolean canAdd() {
        return active() && session.canAdd();
    }

    public void add() {
        stop();
        session.add();
        host.render();
        editFirstNewRow();
    }

    public void duplicate(List<ReportRow> rows) {
        stop();
        rows.reversed().forEach(session::duplicate);
        host.render();
        editFirstNewRow();
    }

    public void delete(List<ReportRow> rows) {
        stop();
        boolean redraw = rows.stream().anyMatch(session::isNew);
        rows.forEach(session::delete);
        refresh(redraw);
    }

    public void revert(List<ReportRow> rows) {
        stop();
        boolean redraw = rows.stream().anyMatch(session::isNew);
        rows.forEach(session::revert);
        refresh(redraw);
    }

    /** Puts one value in a column of several rows. */
    public void fill(List<ReportRow> rows, String column, Object value) {
        stop();
        rows.stream().filter(r -> session.canEdit(r, column)).forEach(r -> session.set(r, column, value));
        refresh(false);
    }

    /** @param redraw true when the number of rows changed */
    public void refresh(boolean redraw) {
        if (redraw) {
            host.render();
        } else if (grid != null) {
            grid.getDataProvider().refreshAll();
            host.changed();
        }
    }

    /** The selected rows with their headings, ready to paste in a spreadsheet. */
    public String asText(List<ReportRow> rows) {
        StringBuilder out = new StringBuilder(line(columns, ColumnInfo::label));
        rows.forEach(r -> out.append(line(columns, c -> text(r, c))));
        return out.toString();
    }

    private static String line(List<ColumnInfo> columns, Function<ColumnInfo, String> cell) {
        return String.join("\t", columns.stream().map(cell).map(t -> t.replaceAll("[\t\r\n]+", " ")).toList()) + "\n";
    }

    /** Columns that can be changed in at least one of the rows. */
    List<ColumnInfo> editable(List<ReportRow> rows) {
        return ctx.columns().stream().filter(c -> !c.computed()
                && rows.stream().anyMatch(r -> session.canEdit(r, c.id()))).toList();
    }

    ColumnEditor editor(String column) {
        return editors.get(column);
    }
}
