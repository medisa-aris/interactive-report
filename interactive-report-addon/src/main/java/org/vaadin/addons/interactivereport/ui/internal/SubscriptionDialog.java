package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.export.ExportFormat;
import org.vaadin.addons.interactivereport.mail.MailAddresses;
import org.vaadin.addons.interactivereport.mail.Subscription;
import org.vaadin.addons.interactivereport.mail.SubscriptionService;

/** Actions &gt; Subscription: email the report regularly. */
public class SubscriptionDialog extends ReportDialog {
    private final transient SubscriptionService service;
    private final String owner;
    private final TextField to;
    private final TextField subject;
    private final Select<ExportFormat> format;
    private final Select<Subscription.Frequency> frequency;
    private final DateTimePicker start;
    private final DatePicker end;
    private final Checkbox skipEmpty;
    private final Div existing = Ui.div("ir-subscriptions");

    public SubscriptionDialog(ReportContext ctx, SubscriptionService service, String owner,
            List<ExportFormat> formats) {
        super(ctx, "dialog.subscription");
        this.service = service;
        this.owner = owner;
        to = new TextField(ctx.t("mail.to"));
        subject = new TextField(ctx.t("mail.subject"));
        subject.setValue(ctx.engine().definition().title());
        subject.setMaxLength(200);
        format = Ui.select(ctx.t("download.format"), formats, ExportFormat::label);
        format.setValue(formats.getLast());
        frequency = Ui.select(ctx.t("subscription.frequency"), List.of(Subscription.Frequency.values()),
                f -> ctx.t("frequency." + f));
        frequency.setValue(Subscription.Frequency.DAILY);
        start = new DateTimePicker(ctx.t("subscription.start"));
        start.setLocale(ctx.messages().locale());
        start.setValue(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES));
        end = new DatePicker(ctx.t("subscription.end"));
        end.setLocale(ctx.messages().locale());
        end.setClearButtonVisible(true);
        skipEmpty = new Checkbox(ctx.t("subscription.skipEmpty"));
        listExisting();
        content(existing, Ui.div("ir-form", to, subject, Ui.div("ir-columns", format, frequency), start, end,
                skipEmpty));
        setWidth("560px");
    }

    private void listExisting() {
        existing.removeAll();
        List<Subscription> list = service.list(ctx.engine().definition().key(), owner);
        existing.setVisible(!list.isEmpty());
        for (Subscription s : list) {
            existing.add(Ui.div("ir-subscription",
                    new Span(s.subject() + " · " + ctx.t("frequency." + s.frequency()) + " · "
                            + ctx.formatter().format(LocalDateTime.ofInstant(s.nextRun(), ZoneId.systemDefault()),
                                    null)),
                    Ui.iconButton(VaadinIcon.TRASH, ctx.t("delete"), () -> {
                        service.delete(s.id(), owner);
                        listExisting();
                    })));
        }
    }

    @Override
    protected void apply() {
        List<String> recipients = MailAddresses.parse(to.getValue());
        if (recipients.isEmpty()) {
            throw new ReportException(ctx.t("error.recipient"));
        }
        LocalDateTime first = required(start.getValue(), ctx.t("error.start"));
        service.add(new Subscription(null, ctx.engine().definition().key(), owner, recipients,
                required(Ui.blankToNull(subject.getValue()), ctx.t("error.subject")), format.getValue(),
                frequency.getValue(), first.atZone(ZoneId.systemDefault()).toInstant(), end.getValue(),
                skipEmpty.getValue(), ctx.messages().locale(), ctx.state()));
        Notification.show(ctx.t("subscription.saved"));
    }
}
