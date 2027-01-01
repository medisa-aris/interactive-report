package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import javax.sql.DataSource;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.ui.InteractiveReport;
import org.vaadin.addons.interactivereport.ui.SmartFilters;

/** One search field that suggests filters for 1,000,000 orders. */
@Route("smart-filters")
@PageTitle("Smart filters")
public class SmartFilterView extends Main {

    public SmartFilterView(DataSource dataSource) {
        ReportDefinition d = DemoReports.orders(dataSource);
        InteractiveReport report = new InteractiveReport(d).setToolbarVisible(false);
        SmartFilters filters = new SmartFilters(d, "status", "city", "category", "product", "customer", "order_date",
                "total").connect(report);
        filters.filter("total").ranges(500, 1000, 2500);
        add(filters, report);
    }
}
