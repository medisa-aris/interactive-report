package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.select.Select;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.model.GroupBy;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Pivot;
import org.vaadin.addons.interactivereport.model.Sort;

/** Actions &gt; Data &gt; Sort, also used for the sort of a group by or pivot. */
public class SortDialog extends ReportDialog {
    private static final int ROWS = 6;

    private final transient Consumer<List<Sort>> target;
    private final transient List<Row> rows = new ArrayList<>();

    private record Row(ComboBox<String> column, Select<Boolean> descending, Select<Sort.Nulls> nulls) {
    }

    private SortDialog(ReportContext ctx, String title, Map<String, String> options, List<Sort> current,
            Consumer<List<Sort>> target) {
        super(ctx, title);
        this.target = target;
        Div list = Ui.div("ir-rows");
        for (int i = 0; i < ROWS; i++) {
            ComboBox<String> column = new ComboBox<>();
            column.setAriaLabel(ctx.t("column") + " " + (i + 1));
            column.setItemLabelGenerator(options::get);
            column.setItems(options.keySet());
            column.setPlaceholder(ctx.t("select.column"));
            column.setClearButtonVisible(true);
            Select<Boolean> descending = Ui.select(null, List.of(false, true),
                    d -> ctx.t(d ? "sort.descending" : "sort.ascending"));
            Select<Sort.Nulls> nulls = Ui.select(null, List.of(Sort.Nulls.values()), n -> ctx.t("nulls." + n));
            descending.setAriaLabel(ctx.t("sort.direction"));
            nulls.setAriaLabel(ctx.t("sort.nulls"));
            Sort s = i < current.size() ? current.get(i) : null;
            column.setValue(s != null && options.containsKey(s.column()) ? s.column() : null);
            descending.setValue(s != null && s.descending());
            nulls.setValue(s == null ? Sort.Nulls.DEFAULT : s.nulls());
            rows.add(new Row(column, descending, nulls));
            list.add(Ui.div("ir-row", new Span(String.valueOf(i + 1)), column, descending, nulls));
        }
        content(list);
        setWidth("640px");
    }

    public static SortDialog forReport(ReportContext ctx) {
        Map<String, String> options = new LinkedHashMap<>();
        ctx.columns().stream().filter(ColumnInfo::sortable).forEach(c -> options.put(c.id(), c.label()));
        return new SortDialog(ctx, "dialog.sort", options, ctx.state().sorts(),
                sorts -> ctx.change(s -> s.withSorts(sorts)));
    }

    public static SortDialog forGroupBy(ReportContext ctx) {
        GroupBy g = ctx.state().groupBy();
        Map<String, String> options = new LinkedHashMap<>();
        g.columns().forEach(c -> options.put(c, ctx.label(c)));
        int i = 0;
        for (Measure m : g.measures()) {
            options.put("#" + i++, m.label());
        }
        return new SortDialog(ctx, "dialog.groupBySort", options, g.sorts(),
                sorts -> ctx.change(s -> s.withGroupBy(s.groupBy().withSorts(sorts))));
    }

    public static SortDialog forPivot(ReportContext ctx) {
        Pivot p = ctx.state().pivot();
        Map<String, String> options = new LinkedHashMap<>();
        p.rowColumns().forEach(c -> options.put(c, ctx.label(c)));
        return new SortDialog(ctx, "dialog.pivotSort", options, p.sorts(),
                sorts -> ctx.change(s -> s.withPivot(s.pivot().withSorts(sorts))));
    }

    @Override
    protected void apply() {
        List<Sort> sorts = new ArrayList<>();
        for (Row r : rows) {
            String c = r.column().getValue();
            if (c != null && sorts.stream().noneMatch(s -> s.column().equals(c))) {
                sorts.add(new Sort(c, r.descending().getValue(), r.nulls().getValue()));
            }
        }
        target.accept(sorts);
    }
}
