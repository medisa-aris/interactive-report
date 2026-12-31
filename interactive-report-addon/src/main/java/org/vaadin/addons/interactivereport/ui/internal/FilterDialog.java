package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import org.vaadin.addons.interactivereport.model.Filter;

/** Actions &gt; Filter: a condition on a column, or an expression over the whole row. */
public class FilterDialog extends ReportDialog {
    private final Filter edited;
    private final ConditionField condition;
    private final TextField name;
    private final ExpressionField expression;
    private final TabSheet tabs = new TabSheet();
    private final Tab rowTab;

    /** @param edited the filter to change, or null for a new one */
    public FilterDialog(ReportContext ctx, Filter edited) {
        super(ctx, "dialog.filter");
        this.edited = edited;
        condition = new ConditionField(ctx);
        name = new TextField(ctx.t("name"));
        name.setWidthFull();
        expression = new ExpressionField(ctx, ctx.t("filter.expression"), ctx.columns(), false,
                List.of("A = 'Closed'", "B IN ('Open', 'Pending') AND C > 1000", "D < SYSDATE - 30"));
        tabs.setWidthFull();
        tabs.add(tab(VaadinIcon.GRID_V, ctx.t("filter.column")), condition);
        rowTab = tabs.add(tab(VaadinIcon.LINES, ctx.t("filter.row")), Ui.div("ir-form", name, expression));
        content(tabs);
        setWidth("720px");
        if (edited != null && edited.kind() == Filter.Kind.ROW) {
            tabs.setSelectedTab(rowTab);
            name.setValue(edited.name() == null ? "" : edited.name());
            expression.setValue(edited.text());
        } else if (edited != null) {
            condition.setValue(edited.condition());
        }
        if (edited != null) {
            deleteButton(() -> ctx.change(s -> s.removeFilter(edited.id())));
        }
    }

    private static Tab tab(VaadinIcon icon, String text) {
        Tab tab = new Tab(text);
        tab.addComponentAsFirst(new Icon(icon));
        return tab;
    }

    @Override
    protected void apply() {
        Filter f = tabs.getSelectedTab() == rowTab
                ? Filter.row(Ui.blankToNull(name.getValue()), required(expression.read(), ctx.t("error.expression")))
                : Filter.column(condition.read());
        ctx.change(s -> s.putFilter(edited == null ? f : f.withId(edited.id()).withEnabled(edited.enabled())));
    }
}
