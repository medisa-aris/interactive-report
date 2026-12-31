package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.Grid.Column;
import com.vaadin.flow.component.grid.HeaderRow;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import java.util.ArrayList;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ReportTable;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Shows the result of a group by or a pivot. */
public class TableView extends Composite<Div> {
    private static final int MAX_NATURAL_HEIGHT = 50;

    public TableView(ReportContext ctx, ReportTable table) {
        ValueFormatter formatter = ctx.formatter();
        Grid<Object[]> grid = new Grid<>();
        grid.addClassName("ir-grid");
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        List<Column<Object[]>> columns = new ArrayList<>();
        for (int i = 0; i < table.columns().size(); i++) {
            int index = i;
            ReportTable.Column c = table.columns().get(i);
            Column<Object[]> column = grid.addColumn(row -> formatter.format(row[index], c.format()))
                    .setHeader(c.label()).setResizable(true).setAutoWidth(true);
            if (c.type() == ColumnType.NUMBER) {
                column.setTextAlign(ColumnTextAlign.END);
            }
            if (table.totals() != null) {
                Span total = new Span(formatter.format(table.totals()[i], c.format()));
                total.addClassName("ir-total-text");
                column.setFooter(total);
            }
            columns.add(column);
        }
        if (table.columns().stream().anyMatch(c -> c.group() != null)) {
            addGroups(grid, table, columns);
        }
        boolean natural = table.rows().size() <= MAX_NATURAL_HEIGHT;
        grid.setAllRowsVisible(natural);
        if (!natural) {
            grid.setHeight("70vh");
        }
        grid.setEmptyStateText(ctx.t("report.empty"));
        grid.setItems(table.rows());
        getContent().add(grid);
        if (table.truncated()) {
            getContent().add(new Paragraph(ctx.t("table.truncated", table.rows().size())));
        }
    }

    private static void addGroups(Grid<Object[]> grid, ReportTable table, List<Column<Object[]>> columns) {
        HeaderRow top = grid.prependHeaderRow();
        for (int i = 0; i < columns.size();) {
            String group = table.columns().get(i).group();
            int end = i + 1;
            while (group != null && end < columns.size() && group.equals(table.columns().get(end).group())) {
                end++;
            }
            if (group != null) {
                HeaderRow.HeaderCell cell = end - i > 1
                        ? top.join(columns.subList(i, end).toArray(Column[]::new)) : top.getCell(columns.get(i));
                cell.setText(group);
            }
            i = end;
        }
    }
}
