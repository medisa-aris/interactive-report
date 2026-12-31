package org.vaadin.addons.interactivereport.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.export.ReportExporter;

/**
 * Keeps subscriptions and sends the ones that are due. Call {@link #sendDue()} regularly from a scheduler.
 * Subscriptions live in memory; replace {@link #store}, {@link #remove} and the map when they must survive a restart.
 */
public class SubscriptionService {
    private static final Logger LOG = LoggerFactory.getLogger(SubscriptionService.class);

    private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();
    private final Map<String, Supplier<ReportDefinition>> reports = new ConcurrentHashMap<>();
    private final ReportMailer mailer;

    public SubscriptionService(ReportMailer mailer) {
        this.mailer = mailer;
    }

    /** Makes a report available for subscriptions. */
    public void register(String reportKey, Supplier<ReportDefinition> definition) {
        reports.put(reportKey, definition);
    }

    public List<Subscription> list(String reportKey, String owner) {
        return subscriptions.values().stream()
                .filter(s -> s.reportKey().equals(reportKey) && s.owner().equals(owner))
                .sorted(java.util.Comparator.comparing(Subscription::nextRun)).toList();
    }

    public void add(Subscription s) {
        if (!reports.containsKey(s.reportKey())) {
            throw new ReportException("This report is not available for subscriptions");
        }
        store(new Subscription(UUID.randomUUID().toString(), s.reportKey(), s.owner(), s.to(), s.subject(),
                s.format(), s.frequency(), s.nextRun(), s.end(), s.skipIfEmpty(), s.locale(), s.state()));
    }

    /** Deletes a subscription of this owner. */
    public void delete(String id, String owner) {
        Subscription s = subscriptions.get(id);
        if (s != null && s.owner().equals(owner)) {
            remove(id);
        }
    }

    protected void store(Subscription s) {
        subscriptions.put(s.id(), s);
    }

    protected void remove(String id) {
        subscriptions.remove(id);
    }

    /** Sends everything that is due. One failure does not stop the others. */
    public synchronized void sendDue() {
        Instant now = Instant.now();
        for (Subscription s : List.copyOf(subscriptions.values())) {
            if (s.nextRun().isAfter(now)) {
                continue;
            }
            // Reschedule first, so that a failing report is not retried on every tick.
            Subscription next = s.advance(now, ZoneId.systemDefault());
            if (next == null) {
                remove(s.id());
            } else {
                store(next);
            }
            try {
                send(s);
            } catch (RuntimeException e) {
                LOG.error("Subscription {} for report {} failed", s.id(), s.reportKey(), e);
            }
        }
    }

    private void send(Subscription s) {
        ReportEngine engine = new ReportEngine(reports.get(s.reportKey()).get());
        if (s.skipIfEmpty() && engine.count(s.state()) == 0) {
            return;
        }
        ReportExporter exporter = new ReportExporter(engine, s.locale());
        mailer.send(new ReportMail(s.to(), List.of(), List.of(), s.subject(), "", exporter.fileName(s.format()),
                s.format().contentType(), exporter.toBytes(s.state(), s.format())));
    }
}
