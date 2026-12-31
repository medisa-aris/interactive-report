package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.textfield.IntegerField;

/** Actions &gt; Data &gt; Flashback. */
public class FlashbackDialog extends ReportDialog {
    private final IntegerField minutes;

    public FlashbackDialog(ReportContext ctx) {
        super(ctx, "dialog.flashback");
        minutes = new IntegerField(ctx.t("flashback.minutes"));
        minutes.setMin(1);
        minutes.setMax(525_600);
        minutes.setStepButtonsVisible(true);
        Integer current = ctx.state().flashbackMinutes();
        minutes.setValue(current == null ? 5 : current);
        content(Ui.div("ir-form", new Paragraph(ctx.t("flashback.help")), minutes));
        if (current != null) {
            deleteButton(() -> ctx.change(s -> s.withFlashback(null)));
        }
        setWidth("420px");
    }

    @Override
    protected void apply() {
        Integer m = required(minutes.isInvalid() ? null : minutes.getValue(), ctx.t("error.minutes"));
        ctx.change(s -> s.withFlashback(m));
    }
}
