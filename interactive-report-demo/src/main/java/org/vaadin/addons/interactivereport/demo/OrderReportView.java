package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import javax.sql.DataSource;
import org.vaadin.addons.interactivereport.mail.SubscriptionService;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.ui.InteractiveReport;

/** The same report on a SQL query over 1,000,000 orders. */
@Route("orders")
@PageTitle("Orders")
public class OrderReportView extends Main {

    public OrderReportView(DataSource dataSource, ReportStore store, Outbox outbox,
            SubscriptionService subscriptions) {
        add(new InteractiveReport(DemoReports.orders(dataSource)).setReportStore(store, DemoReports.user())
                .setMailer(outbox).setSubscriptions(subscriptions));
    }
}
