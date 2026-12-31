package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

@Route("")
public class TaskReportView extends VerticalLayout {

    public TaskReportView() {
        add(new H1("Interactive Report"));
    }
}
