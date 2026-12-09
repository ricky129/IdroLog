package org.example.idrolog.server.http;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.dependency.NpmPackage;

import java.util.List;

@Tag("canvas")
@NpmPackage(value = "chart.js", version = "4.4.7")
@JsModule("./components/river-chart.js")
public class RiverLevelChart extends Component {

    public RiverLevelChart() {
        getElement().getStyle()
                .set("width", "100%")
                .set("height", "100%");
    }

    public void update(List<String> labels, List<Double> values, double yMax) {
        getElement().executeJs(
                "window.renderRiverChart($0, $1, $2, $3)",
                getElement(),
                labels,
                values,
                yMax
        );
    }
}
