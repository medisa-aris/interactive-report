package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.server.VaadinSession;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.jdbc.SqlReportSource;
import org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource;
import org.vaadin.addons.interactivereport.mail.SubscriptionService;
import org.vaadin.addons.interactivereport.model.Sort;
import org.vaadin.addons.interactivereport.store.JdbcReportStore;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.store.ReportUser;

/** The two report definitions and the services they share. */
@Configuration
public class DemoReports {
    /** Stand-ins for a login. Ana develops the reports; Budi and Citra use them. */
    static final List<ReportUser> USERS = List.of(new ReportUser("Ana", true, true),
            new ReportUser("Budi", false, true), new ReportUser("Citra", false, false));

    static ReportUser user() {
        ReportUser user = VaadinSession.getCurrent().getAttribute(ReportUser.class);
        return user == null ? USERS.getFirst() : user;
    }

    static ReportDefinition tasks(TaskRepository repository) {
        ReportDefinition d = new ReportDefinition("tasks", "Project Tasks",
                ItemsReportSource.withHistory(Task.class, repository::findAll)).rowKey("id");
        d.column("id").hidden();
        d.column("cost").format("#,##0").helpText("What was spent so far, in US dollars.");
        d.column("budget").format("#,##0").helpText("What was planned, in US dollars.");
        d.column("billable").hidden();
        return d;
    }

    static ReportDefinition orders(DataSource dataSource) {
        ReportDefinition d = new ReportDefinition("orders", "Orders",
                SqlReportSource.table(dataSource, "orders", OrderDatabase.COLUMNS).flashback(OrderDatabase.FLASHBACK))
                .rowKey("order_id");
        d.column("order_id").label("Order").format("0");
        d.column("unit_price").format("#,##0.00");
        d.column("total").format("#,##0.00");
        return d.initialState(d.initialState().withSorts(List.of(Sort.desc("order_date"))));
    }

    @Bean
    ReportStore reportStore(DataSource dataSource) {
        return new JdbcReportStore(dataSource).createTableIfMissing();
    }

    @Bean
    SubscriptionService subscriptions(Outbox outbox, TaskRepository repository, DataSource dataSource,
            OrderDatabase database) {
        SubscriptionService service = new SubscriptionService(outbox);
        service.register("tasks", () -> tasks(repository));
        service.register("orders", () -> orders(dataSource));
        return service;
    }

    /** Sends the reports that are due. */
    @org.springframework.stereotype.Component
    record Scheduler(SubscriptionService subscriptions) {
        @Scheduled(fixedDelay = 30_000)
        void send() {
            subscriptions.sendDue();
        }
    }
}
