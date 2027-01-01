package org.vaadin.addons.interactivereport.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.browserless.BrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.vaadin.addons.interactivereport.edit.EditSession;
import org.vaadin.addons.interactivereport.edit.ItemsRowWriter;
import org.vaadin.addons.interactivereport.edit.RowChange;
import org.vaadin.addons.interactivereport.edit.RowOperation;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.engine.TaskData;
import org.vaadin.addons.interactivereport.engine.TaskData.Task;
import org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ControlBreak;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Sort;

class InteractiveGridTest extends BrowserlessTest {
    private final List<Task> store = new CopyOnWriteArrayList<>(TaskData.TASKS);
    private final List<RowChange> saved = new ArrayList<>();
    private InteractiveGrid grid;
    private EditSession session;

    @BeforeEach
    void open() {
        UI.getCurrent().setLocale(Locale.ENGLISH);
        ReportDefinition d = new ReportDefinition("edit", "Edit", ItemsReportSource.of(Task.class,
                () -> List.copyOf(store))).rowKey("id");
        d.column("cost").group("Money");
        d.column("budget").group("Money");
        grid = new InteractiveGrid(d, ItemsRowWriter.of(Task.class).onAdd(store::add).onDelete(store::remove)
                .onUpdate((before, after) -> {
                    int i = store.indexOf(before);
                    if (i < 0) {
                        throw new ReportException("Changed by somebody else");
                    }
                    store.set(i, after);
                }));
        grid.editor("project").required();
        grid.editor("cost").min(-1000);
        grid.addSaveListener(saved::addAll);
        session = grid.gridOptions.editing.session();
    }

    private void show() {
        UI.getCurrent().add(grid);
        roundTrip();
    }

    private ReportRow row(int i) {
        return grid.engine.fetch(grid.getState(), i, 1).getFirst();
    }

    private Button button(String text) {
        return find(Button.class, grid).withTextContaining(text).first();
    }

    private boolean shows(String text) {
        return find(Span.class, grid).all().stream().anyMatch(s -> s.isVisible() && s.getText().contains(text));
    }

    private Grid<?> table() {
        return find(Grid.class, grid).single();
    }

    @Test
    void savesWhatWasEdited() {
        show();
        assertTrue(shows("1 - 15 of 200"));
        assertFalse(button("Save").isEnabled());
        ReportRow first = row(0);
        session.set(first, "cost", 77);
        // The change stays when the rows are shown in another order.
        grid.setState(grid.getState().withSorts(List.of(Sort.desc("id"))));
        assertEquals("Save (1)", button("Save").getText());
        test(button("Save")).click();
        assertEquals(1, saved.size());
        assertEquals(new BigDecimal("77"), store.stream().filter(t -> t.id() == ((BigDecimal) first.get("id"))
                .intValue()).findFirst().orElseThrow().cost().stripTrailingZeros());
        assertFalse(grid.hasChanges());
    }

    @Test
    void wrongValuesAreNotSaved() {
        show();
        session.set(row(0), "project", "");
        session.set(row(1), "cost", -5000);
        assertFalse(grid.save());
        assertEquals(TaskData.TASKS, store);
        assertTrue(grid.hasChanges());
        assertNotNull(find(Notification.class).first());
        grid.revertAll();
        assertFalse(grid.hasChanges());
        assertTrue(grid.save());
    }

    @Test
    void aConflictIsShownAtTheRow() {
        show();
        ReportRow first = row(0);
        session.set(first, "cost", 1);
        store.remove(0);
        assertFalse(grid.save());
        assertEquals("Changed by somebody else", session.rowError(first));
        assertEquals(199, store.size());
    }

    @Test
    void newRowsComeFirst() {
        show();
        test(button("Add Row")).click();
        roundTrip();
        assertEquals(16, table().getListDataView().getItems().count());
        ReportRow added = session.newRows().getFirst();
        assertFalse(grid.save());
        assertEquals("Enter a value", session.error(added, "project"));
        session.set(added, "project", "New one");
        session.set(added, "id", 1000);
        assertTrue(grid.save());
        assertEquals("New one", store.getLast().project());
        assertTrue(shows("of 201"));
    }

    @Test
    void newRowsWorkWithControlBreaksAndNoResults() {
        show();
        grid.setState(grid.getState().withBreaks(List.of(new ControlBreak("project", true))));
        grid.addRow();
        assertTrue(grid.hasChanges());
        grid.revertAll();
        grid.setState(grid.getState().addFilter(Filter.search("there is no such text")));
        grid.addRow();
        // The heading "New rows" and the row itself.
        assertEquals(2, table().getListDataView().getItems().count());
    }

    @Test
    void deletesSelectedRows() {
        show();
        ReportRow first = row(0);
        grid.gridOptions.editing.delete(List.of(first, row(1)));
        assertTrue(session.isDeleted(first));
        assertEquals(200, store.size());
        assertTrue(grid.save());
        assertEquals(198, store.size());
    }

    @Test
    void operationsCanBeLimited() {
        grid.setOperations(RowOperation.UPDATE);
        grid.setRowOperations(r -> "Closed".equals(r.get("status")) ? Set.of() : Set.of(RowOperation.values()));
        show();
        assertTrue(find(Button.class, grid).all().stream().noneMatch(b -> b.isVisible()
                && "Add Row".equals(b.getText())));
        assertThrows(ReportException.class, () -> session.delete(row(0)));
        ReportRow closed = grid.engine.fetch(grid.getState(), 0, 200).stream()
                .filter(r -> "Closed".equals(r.get("status"))).findFirst().orElseThrow();
        assertThrows(ReportException.class, () -> session.set(closed, "cost", 1));
    }

    @Test
    void showsPageNumbersAndColumnGroups() {
        show();
        test(find(Button.class, grid).withAriaLabel("Last page").single()).click();
        assertTrue(shows("196 - 200 of 200"));
        test(find(Button.class, grid).withText("13").single()).click();
        assertTrue(shows("181 - 195 of 200"));
        assertEquals(2, table().getHeaderRows().size());
        grid.setState(grid.getState().withFrozenColumn("name").withStretch(true));
        assertTrue(table().getColumnByKey("project").isFrozen());
        assertFalse(table().getColumnByKey("status").isFrozen());
        assertEquals(1, table().getColumnByKey("cost").getFlexGrow());
    }

    @Test
    void copiesAsText() {
        show();
        String text = grid.gridOptions.editing.asText(List.of(row(0)));
        assertTrue(text.startsWith("ID\tProject\t"), text);
        assertEquals(2, text.split("\n").length);
    }

    @Test
    void aGridWithoutWriterIsReadOnly() {
        grid = new InteractiveGrid(TaskData.sql());
        show();
        // The rows come first and their number follows, because counting can take a while.
        assertTrue(shows("1 - 15"));
        assertFalse(shows("of 200"));
        grid.showTotal.run();
        assertTrue(shows("1 - 15 of 200"));
        assertThrows(IllegalStateException.class, grid::addRow);
        assertTrue(find(Dialog.class).all().isEmpty());
    }

    @Test
    void editingNeedsAKey() {
        ReportDefinition d = new ReportDefinition("x", "X", ItemsReportSource.of(Task.class, () -> store));
        assertThrows(IllegalArgumentException.class, () -> new InteractiveGrid(d, changes -> {
        }));
    }
}
