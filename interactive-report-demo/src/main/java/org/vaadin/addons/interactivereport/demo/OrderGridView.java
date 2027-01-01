package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.vaadin.addons.interactivereport.edit.SqlRowWriter;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.ui.InteractiveGrid;

/** 1,000,000 orders that can be edited and are saved to the database. */
@Route("order-grid")
@PageTitle("Orders grid")
public class OrderGridView extends Main {

    public OrderGridView(DataSource dataSource, ReportStore store, OrderDatabase database) {
        ReportDefinition d = DemoReports.orders(dataSource);
        for (String c : new String[] {"category", "product"}) {
            d.column(c).group("Product");
        }
        for (String c : new String[] {"quantity", "unit_price", "total"}) {
            d.column(c).group("Amount");
        }
        InteractiveGrid grid = new InteractiveGrid(d, SqlRowWriter.table(dataSource, "orders", "order_id")
                .columns("order_date", "customer", "city", "category", "product", "status", "quantity", "unit_price"));
        // The database gives out the number.
        grid.editor("order_id").readOnly();
        grid.editor("order_date").required().defaultValue(LocalDate::now);
        grid.editor("customer").required().maxLength(60);
        grid.editor("city").required().options((Object[]) OrderDatabase.CITIES);
        grid.editor("category").required().options((Object[]) OrderDatabase.CATEGORIES);
        grid.editor("product").required().maxLength(60);
        grid.editor("status").required().options((Object[]) OrderDatabase.STATUS).defaultValue(() -> "Processing");
        grid.editor("quantity").required().min(1).max(1000).defaultValue(() -> 1);
        grid.editor("unit_price").required().min(0);
        grid.addSaveListener(database::remember);
        grid.setReportStore(store, DemoReports.user());
        add(grid);
    }
}
