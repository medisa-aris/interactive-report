package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.HasMenuItems;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.contextmenu.SubMenu;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Hr;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.menubar.MenuBarVariant;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.store.SavedReport;
import org.vaadin.addons.interactivereport.ui.Feature;

/** Search, saved reports, view buttons and the Actions menu. */
public class ReportToolbar extends Composite<Div> {

    /** What the toolbar can ask the report to do. */
    public interface Actions {
        List<SavedReport> savedReports();

        SavedReport currentReport();

        void openReport(SavedReport report);

        void saveReport();

        void renameReport();

        void reset();

        void download();

        void subscribe();

        boolean canSave();

        boolean canSubscribe();

        boolean hasDetailView();

        List<Integer> rowsPerPageOptions();

        void refreshData();

        /** Entries of the Selection menu; empty for no such menu. */
        default List<Entry> selectionMenu() {
            return List.of();
        }
    }

    /** An entry in a menu. */
    public record Entry(VaadinIcon icon, String key, Runnable action) {
    }

    private final transient ReportContext ctx;
    private final transient Actions actions;
    private final TextField search = new TextField();
    private final Div reports = Ui.div("ir-toolbar-slot");
    private final Div views = Ui.div("ir-views");
    private final MenuBar menu = new MenuBar();
    private final Div editing = Ui.div("ir-toolbar-editing");
    private final Div end = Ui.div("ir-toolbar-end");
    private String searchColumn;

    public ReportToolbar(ReportContext ctx, Actions actions) {
        this.ctx = ctx;
        this.actions = actions;
        getContent().addClassName("ir-toolbar");
        getContent().getElement().setAttribute("role", "toolbar");
        if (ctx.has(Feature.SEARCH)) {
            getContent().add(searchBox());
        }
        getContent().add(reports, views, menu, editing, end);
        menu.addThemeVariants(MenuBarVariant.TERTIARY);
    }

    /** Extra components at the end of the bar, such as a Create button. */
    public void setEndComponents(List<Component> components) {
        end.removeAll();
        end.add(components);
    }

    /** Buttons for editing, after the Actions menu. */
    public void setEditingComponents(Component... components) {
        editing.add(components);
    }

    private Component searchBox() {
        search.setPlaceholder(ctx.t("search.all"));
        search.setAriaLabel(ctx.t("search"));
        search.setClearButtonVisible(true);
        Button go = new Button(ctx.t("go"), e -> search());
        go.addThemeVariants(ButtonVariant.TERTIARY);
        search.addKeyPressListener(Key.ENTER, e -> search());
        Div box = Ui.div("ir-search");
        if (ctx.has(Feature.SEARCH_COLUMN_PICKER)) {
            Button picker = Ui.iconButton(VaadinIcon.SEARCH, ctx.t("search.column"), () -> { });
            ContextMenu columns = new ContextMenu(picker);
            columns.setOpenOnClick(true);
            columns.addOpenedChangeListener(e -> {
                if (e.isOpened()) {
                    return;
                }
                fillColumns(columns);
            });
            fillColumns(columns);
            box.add(picker);
        } else {
            search.setPrefixComponent(new Icon(VaadinIcon.SEARCH));
        }
        box.add(search, go);
        return box;
    }

    private void fillColumns(ContextMenu menu) {
        menu.removeAll();
        columnItem(menu, null, ctx.t("search.all"));
        for (ColumnInfo c : ctx.engine().displayed(ctx.state())) {
            if (c.filterable() && c.type() != ColumnType.BOOLEAN) {
                columnItem(menu, c.id(), c.label());
            }
        }
    }

    private void columnItem(ContextMenu menu, String id, String label) {
        MenuItem item = menu.addItem(label, e -> {
            searchColumn = id;
            search.setPlaceholder(id == null ? label : ctx.t("search.in", label));
            search.focus();
        });
        item.setCheckable(true);
        item.setChecked(java.util.Objects.equals(searchColumn, id));
    }

    private void search() {
        String text = search.getValue().strip();
        if (text.isEmpty()) {
            return;
        }
        ColumnInfo c = searchColumn == null ? null : ctx.column(searchColumn);
        ctx.tryChange(s -> s.addFilter(c == null ? Filter.search(text) : Filter.column(Condition.of(c.id(),
                c.type() == ColumnType.TEXT ? Operator.CONTAINS : Operator.EQ, text))));
        search.clear();
    }

    public void refresh() {
        refreshReports();
        refreshViews();
        refreshMenu();
    }

    private void refreshReports() {
        reports.removeAll();
        List<SavedReport> list = actions.savedReports();
        if (!ctx.has(Feature.REPORT_SELECTOR) || list.size() < 2) {
            return;
        }
        // Numbered per group, with the group name above its first report.
        List<String> labels = new ArrayList<>();
        Select<Integer> select = new Select<>();
        List<Integer> firsts = new ArrayList<>();
        int number = 0;
        for (int i = 0; i < list.size(); i++) {
            boolean first = i == 0 || !group(list.get(i)).equals(group(list.get(i - 1)));
            number = first ? 1 : number + 1;
            if (first) {
                firsts.add(i);
            }
            labels.add(number + ". " + list.get(i).name());
        }
        select.setItemLabelGenerator(labels::get);
        select.setItems(java.util.stream.IntStream.range(0, list.size()).boxed().toList());
        for (int i : firsts) {
            Span title = new Span(ctx.t("group." + group(list.get(i))));
            title.addClassName("ir-select-group");
            select.prependComponents(i, title);
        }
        select.setAriaLabel(ctx.t("reports"));
        SavedReport current = actions.currentReport();
        for (int i = 0; i < list.size(); i++) {
            if (current == null ? list.get(i).kind() == SavedReport.Kind.PRIMARY
                    : java.util.Objects.equals(list.get(i).id(), current.id())) {
                select.setValue(i);
            }
        }
        select.addValueChangeListener(e -> {
            if (e.getValue() != null) {
                actions.openReport(list.get(e.getValue()));
            }
        });
        reports.add(select);
    }

    private static String group(SavedReport r) {
        return r.kind().isDefault() ? "DEFAULT" : r.kind().name();
    }

    private void refreshViews() {
        views.removeAll();
        ReportState s = ctx.state();
        List<Button> buttons = new ArrayList<>();
        buttons.add(view(ViewMode.REPORT, VaadinIcon.TABLE));
        if (actions.hasDetailView()) {
            buttons.add(view(ViewMode.DETAIL, VaadinIcon.GRID_SMALL));
        }
        if (s.chart() != null) {
            buttons.add(view(ViewMode.CHART, VaadinIcon.BAR_CHART));
        }
        if (s.groupBy() != null) {
            buttons.add(view(ViewMode.GROUP_BY, VaadinIcon.LIST_OL));
        }
        if (s.pivot() != null) {
            buttons.add(view(ViewMode.PIVOT, VaadinIcon.GRID_BIG));
        }
        views.setVisible(buttons.size() > 1);
        buttons.forEach(views::add);
        if (ctx.has(Feature.ROWS_PER_PAGE_SELECTOR) && s.view() == ViewMode.REPORT) {
            Select<Integer> rows = Ui.select(null, options(), n -> ctx.t("rows.count", n));
            rows.setAriaLabel(ctx.t("menu.rowsPerPage"));
            rows.setValue(s.rowsPerPage());
            rows.addValueChangeListener(e -> ctx.tryChange(x -> x.withRowsPerPage(e.getValue())));
            reports.add(rows);
        }
    }

    private List<Integer> options() {
        List<Integer> list = new ArrayList<>(actions.rowsPerPageOptions());
        if (!list.contains(ctx.state().rowsPerPage())) {
            list.add(ctx.state().rowsPerPage());
            list.sort(null);
        }
        return list;
    }

    private Button view(ViewMode mode, VaadinIcon icon) {
        Button b = Ui.iconButton(icon, ctx.t("view." + mode), () -> ctx.tryChange(s -> s.withView(mode)));
        b.getElement().setAttribute("aria-pressed", String.valueOf(ctx.state().view() == mode));
        return b;
    }

    private void refreshMenu() {
        menu.removeAll();
        if (!ctx.has(Feature.ACTIONS_MENU)) {
            return;
        }
        ReportState s = ctx.state();
        boolean report = s.view() == ViewMode.REPORT || s.view() == ViewMode.DETAIL;
        MenuItem root = menu.addItem(ctx.t("actions"));
        SubMenu m = root.getSubMenu();
        item(m, report && ctx.has(Feature.COLUMNS), VaadinIcon.GRID_V, "menu.columns",
                () -> new ColumnsDialog(ctx).open());
        item(m, ctx.has(Feature.FILTER), VaadinIcon.FILTER, "menu.filter", () -> new FilterDialog(ctx, null).open());

        List<Consumer<SubMenu>> data = new ArrayList<>();
        entry(data, report && ctx.has(Feature.SORT), VaadinIcon.SORT, "menu.sort", () -> SortDialog.forReport(ctx).open());
        entry(data, s.view() == ViewMode.GROUP_BY && ctx.has(Feature.SORT), VaadinIcon.SORT, "dialog.groupBySort",
                () -> SortDialog.forGroupBy(ctx).open());
        entry(data, s.view() == ViewMode.PIVOT && ctx.has(Feature.SORT), VaadinIcon.SORT, "dialog.pivotSort",
                () -> SortDialog.forPivot(ctx).open());
        entry(data, report && ctx.has(Feature.AGGREGATE), VaadinIcon.PLUS_MINUS, "menu.aggregate",
                () -> new AggregateDialog(ctx).open());
        entry(data, report && ctx.has(Feature.COMPUTE), VaadinIcon.CALC, "menu.compute",
                () -> new ComputeDialog(ctx).open());
        entry(data, ctx.has(Feature.REFRESH), VaadinIcon.REFRESH, "menu.refresh", actions::refreshData);
        entry(data, ctx.has(Feature.FLASHBACK) && ctx.engine().definition().source().supportsFlashback(),
                VaadinIcon.TIME_BACKWARD, "menu.flashback", () -> new FlashbackDialog(ctx).open());
        submenu(m, VaadinIcon.TABLE, "menu.data", data);

        List<Consumer<SubMenu>> format = new ArrayList<>();
        entry(format, report && ctx.has(Feature.CONTROL_BREAK), VaadinIcon.INDENT, "menu.break",
                () -> new BreakDialog(ctx).open());
        entry(format, report && ctx.has(Feature.HIGHLIGHT), VaadinIcon.STAR, "menu.highlight",
                () -> new HighlightDialog(ctx, null).open());
        if (report && ctx.has(Feature.ROWS_PER_PAGE)) {
            format.add(sub -> {
                MenuItem rows = labelled(sub, VaadinIcon.LINES, "menu.rowsPerPage");
                for (int n : options()) {
                    MenuItem i = rows.getSubMenu().addItem(ctx.t("rows.count", n),
                            e -> ctx.tryChange(x -> x.withRowsPerPage(n)));
                    i.setCheckable(true);
                    i.setChecked(n == s.rowsPerPage());
                }
            });
        }
        if (report && ctx.has(Feature.STRETCH)) {
            format.add(sub -> {
                boolean on = Boolean.TRUE.equals(s.stretch());
                MenuItem i = sub.addItem(ctx.t("menu.stretch"), e -> ctx.tryChange(x -> x.withStretch(!on)));
                i.setCheckable(true);
                i.setChecked(on);
            });
        }
        submenu(m, VaadinIcon.WRENCH, "menu.format", format);

        List<Consumer<SubMenu>> selection = new ArrayList<>();
        if (report) {
            actions.selectionMenu().forEach(e -> entry(selection, true, e.icon(), e.key(), e.action()));
        }
        submenu(m, VaadinIcon.CHECK_SQUARE_O, "menu.selection", selection);

        boolean chart = ctx.has(Feature.CHART);
        boolean groupBy = ctx.has(Feature.GROUP_BY);
        boolean pivot = ctx.has(Feature.PIVOT);
        separator(m, chart || groupBy || pivot);
        item(m, chart, VaadinIcon.BAR_CHART, "menu.chart", () -> new ChartDialog(ctx).open());
        item(m, groupBy, VaadinIcon.LIST_OL, "menu.groupBy", () -> new GroupByDialog(ctx).open());
        item(m, pivot, VaadinIcon.GRID_BIG, "menu.pivot", () -> new PivotDialog(ctx).open());

        List<Consumer<SubMenu>> saved = new ArrayList<>();
        entry(saved, actions.canSave() && ctx.has(Feature.SAVE_REPORT), VaadinIcon.HARDDRIVE, "menu.save",
                actions::saveReport);
        entry(saved, actions.currentReport() != null && ctx.has(Feature.SAVE_REPORT)
                && actions.currentReport().kind() != SavedReport.Kind.PRIMARY, VaadinIcon.EDIT, "menu.rename",
                actions::renameReport);
        entry(saved, ctx.has(Feature.RESET), VaadinIcon.ROTATE_LEFT, "menu.reset", actions::reset);
        boolean download = ctx.has(Feature.DOWNLOAD);
        boolean subscribe = actions.canSubscribe() && ctx.has(Feature.SUBSCRIPTION);
        separator(m, !saved.isEmpty() || download || subscribe);
        submenu(m, VaadinIcon.BOOKMARK, "menu.report", saved);
        item(m, download, VaadinIcon.DOWNLOAD, "menu.download", actions::download);
        item(m, subscribe, VaadinIcon.ENVELOPE, "menu.subscription", actions::subscribe);
        separator(m, ctx.has(Feature.HELP));
        item(m, ctx.has(Feature.HELP), VaadinIcon.QUESTION_CIRCLE, "menu.help", () -> new HelpDialog(ctx).open());
    }

    private static void separator(SubMenu menu, boolean needed) {
        if (needed && !menu.getItems().isEmpty()) {
            menu.addComponent(new Hr());
        }
    }

    private void entry(List<Consumer<SubMenu>> list, boolean visible, VaadinIcon icon, String key, Runnable action) {
        if (visible) {
            list.add(sub -> item(sub, true, icon, key, action));
        }
    }

    private void submenu(SubMenu parent, VaadinIcon icon, String key, List<Consumer<SubMenu>> entries) {
        if (!entries.isEmpty()) {
            MenuItem item = labelled(parent, icon, key);
            entries.forEach(e -> e.accept(item.getSubMenu()));
        }
    }

    private MenuItem labelled(HasMenuItems parent, VaadinIcon icon, String key) {
        Icon i = new Icon(icon);
        i.addClassName("ir-menu-icon");
        MenuItem item = parent.addItem(ctx.t(key), e -> { });
        item.addComponentAsFirst(i);
        return item;
    }

    private void item(SubMenu parent, boolean visible, VaadinIcon icon, String key, Runnable action) {
        if (visible) {
            labelled(parent, icon, key).addClickListener(e -> action.run());
        }
    }
}
