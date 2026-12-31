package org.vaadin.addons.interactivereport.demo;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import java.io.ByteArrayInputStream;
import java.time.format.DateTimeFormatter;

/** The emails that a real application would have sent. */
@Route("outbox")
@PageTitle("Outbox")
public class OutboxView extends Main {

    public OutboxView(Outbox outbox) {
        Grid<Outbox.Entry> grid = new Grid<>();
        DateTimeFormatter time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        grid.addColumn(e -> time.format(e.time())).setHeader("Time").setAutoWidth(true).setFlexGrow(0);
        grid.addColumn(e -> String.join(", ", e.mail().to())).setHeader("To");
        grid.addColumn(e -> e.mail().subject()).setHeader("Subject");
        grid.addColumn(e -> e.mail().body()).setHeader("Message");
        grid.addComponentColumn(e -> {
            Button b = new Button(e.mail().fileName());
            b.setDownloadHandler(DownloadHandler.fromInputStream(d -> new DownloadResponse(
                    new ByteArrayInputStream(e.mail().content()), e.mail().fileName(), e.mail().contentType(),
                    e.mail().content().length)));
            return b;
        }).setHeader("Attachment");
        grid.setAllRowsVisible(true);
        grid.setItems(outbox.entries());
        grid.setEmptyStateText("Send a report from its Download or Subscription dialog.");
        add(new Paragraph("This demo sends no email. Messages are kept here until the application stops."), grid);
    }
}
