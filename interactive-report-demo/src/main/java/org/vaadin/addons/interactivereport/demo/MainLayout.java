package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.server.VaadinSession;
import java.util.List;
import java.util.Locale;
import org.vaadin.addons.interactivereport.store.ReportUser;

/** Navigation, and the choices a real application takes from its login: user and language. */
@Layout
public class MainLayout extends AppLayout {

    public MainLayout() {
        H1 title = new H1("Interactive Report");
        title.addClassName("demo-title");
        SideNav nav = new SideNav();
        nav.addItem(new SideNavItem("Tasks (Java)", TaskReportView.class, VaadinIcon.TASKS.create()),
                new SideNavItem("Orders (SQL)", OrderReportView.class, VaadinIcon.DATABASE.create()),
                new SideNavItem("Order grid (SQL)", OrderGridView.class, VaadinIcon.TABLE.create()),
                new SideNavItem("Task grid (Java)", TaskGridView.class, VaadinIcon.EDIT.create()),
                new SideNavItem("Smart filters", SmartFilterView.class, VaadinIcon.FILTER.create()),
                new SideNavItem("Developer options", OptionsView.class, VaadinIcon.COGS.create()),
                new SideNavItem("Outbox", OutboxView.class, VaadinIcon.ENVELOPE.create()));
        addToDrawer(nav);

        Select<ReportUser> user = new Select<>();
        user.setItems(DemoReports.USERS);
        user.setItemLabelGenerator(u -> u.id() + (u.developer() ? " (developer)" : ""));
        user.setValue(DemoReports.user());
        user.setAriaLabel("User");
        user.addValueChangeListener(e -> {
            VaadinSession.getCurrent().setAttribute(ReportUser.class, e.getValue());
            UI.getCurrent().getPage().reload();
        });
        Select<Locale> language = new Select<>();
        language.setItems(List.of(Locale.ENGLISH, Locale.of("id")));
        language.setItemLabelGenerator(l -> l.getDisplayLanguage(l));
        language.setValue("id".equals(UI.getCurrent().getLocale().getLanguage()) ? Locale.of("id") : Locale.ENGLISH);
        language.setAriaLabel("Language");
        language.addValueChangeListener(e -> {
            VaadinSession.getCurrent().setLocale(e.getValue());
            UI.getCurrent().getPage().reload();
        });
        user.addClassName("demo-choice");
        language.addClassName("demo-choice");
        addToNavbar(new DrawerToggle(), title, user, language);
    }
}
