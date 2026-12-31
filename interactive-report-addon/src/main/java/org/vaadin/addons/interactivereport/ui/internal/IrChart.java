package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.dependency.JsModule;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.function.IntConsumer;
import org.vaadin.addons.interactivereport.engine.ChartData;
import org.vaadin.addons.interactivereport.model.ChartSpec;

/** Server side of the {@code ir-chart} web component. */
@Tag("ir-chart")
@JsModule("./ir/ir-chart.ts")
public class IrChart extends Component {

    /** What the browser needs of a point. */
    public record Item(String label, double value) {
    }

    IrChart(ReportContext ctx, ChartSpec spec, ChartData data, IntConsumer onClick) {
        getElement().setProperty("type", spec.type().name());
        getElement().setProperty("horizontal", spec.horizontal());
        getElement().setProperty("labelTitle", spec.labelTitle() != null ? spec.labelTitle()
                : ctx.label(spec.label()));
        getElement().setProperty("valueTitle", spec.valueTitle() != null ? spec.valueTitle()
                : ctx.messages().measure(spec.function(), spec.value() == null ? null : ctx.label(spec.value())));
        getElement().setProperty("otherText", ctx.t("chart.other"));
        getElement().setProperty("language", ctx.messages().locale().toLanguageTag());
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(ctx.messages().locale());
        getElement().setProperty("separators", "" + symbols.getDecimalSeparator() + symbols.getGroupingSeparator());
        getElement().setPropertyList("points",
                data.points().stream().map(p -> new Item(p.label(), p.value())).toList());
        getElement().addEventListener("point-click", e -> {
            int index = e.getEventData().get("event.detail.index").asInt();
            if (index >= 0 && index < data.points().size()) {
                onClick.accept(index);
            }
        }).addEventData("event.detail.index");
    }
}
