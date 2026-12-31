package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.mail.SubscriptionService;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.ui.InteractiveReport;

/** A report on Java objects with everything switched on. Try the address {@code /?IR_STATUS=Open}. */
@Route("")
@PageTitle("Tasks")
public class TaskReportView extends Main implements BeforeEnterObserver {
    private final InteractiveReport report;

    public TaskReportView(TaskRepository tasks, ReportStore store, Outbox outbox, SubscriptionService subscriptions) {
        Button create = new Button("Create", e -> Notification.show("Open your own form here."));
        create.addThemeVariants(ButtonVariant.PRIMARY);
        report = new InteractiveReport(DemoReports.tasks(tasks)).setReportStore(store, DemoReports.user())
                .setMailer(outbox).setSubscriptions(subscriptions).setDetailRenderer(TaskReportView::card)
                .addToolbarComponents(create);
        add(report);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        report.setUrlFilters(event.getLocation().getQueryParameters(), "status", "project", "cost");
    }

    private static Div card(ReportRow row) {
        ValueFormatter formatter = new ValueFormatter(java.util.Locale.ENGLISH);
        Div card = new Div(new H3(String.valueOf(row.get("taskname"))), new Span(String.valueOf(row.get("project"))),
                new Span(row.get("status") + " · " + formatter.format(row.get("cost"), "#,##0") + " of "
                        + formatter.format(row.get("budget"), "#,##0")));
        card.addClassName("demo-card");
        return card;
    }
}
