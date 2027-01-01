package org.vaadin.addons.interactivereport.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.HasStyle;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.router.QueryParameters;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.engine.Restriction;
import org.vaadin.addons.interactivereport.export.ExportFormat;
import org.vaadin.addons.interactivereport.mail.ReportMailer;
import org.vaadin.addons.interactivereport.mail.SubscriptionService;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.store.ReportUser;
import org.vaadin.addons.interactivereport.store.SavedReport;
import org.vaadin.addons.interactivereport.store.SavedReports;
import org.vaadin.addons.interactivereport.ui.internal.ChartView;
import org.vaadin.addons.interactivereport.ui.internal.DownloadDialog;
import org.vaadin.addons.interactivereport.ui.internal.FilterChipBar;
import org.vaadin.addons.interactivereport.ui.internal.PaginationBar;
import org.vaadin.addons.interactivereport.ui.internal.ReportContext;
import org.vaadin.addons.interactivereport.ui.internal.ReportGridView;
import org.vaadin.addons.interactivereport.ui.internal.ReportToolbar;
import org.vaadin.addons.interactivereport.ui.internal.SaveReportDialog;
import org.vaadin.addons.interactivereport.ui.internal.SingleRowView;
import org.vaadin.addons.interactivereport.ui.internal.SubscriptionDialog;
import org.vaadin.addons.interactivereport.ui.internal.TableView;

/**
 * A report that users can shape themselves, modelled on the interactive reports of Oracle APEX.
 *
 * <pre>{@code
 * var definition = new ReportDefinition("tasks", "Tasks", ItemsReportSource.of(Task.class, repository::findAll));
 * definition.column("cost").format("#,##0");
 * add(new InteractiveReport(definition));
 * }</pre>
 *
 * Configure the component before it is attached; the first rendering happens on attach.
 */
@CssImport("./ir/interactive-report.css")
public class InteractiveReport extends Composite<Div> implements HasSize, HasStyle {
    private static final Logger LOG = LoggerFactory.getLogger(InteractiveReport.class);

    final transient ReportEngine engine;
    final transient ReportContext context = new Context();
    private final Set<Feature> disabled = EnumSet.of(Feature.ROWS_PER_PAGE_SELECTOR, Feature.REFRESH, Feature.FREEZE,
            Feature.STRETCH);
    final ReportGridView.Options gridOptions = new ReportGridView.Options();
    private final List<Component> toolbarComponents = new ArrayList<>();
    private final transient List<Consumer<ReportState>> stateListeners = new ArrayList<>();

    private PaginationType pagination = PaginationType.X_TO_Y_OF_Z;
    private List<Integer> rowsPerPageOptions = List.of(5, 10, 15, 25, 50, 100, 500);
    private List<ExportFormat> downloadFormats = List.of(ExportFormat.values());
    private transient SavedReports savedReports;
    private transient ReportMailer mailer;
    private transient SubscriptionService subscriptions;
    private transient Function<ReportRow, Component> detailRenderer;
    private transient List<Filter> urlFilters = List.of();
    transient ReportMessages messages;

    private ReportState state;
    private transient SavedReport current;
    long offset;
    /** Shows the number of rows as soon as it is known; null when it is, or when nobody waits for it. */
    transient Runnable showTotal;
    /** Position of the row in the single row view, or -1. */
    private long singleRow = -1;
    private long singleRowCount;

    private ReportToolbar toolbar;
    private FilterChipBar chips;
    private ReportGridView gridView;
    PaginationBar paginationBar;
    private boolean toolbarVisible = true;
    private final Div view = new Div();

    public InteractiveReport(ReportDefinition definition) {
        this.engine = new ReportEngine(definition);
        getContent().addClassName("interactive-report");
        view.addClassName("ir-view");
        gridOptions.onLink = (row, index) -> openRow(index);
    }

    // ---- configuration ----

    /** Switches off parts of the report. */
    public InteractiveReport disable(Feature... features) {
        disabled.addAll(Arrays.asList(features));
        return this;
    }

    /** Switches parts on again, or on for the first time: the rows per page selector starts switched off. */
    public InteractiveReport enable(Feature... features) {
        Arrays.asList(features).forEach(disabled::remove);
        return this;
    }

    public InteractiveReport setPagination(PaginationType type) {
        pagination = type;
        return this;
    }

    public InteractiveReport setRowsPerPageOptions(Integer... options) {
        rowsPerPageOptions = List.of(options);
        return this;
    }

    public InteractiveReport setDownloadFormats(ExportFormat... formats) {
        downloadFormats = List.of(formats);
        return this;
    }

    /**
     * Lets users save reports.
     *
     * @param user the current user, taken from your login
     */
    public InteractiveReport setReportStore(ReportStore store, ReportUser user) {
        savedReports = new SavedReports(store, engine.definition().key(), user);
        return this;
    }

    /** Lets users send the report by email. */
    public InteractiveReport setMailer(ReportMailer value) {
        mailer = value;
        return this;
    }

    /** Lets users subscribe to the report. Needs {@link #setReportStore}, which names the user. */
    public InteractiveReport setSubscriptions(SubscriptionService service) {
        subscriptions = service;
        return this;
    }

    /** Makes the link column open a page of yours instead of the single row view. */
    public InteractiveReport setRowLink(Function<ReportRow, String> href) {
        gridOptions.href = href;
        return this;
    }

    /** Makes the link column call your code instead of opening the single row view. */
    public InteractiveReport setRowLinkListener(Consumer<ReportRow> listener) {
        gridOptions.onLink = (row, index) -> listener.accept(row);
        return this;
    }

    public InteractiveReport setRowLinkVisible(boolean visible) {
        gridOptions.linkVisible = visible;
        return this;
    }

    /** Shows a component instead of the formatted value in one column. */
    public InteractiveReport setColumnRenderer(String column, Function<ReportRow, Component> renderer) {
        engine.definition().column(column);
        gridOptions.renderers.put(column, renderer);
        return this;
    }

    /** Adds a view that shows each row as a component, such as a card. */
    public InteractiveReport setDetailRenderer(Function<ReportRow, Component> renderer) {
        detailRenderer = renderer;
        return this;
    }

    /** Adds components at the end of the search bar. */
    public InteractiveReport addToolbarComponents(Component... components) {
        toolbarComponents.addAll(List.of(components));
        return this;
    }

    /**
     * Adds filters from the page address, named as in APEX: {@code IR_STATUS=Open}, {@code IRGT_COST=100},
     * {@code IRC_NAME=plan}, {@code IRIN_STATUS=Open,Closed}.
     *
     * @param allowedColumns the only columns that can be filtered this way
     */
    public InteractiveReport setUrlFilters(QueryParameters parameters, String... allowedColumns) {
        urlFilters = UrlFilters.parse(parameters.getParameters(), Set.of(allowedColumns));
        if (isAttached() && !urlFilters.isEmpty()) {
            context.tryChange(this::withUrlFilters);
        }
        return this;
    }

    private ReportState withUrlFilters(ReportState s) {
        List<Filter> all = new ArrayList<>(s.filters());
        for (Filter f : urlFilters) {
            all.removeIf(x -> x.condition() != null && x.condition().column().equals(f.condition().column())
                    && x.condition().operator() == f.condition().operator());
            all.add(f);
        }
        return s.withFilters(all);
    }

    /** Called after each change by the user. */
    public InteractiveReport addStateChangeListener(Consumer<ReportState> listener) {
        stateListeners.add(listener);
        return this;
    }

    // ---- state ----

    public ReportState getState() {
        return state;
    }

    /** Shows the report in the given state. Parts that no longer fit the report are left out. */
    public void setState(ReportState value) {
        state = engine.repair(value);
        offset = 0;
        singleRow = -1;
        if (toolbar != null) {
            renderSafely();
        }
    }

    /**
     * Conditions from outside the report, such as those of {@link SmartFilters}. Users do not see them in the report,
     * and they are not part of saved reports.
     */
    public void setRestrictions(List<Restriction> value) {
        engine.setRestrictions(value);
        offset = 0;
        singleRow = -1;
        refresh();
    }

    /** Hides the search bar and the filters below it, for a report that is controlled from outside. */
    public InteractiveReport setToolbarVisible(boolean visible) {
        toolbarVisible = visible;
        return this;
    }

    /** Loads the data again. */
    public void refresh() {
        engine.dataChanged();
        if (toolbar != null) {
            renderSafely();
        }
    }

    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        if (toolbar != null) {
            return;
        }
        messages = new ReportMessages(getLocale());
        if (state == null) {
            state = engine.repair(startState());
        }
        if (!urlFilters.isEmpty()) {
            ReportState filtered = withUrlFilters(state);
            state = engine.repair(filtered);
        }
        toolbar = new ReportToolbar(context, new ToolbarActions());
        toolbar.setEndComponents(toolbarComponents);
        prepareToolbar(toolbar);
        chips = new FilterChipBar(context);
        gridView = new ReportGridView(context, gridOptions, s -> {
            state = s;
            notifyListeners();
        });
        paginationBar = new PaginationBar(context, o -> {
            offset = o;
            renderSafely();
        });
        getContent().add(toolbar, chips, view, paginationBar);
        renderSafely();
    }

    /** Lets the interactive grid add its buttons. */
    void prepareToolbar(ReportToolbar bar) {
    }

    /** Lets the interactive grid update its buttons before each rendering. */
    void beforeRender() {
    }

    List<ReportToolbar.Entry> selectionMenu() {
        return List.of();
    }

    private ReportState startState() {
        return savedReports == null ? engine.definition().initialState()
                : savedReports.primary().map(SavedReport::state).orElseGet(engine.definition()::initialState);
    }

    private void notifyListeners() {
        stateListeners.forEach(l -> l.accept(state));
    }

    // ---- rendering ----

    final void renderSafely() {
        try {
            render();
        } catch (ReportException e) {
            view.removeAll();
            Paragraph message = new Paragraph(e.getMessage());
            message.addClassName("ir-error");
            view.add(message);
            paginationBar.clear();
        }
    }

    private void render() {
        boolean single = singleRow >= 0;
        beforeRender();
        toolbar.setVisible(toolbarVisible && !single);
        toolbar.refresh();
        chips.refresh(current, this::renameReport, () -> openReport(null));
        if (!toolbarVisible) {
            chips.setVisible(false);
        }
        if (single) {
            chips.setVisible(false);
            replaceView(new SingleRowView(context, singleRow, singleRowCount, i -> {
                singleRow = i;
                renderSafely();
            }));
            paginationBar.clear();
            return;
        }
        ViewMode mode = state.view();
        if (mode == ViewMode.CHART && state.chart() != null) {
            replaceView(new ChartView(context));
        } else if (mode == ViewMode.GROUP_BY && state.groupBy() != null) {
            replaceView(new TableView(context, engine.groupBy(state)));
        } else if (mode == ViewMode.PIVOT && state.pivot() != null) {
            replaceView(new TableView(context, engine.pivot(state)));
        } else {
            renderRows(mode == ViewMode.DETAIL && detailRenderer != null);
            return;
        }
        paginationBar.clear();
    }

    private void replaceView(Component component) {
        if (component.getParent().filter(p -> p == view).isEmpty()) {
            view.removeAll();
            view.add(component);
        } else if (view.getComponentCount() > 1) {
            view.getChildren().filter(c -> c != component).toList().forEach(view::remove);
        }
    }

    private void renderRows(boolean detail) {
        showTotal = null;
        if (!detail && pagination == PaginationType.SCROLL && state.activeBreaks().isEmpty()) {
            long count = engine.count(state);
            if (count == 0 && !hasNewRows()) {
                showEmpty();
                return;
            }
            gridView.showAll((int) count);
            replaceView(gridView);
            paginationBar.clear();
            return;
        }
        int size = state.rowsPerPage();
        List<ReportRow> rows = fetchPage(size);
        if (rows.isEmpty() && offset > 0) {
            offset = 0;
            rows = fetchPage(size);
        }
        if (rows.isEmpty() && (detail || !hasNewRows())) {
            showEmpty();
            return;
        }
        boolean hasNext = rows.size() > size;
        ReportRow next = hasNext ? rows.get(size) : null;
        List<ReportRow> page = hasNext ? rows.subList(0, size) : rows;
        if (detail) {
            Div cards = new Div();
            cards.addClassName("ir-details");
            page.forEach(r -> cards.add(detailRenderer.apply(r)));
            replaceView(cards);
        } else {
            gridView.showPage(page, offset, next);
            replaceView(gridView);
        }
        boolean later = false;
        long total = -1;
        if (pagination != PaginationType.X_TO_Y) {
            later = hasNext && engine.definition().source().parallel() && !engine.counted(state);
            total = !hasNext && offset == 0 ? page.size() : later ? -1 : engine.count(state);
        }
        showPosition(page.size(), hasNext, total);
        if (later) {
            countLater(page.size());
        }
    }

    private void showPosition(int rows, boolean hasNext, long total) {
        if (total == engine.definition().maxRows()) {
            view.add(new Paragraph(messages.get("report.maxRows", total)));
        }
        if (pagination == PaginationType.PAGES) {
            paginationBar.showPages(offset, rows, hasNext, total);
        } else {
            paginationBar.show(offset, rows, hasNext, total);
        }
    }

    /**
     * Counting a large table takes much longer than reading its first page. So the rows are sent to the browser first,
     * and the browser then asks for the number of rows, which was counted in the meantime.
     */
    private void countLater(int rows) {
        ReportState s = state;
        long start = offset;
        CompletableFuture<Long> count = new CompletableFuture<>();
        Thread.ofPlatform().daemon().name("report-count").start(() -> {
            try {
                count.complete(engine.count(s));
            } catch (RuntimeException e) {
                count.completeExceptionally(e);
            }
        });
        showTotal = () -> {
            showTotal = null;
            try {
                long total = count.join();
                if (s.equals(state) && start == offset) {
                    showPosition(rows, true, total);
                }
            } catch (CompletionException e) {
                // The source has logged it. The rows are there; only their number stays unknown.
                LOG.debug("The rows were not counted", e);
            }
        };
        Runnable mine = showTotal;
        getElement().executeJs("return true").then(ok -> {
            if (showTotal == mine) {
                mine.run();
            }
        });
    }

    /** Reads one row more than the page needs, to know whether there is a next page. */
    private List<ReportRow> fetchPage(int size) {
        return pagination == PaginationType.X_TO_Y || offset == 0 ? engine.fetch(state, offset, size + 1)
                : engine.fetch(state, offset, size + 1, engine.count(state));
    }

    private boolean hasNewRows() {
        return gridOptions.editing != null && gridOptions.editing.hasNewRows();
    }

    private void showEmpty() {
        Paragraph message = new Paragraph(messages.get("report.empty"));
        message.addClassName("ir-empty");
        replaceView(message);
        paginationBar.clear();
    }

    final void openRow(long index) {
        singleRowCount = engine.count(state);
        singleRow = index;
        renderSafely();
    }

    // ---- saved reports ----

    /** Opens a saved report, or the primary report when null. */
    private void openReport(SavedReport report) {
        current = report != null && report.id() == null ? null : report;
        setState(current == null ? startState() : current.state());
        notifyListeners();
    }

    private void renameReport() {
        if (current == null || !savedReports.canChange(current)) {
            return;
        }
        new SaveReportDialog(context, savedReports, current, saved -> {
            current = saved;
            renderSafely();
        }, () -> openReport(null)).open();
    }

    /** Gives the parts of the report access to its state. */
    private final class Context implements ReportContext {
        @Override
        public ReportState state() {
            return state;
        }

        @Override
        public ReportEngine engine() {
            return engine;
        }

        @Override
        public ReportMessages messages() {
            return messages;
        }

        @Override
        public boolean grid() {
            return gridOptions.editing != null;
        }

        @Override
        public boolean has(Feature feature) {
            return !disabled.contains(feature);
        }

        @Override
        public void change(UnaryOperator<ReportState> change) {
            ReportState before = state;
            long beforeOffset = offset;
            ReportState next = change.apply(state);
            engine.query(next);
            state = next;
            offset = 0;
            try {
                render();
            } catch (ReportException e) {
                state = before;
                offset = beforeOffset;
                renderSafely();
                throw e;
            }
            notifyListeners();
        }

        @Override
        public void tryChange(UnaryOperator<ReportState> change) {
            try {
                change(change);
            } catch (ReportException e) {
                Notification n = Notification.show(e.getMessage(), 6000, Notification.Position.MIDDLE);
                n.addThemeVariants(NotificationVariant.ERROR);
                // Puts controls such as chip checkboxes back to the unchanged state.
                renderSafely();
            }
        }
    }

    private final class ToolbarActions implements ReportToolbar.Actions {
        @Override
        public List<SavedReport> savedReports() {
            if (savedReports == null) {
                return List.of();
            }
            List<SavedReport> list = new ArrayList<>(savedReports.list());
            if (list.stream().noneMatch(r -> r.kind() == SavedReport.Kind.PRIMARY)) {
                list.addFirst(new SavedReport(null, engine.definition().key(), "", messages.get("report.primary"),
                        null, SavedReport.Kind.PRIMARY, engine.definition().initialState(), Instant.EPOCH));
            }
            return list;
        }

        @Override
        public SavedReport currentReport() {
            return current;
        }

        @Override
        public void openReport(SavedReport report) {
            InteractiveReport.this.openReport(report);
        }

        @Override
        public void saveReport() {
            new SaveReportDialog(context, savedReports, null, saved -> {
                current = saved;
                renderSafely();
            }, () -> { }).open();
        }

        @Override
        public void renameReport() {
            InteractiveReport.this.renameReport();
        }

        @Override
        public void reset() {
            InteractiveReport.this.openReport(current);
        }

        @Override
        public void download() {
            new DownloadDialog(context, downloadFormats, context.has(Feature.EMAIL) ? mailer : null).open();
        }

        @Override
        public void subscribe() {
            new SubscriptionDialog(context, subscriptions, savedReports.user().id(), downloadFormats).open();
        }

        @Override
        public void refreshData() {
            refresh();
        }

        @Override
        public List<ReportToolbar.Entry> selectionMenu() {
            return InteractiveReport.this.selectionMenu();
        }

        @Override
        public boolean canSave() {
            return savedReports != null;
        }

        @Override
        public boolean canSubscribe() {
            return subscriptions != null && savedReports != null;
        }

        @Override
        public boolean hasDetailView() {
            return detailRenderer != null;
        }

        @Override
        public List<Integer> rowsPerPageOptions() {
            return rowsPerPageOptions;
        }
    }
}
