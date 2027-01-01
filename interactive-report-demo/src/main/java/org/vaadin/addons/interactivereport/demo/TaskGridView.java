package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import java.math.BigDecimal;
import java.util.Set;
import org.vaadin.addons.interactivereport.edit.ItemsRowWriter;
import org.vaadin.addons.interactivereport.edit.RowOperation;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.ui.InteractiveGrid;

/** Java objects that can be edited. Closed tasks can be read only. */
@Route("task-grid")
@PageTitle("Tasks grid")
public class TaskGridView extends Main {

    public TaskGridView(TaskRepository tasks, ReportStore store) {
        ReportDefinition d = DemoReports.tasks(tasks);
        d.column("startDate").group("Planning");
        d.column("endDate").group("Planning");
        d.column("cost").group("Money");
        d.column("budget").group("Money");
        InteractiveGrid grid = new InteractiveGrid(d, ItemsRowWriter.of(Task.class).onAdd(tasks::add)
                .onUpdate(tasks::replace).onDelete(tasks::remove));
        grid.editor("id").readOnly();
        grid.editor("project").required().options(() -> java.util.List.of((Object[]) TaskRepository.PROJECTS));
        grid.editor("taskName").required().maxLength(80);
        grid.editor("startDate").required();
        grid.editor("endDate").validator(r -> r.get("endDate") != null && r.get("startDate") != null
                && ((java.time.LocalDate) r.get("endDate")).isBefore((java.time.LocalDate) r.get("startDate"))
                        ? "The end is before the start" : null);
        grid.editor("status").required().options("Open", "Pending", "On-Hold", "Closed").defaultValue(() -> "Open");
        grid.editor("assignedTo").options((Object[]) TaskRepository.PEOPLE).allowOtherValues();
        grid.editor("cost").min(0).defaultValue(() -> BigDecimal.ZERO);
        grid.editor("budget").min(0).defaultValue(() -> BigDecimal.ZERO);
        grid.setRowOperations(r -> "Closed".equals(r.get("status")) ? Set.of()
                : Set.of(RowOperation.UPDATE, RowOperation.DELETE));
        grid.setReportStore(store, DemoReports.user());
        add(grid);
    }
}
