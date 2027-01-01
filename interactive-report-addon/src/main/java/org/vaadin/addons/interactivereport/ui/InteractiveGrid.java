package org.vaadin.addons.interactivereport.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.router.BeforeLeaveEvent;
import com.vaadin.flow.router.BeforeLeaveObserver;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.vaadin.addons.interactivereport.edit.ColumnEditor;
import org.vaadin.addons.interactivereport.edit.EditSession;
import org.vaadin.addons.interactivereport.edit.RowChange;
import org.vaadin.addons.interactivereport.edit.RowOperation;
import org.vaadin.addons.interactivereport.edit.RowWriteException;
import org.vaadin.addons.interactivereport.edit.RowWriter;
import org.vaadin.addons.interactivereport.engine.ReportColumn;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.ui.internal.FillDialog;
import org.vaadin.addons.interactivereport.ui.internal.GridEditing;
import org.vaadin.addons.interactivereport.ui.internal.ReportToolbar;
import org.vaadin.addons.interactivereport.ui.internal.RowDialog;

/**
 * A report whose rows can be edited like a spreadsheet, modelled on the interactive grids of Oracle APEX. It does what
 * {@link InteractiveReport} does, and adds editing, a row menu, selection, column groups and frozen columns.
 *
 * <pre>{@code
 * var grid = new InteractiveGrid(definition, SqlRowWriter.table(dataSource, "task", "id").columns("name", "cost"));
 * grid.editor("name").required();
 * grid.editor("cost").min(0);
 * add(grid);
 * }</pre>
 *
 * Changes are kept until the user chooses Save, and then written all at once. Until then they survive sorting,
 * filtering and turning pages, but totals, charts and downloads show the stored data.
 */
@JsModule("./ir/ir-grid-editing.ts")
public class InteractiveGrid extends InteractiveReport implements BeforeLeaveObserver {
    private final transient RowWriter writer;
    private final transient Map<String, ColumnEditor> editors = new LinkedHashMap<>();
    private final transient EditSession session;
    private final transient GridEditing editing;
    private final transient List<Consumer<List<RowChange>>> saveListeners = new ArrayList<>();
    private final Button edit = new Button();
    private final Button save = new Button();
    private final Button add = new Button();
    private transient Set<RowOperation> operations = EnumSet.allOf(RowOperation.class);
    private transient Function<ReportRow, Set<RowOperation>> rowOperations = row -> operations;

    /** A grid that can only be read. */
    public InteractiveGrid(ReportDefinition definition) {
        this(definition, null);
    }

    /**
     * @param definition needs a {@link ReportDefinition#rowKey key}, which tells the changed rows apart
     * @param writer     stores the changes
     */
    public InteractiveGrid(ReportDefinition definition, RowWriter writer) {
        super(definition);
        this.writer = writer;
        for (ReportColumn c : definition.columns()) {
            ColumnEditor editor = new ColumnEditor(c);
            editors.put(c.id(), editor);
            if (writer != null && !writer.writes(c.id())) {
                editor.readOnly();
            }
        }
        definition.keyColumns().forEach(k -> editors.get(k).readOnlyOnUpdate());
        session = writer == null ? null : new EditSession(definition.keyColumns(), editors,
                (key, args) -> messages.get(key, args));
        if (session != null) {
            session.setAllowed(row -> {
                Set<RowOperation> allowed = EnumSet.noneOf(RowOperation.class);
                allowed.addAll(rowOperations.apply(row));
                allowed.retainAll(operations);
                return allowed;
            });
        }
        editing = new GridEditing(context, new Host(), session, editors);
        gridOptions.editing = editing;
        getContent().addClassName("interactive-grid");
        setPagination(PaginationType.PAGES);
        enable(Feature.REFRESH, Feature.FREEZE, Feature.STRETCH);
        disable(Feature.COMPUTE, Feature.GROUP_BY, Feature.PIVOT);
        edit.addClickListener(e -> {
            editing.setEditMode(!editing.editMode());
            updateButtons();
        });
        edit.addThemeVariants(ButtonVariant.TERTIARY);
        save.addClickListener(e -> save());
        save.addThemeVariants(ButtonVariant.PRIMARY);
        add.addClickListener(e -> editing.attempt(this::addRow));
        add.addThemeVariants(ButtonVariant.TERTIARY);
        add.setIcon(new Icon(VaadinIcon.PLUS));
    }

    // ---- configuration ----

    /** How a column is edited. Every column of the report can be edited until you say otherwise. */
    public ColumnEditor editor(String column) {
        ColumnEditor e = editors.get(column);
        if (e == null) {
            throw new IllegalArgumentException("No column " + column + "; available: " + editors.keySet());
        }
        return e;
    }

    /** What users may do. Without this they may add, change and delete rows. */
    public InteractiveGrid setOperations(RowOperation... allowed) {
        operations = EnumSet.noneOf(RowOperation.class);
        operations.addAll(List.of(allowed));
        return this;
    }

    /** Limits what users may do with a stored row, for example to keep closed orders as they are. */
    public InteractiveGrid setRowOperations(Function<ReportRow, Set<RowOperation>> allowed) {
        rowOperations = allowed;
        return this;
    }

    /** Called after the changes were saved. */
    public InteractiveGrid addSaveListener(Consumer<List<RowChange>> listener) {
        saveListeners.add(listener);
        return this;
    }

    // ---- editing ----

    public boolean hasChanges() {
        return session != null && !session.isEmpty();
    }

    /** Adds an empty row at the top and starts editing it. */
    public void addRow() {
        requireEditable();
        editing.add();
    }

    /** Forgets all changes that were not saved. */
    public void revertAll() {
        requireEditable();
        editing.stop();
        session.clear();
        refresh();
    }

    private void requireEditable() {
        if (!editing.active()) {
            throw new IllegalStateException("This grid cannot be edited now");
        }
    }

    /**
     * Checks and writes the changes.
     *
     * @return false when something has to be corrected first; the grid then shows where
     */
    public boolean save() {
        requireEditable();
        editing.stop();
        if (session.isEmpty()) {
            return true;
        }
        int bad = session.validate();
        if (bad > 0) {
            editing.refresh(false);
            problem(messages.get("grid.fix", bad));
            return false;
        }
        List<RowChange> changes = session.changes();
        try {
            writer.save(changes);
        } catch (RowWriteException e) {
            String message = e.reason() == RowWriteException.Reason.OTHER ? e.getMessage()
                    : messages.get("grid.reason." + e.reason());
            session.fail(e.change(), message);
            editing.refresh(false);
            problem(message);
            return false;
        } catch (ReportException e) {
            problem(e.getMessage());
            return false;
        }
        session.clear();
        refresh();
        Notification.show(messages.get("grid.saved", changes.size()), 3000, Notification.Position.BOTTOM_START)
                .addThemeVariants(NotificationVariant.SUCCESS);
        saveListeners.forEach(l -> l.accept(changes));
        return true;
    }

    private static void problem(String message) {
        Notification.show(message, 6000, Notification.Position.MIDDLE).addThemeVariants(NotificationVariant.ERROR);
    }

    @Override
    public void beforeLeave(BeforeLeaveEvent event) {
        if (!hasChanges()) {
            return;
        }
        BeforeLeaveEvent.ContinueNavigationAction leave = event.postpone();
        ConfirmDialog dialog = new ConfirmDialog(messages.get("grid.leave"), messages.get("grid.leave.text"),
                messages.get("grid.leave.discard"), e -> {
                    session.clear();
                    updateButtons();
                    leave.proceed();
                }, messages.get("grid.leave.stay"), e -> leave.cancel());
        dialog.setConfirmButtonTheme("error primary");
        dialog.open();
    }

    // ---- hooks of the report ----

    @Override
    void prepareToolbar(ReportToolbar bar) {
        if (session != null) {
            session.setAdding(operations.contains(RowOperation.ADD));
            edit.setText(messages.get("grid.edit"));
            add.setText(messages.get("grid.addRow"));
            bar.setEditingComponents(edit, save, add);
        }
    }

    @Override
    void beforeRender() {
        editing.stop();
        updateButtons();
    }

    private void updateButtons() {
        if (session == null) {
            return;
        }
        boolean rows = editing.active() && getState().view() == ViewMode.REPORT;
        edit.setVisible(rows && operations.contains(RowOperation.UPDATE));
        edit.getElement().setAttribute("aria-pressed", String.valueOf(editing.editMode()));
        add.setVisible(rows && editing.canAdd());
        save.setVisible(editing.active());
        save.setEnabled(hasChanges());
        save.setText(hasChanges() ? messages.get("grid.saveCount", session.size()) : messages.get("grid.save"));
        getElement().executeJs("window.Vaadin.InteractiveGrid.guard(this, $0)", hasChanges());
    }

    @Override
    List<ReportToolbar.Entry> selectionMenu() {
        List<ReportToolbar.Entry> list = new ArrayList<>();
        list.add(new ReportToolbar.Entry(VaadinIcon.CLIPBOARD_TEXT, "grid.copy", () -> withSelection(rows ->
                getElement().executeJs("return navigator.clipboard.writeText($0)", editing.asText(rows)).then(
                        ok -> Notification.show(messages.get("grid.copied", rows.size())),
                        error -> problem(messages.get("grid.notCopied"))))));
        if (editing.active()) {
            list.add(new ReportToolbar.Entry(VaadinIcon.PENCIL, "grid.fill", () -> withSelection(rows ->
                    new FillDialog(context, editing, rows).open())));
            if (editing.canAdd()) {
                list.add(new ReportToolbar.Entry(VaadinIcon.COPY_O, "grid.duplicate",
                        () -> withSelection(editing::duplicate)));
            }
            if (operations.contains(RowOperation.DELETE)) {
                list.add(new ReportToolbar.Entry(VaadinIcon.TRASH, "grid.delete",
                        () -> withSelection(editing::delete)));
            }
            list.add(new ReportToolbar.Entry(VaadinIcon.ARROW_BACKWARD, "grid.revert",
                    () -> withSelection(editing::revert)));
            list.add(new ReportToolbar.Entry(VaadinIcon.ROTATE_LEFT, "grid.revertAll", this::revertAll));
        }
        return list;
    }

    private void withSelection(Consumer<List<ReportRow>> action) {
        List<ReportRow> rows = editing.selection();
        if (rows.isEmpty()) {
            Notification.show(messages.get("grid.selectFirst"));
        } else {
            editing.attempt(() -> action.accept(rows));
        }
    }

    private final class Host implements GridEditing.Host {
        @Override
        public void render() {
            renderSafely();
        }

        @Override
        public void changed() {
            updateButtons();
            int selected = editing.selection().size();
            paginationBar.setNote(selected == 0 ? "" : messages.get("grid.selected", selected));
        }

        @Override
        public void openRow(ReportRow row, long index) {
            if (session == null) {
                InteractiveGrid.this.openRow(index);
            } else {
                editing.stop();
                new RowDialog(context, editing, row).open();
            }
        }
    }
}
