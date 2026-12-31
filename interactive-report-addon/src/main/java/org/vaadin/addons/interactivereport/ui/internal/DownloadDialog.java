package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.download.Download;
import com.vaadin.flow.component.download.DownloadTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.server.streams.DownloadHandler;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.export.ExportFormat;
import org.vaadin.addons.interactivereport.export.ReportExporter;
import org.vaadin.addons.interactivereport.mail.MailAddresses;
import org.vaadin.addons.interactivereport.mail.ReportMail;
import org.vaadin.addons.interactivereport.mail.ReportMailer;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.ViewMode;

/** Actions &gt; Download, with the option to send the file by email. */
public class DownloadDialog extends ReportDialog {
    private final transient ReportMailer mailer;
    private final transient ReportExporter exporter;
    /** Read by the download request, which runs outside the session lock. */
    private final transient ReportState state;
    private volatile ExportFormat format;
    private final TextField to;
    private final TextField cc;
    private final TextField bcc;
    private final TextField subject;
    private final TextArea body;

    /** @param mailer null when emails are not offered */
    public DownloadDialog(ReportContext ctx, List<ExportFormat> formats, ReportMailer mailer) {
        super(ctx, "dialog.download");
        this.mailer = mailer;
        this.state = ctx.state();
        this.format = formats.getFirst();
        this.exporter = new ReportExporter(ctx.engine(), ctx.messages().locale());
        RadioButtonGroup<ExportFormat> choice = new RadioButtonGroup<>(ctx.t("download.format"));
        choice.setItems(formats);
        choice.setItemLabelGenerator(ExportFormat::label);
        choice.setValue(format);

        Button download = new Button(ctx.t("download"));
        download.addThemeVariants(ButtonVariant.PRIMARY);
        download.setDownloadHandler(handler(false));
        Button print = new Button(ctx.t("download.print"));
        Download.onClick(print, handler(true), DownloadTarget.NEW_TAB);
        choice.addValueChangeListener(e -> {
            format = e.getValue();
            print.setVisible(printable());
        });
        print.setVisible(printable());

        to = new TextField(ctx.t("mail.to"));
        cc = new TextField(ctx.t("mail.cc"));
        bcc = new TextField(ctx.t("mail.bcc"));
        subject = new TextField(ctx.t("mail.subject"));
        subject.setValue(ctx.engine().definition().title());
        subject.setMaxLength(200);
        body = new TextArea(ctx.t("mail.body"));
        Div mail = Ui.div("ir-form", to, cc, bcc, subject, body);
        mail.setVisible(false);
        Checkbox email = new Checkbox(ctx.t("download.email"));
        email.setVisible(mailer != null);
        applyButton.setText(ctx.t("send"));
        applyButton.setVisible(false);
        email.addValueChangeListener(e -> {
            mail.setVisible(e.getValue());
            applyButton.setVisible(e.getValue());
            download.setVisible(!e.getValue());
            print.setVisible(!e.getValue() && printable());
        });
        getFooter().add(print, download);
        content(Ui.div("ir-form", choice, email, mail));
        int max = ctx.engine().definition().maxExportRows();
        if (state.view() == ViewMode.REPORT || state.view() == ViewMode.DETAIL) {
            long rows = ctx.engine().count(state);
            if (rows > max) {
                content(new Paragraph(ctx.t("export.truncated", max, rows)));
            }
        }
        setWidth("520px");
    }

    private boolean printable() {
        return format == ExportFormat.HTML || format == ExportFormat.PDF;
    }

    private DownloadHandler handler(boolean inline) {
        return event -> {
            ExportFormat f = format;
            event.setContentType(f.contentType());
            if (inline) {
                event.inline(exporter.fileName(f));
            } else {
                event.setFileName(exporter.fileName(f));
            }
            try (var out = event.getOutputStream()) {
                exporter.write(state, f, out);
            }
        };
    }

    @Override
    protected void apply() {
        List<String> recipients = MailAddresses.parse(to.getValue());
        if (recipients.isEmpty()) {
            throw new ReportException(ctx.t("error.recipient"));
        }
        ReportMail mail = new ReportMail(recipients, MailAddresses.parse(cc.getValue()),
                MailAddresses.parse(bcc.getValue()), required(Ui.blankToNull(subject.getValue()),
                        ctx.t("error.subject")), body.getValue(), exporter.fileName(format), format.contentType(),
                exporter.toBytes(state, format));
        try {
            mailer.send(mail);
        } catch (ReportException e) {
            throw e;
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(DownloadDialog.class).error("Sending the report failed", e);
            throw new ReportException(ctx.t("error.mail"));
        }
        Notification.show(ctx.t("mail.sent"));
    }
}
