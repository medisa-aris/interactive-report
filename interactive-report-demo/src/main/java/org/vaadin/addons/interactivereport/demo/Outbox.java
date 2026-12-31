package org.vaadin.addons.interactivereport.demo;

import java.time.LocalDateTime;
import java.util.LinkedList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.vaadin.addons.interactivereport.mail.ReportMail;
import org.vaadin.addons.interactivereport.mail.ReportMailer;

/** Keeps the last emails in memory instead of sending them. */
@Component
public class Outbox implements ReportMailer {
    private static final int MAX = 50;

    record Entry(LocalDateTime time, ReportMail mail) {
    }

    private final LinkedList<Entry> entries = new LinkedList<>();

    @Override
    public synchronized void send(ReportMail mail) {
        entries.addFirst(new Entry(LocalDateTime.now(), mail));
        if (entries.size() > MAX) {
            entries.removeLast();
        }
    }

    synchronized List<Entry> entries() {
        return List.copyOf(entries);
    }
}
