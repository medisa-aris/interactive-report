package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import java.util.EnumSet;
import java.util.Set;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.ui.Feature;
import org.vaadin.addons.interactivereport.ui.InteractiveReport;
import org.vaadin.addons.interactivereport.ui.PaginationType;

/** Shows what a developer can switch on and off. */
@Route("options")
@PageTitle("Developer options")
public class OptionsView extends Main {
    private final transient TaskRepository tasks;
    private final transient ReportStore store;
    private final CheckboxGroup<Feature> features = new CheckboxGroup<>("Features");
    private final Select<PaginationType> pagination = new Select<>();
    private final Checkbox link = new Checkbox("Link column", true);
    private final Div place = new Div();
    private InteractiveReport report;

    public OptionsView(TaskRepository tasks, ReportStore store) {
        this.tasks = tasks;
        this.store = store;
        features.setItems(Feature.values());
        features.setItemLabelGenerator(OptionsView::text);
        features.setValue(EnumSet.allOf(Feature.class));
        pagination.setLabel("Pagination");
        pagination.setItems(PaginationType.values());
        pagination.setItemLabelGenerator(OptionsView::text);
        pagination.setValue(PaginationType.SCROLL);
        features.addValueChangeListener(e -> build());
        pagination.addValueChangeListener(e -> build());
        link.addValueChangeListener(e -> build());
        Div choices = new Div(pagination, link, features);
        choices.addClassName("demo-options");
        add(choices, place);
        build();
    }

    private static String text(Enum<?> value) {
        String s = value.name().replace('_', ' ').toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Options are read when the report is attached, so a change needs a new report. */
    private void build() {
        ReportState before = report == null ? null : report.getState();
        report = new InteractiveReport(DemoReports.tasks(tasks)).setReportStore(store, DemoReports.user())
                .setPagination(pagination.getValue()).setRowLinkVisible(link.getValue());
        Set<Feature> off = EnumSet.allOf(Feature.class);
        off.removeAll(features.getValue());
        report.enable(features.getValue().toArray(Feature[]::new)).disable(off.toArray(Feature[]::new));
        if (before != null) {
            report.setState(before);
        }
        place.removeAll();
        place.add(report);
    }
}
