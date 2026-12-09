package org.example.idrolog.server.http;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.FlexLayout;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.shared.Registration;
import org.example.idrolog.server.model.RainResponse;
import org.example.idrolog.server.model.RiverResponse;
import org.example.idrolog.server.model.WeatherSnapshot;
import org.example.idrolog.server.service.DataUpdateBroadcaster;
import org.example.idrolog.server.service.HydroService;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

@Route("")
@PageTitle("IdroLog")
public class DashboardView extends VerticalLayout {

    private static final ZoneId ROME_ZONE = ZoneId.of("Europe/Rome");

    private final HydroService hydroService;
    private final DataUpdateBroadcaster broadcaster;

    private final Select<Integer> hoursSelect = new Select<>();
    private final Span currentLevelLabel = new Span("-- m");
    private final Span lastUpdateLabel = new Span("");
    private final Span statusBadge = new Span("Normale");
    private final Span trendLabel = new Span("Tendenza: --");
    private final Span precipitationTitleLabel = new Span("Precipitazioni 6h");
    private final Span precipitationLabel = new Span("0.0 mm");
    private final Span precipitationStatusLabel = new Span("Nessun dato");
    private final RiverLevelChart riverLevelChart = new RiverLevelChart();

    private Registration broadcasterRegistration;

    public DashboardView(HydroService hydroService, DataUpdateBroadcaster broadcaster) {
        this.hydroService = hydroService;
        this.broadcaster = broadcaster;

        setSizeFull();
        setPadding(true);
        setSpacing(true);
        getStyle()
                .set("background-color", "#f3f4f6")
                .set("min-height", "100vh")
                .set("align-items", "center");

        VerticalLayout container = new VerticalLayout();
        container.setWidthFull();
        container.setMaxWidth("1100px");
        container.setPadding(false);
        container.setSpacing(true);

        container.add(buildHeader(), buildKpiCards(), buildChartCard());
        add(container);
    }

    private HorizontalLayout buildHeader() {
        H1 title = new H1("IdroLog");
        title.getStyle()
                .set("margin", "0")
                .set("font-size", "2rem")
                .set("font-weight", "800")
                .set("color", "#111827");

        hoursSelect.setItems(1, 2, 6, 12, 24, 48);
        hoursSelect.setValue(6);
        hoursSelect.setItemLabelGenerator(h -> h + "h");
        hoursSelect.setAriaLabel("Finestra temporale");
        hoursSelect.setWidth("110px");
        hoursSelect.addValueChangeListener(e -> {
            if (e.getValue() != null) {
                refreshData();
            }
        });

        HorizontalLayout header = new HorizontalLayout(title, hoursSelect);
        header.setWidthFull();
        header.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        header.setAlignItems(FlexComponent.Alignment.CENTER);
        return header;
    }

    private FlexLayout buildKpiCards() {
        // Card 1: Livello idrometrico attuale
        Span levelTitle = createCardLabel("Livello Attuale");

        currentLevelLabel.getStyle()
                .set("font-size", "2.1rem")
                .set("font-weight", "800")
                .set("color", "#247ba0")
                .set("line-height", "1.1");

        lastUpdateLabel.getStyle()
                .set("font-size", "0.9rem")
                .set("font-weight", "600")
                .set("color", "#6b7280");

        HorizontalLayout levelRow = new HorizontalLayout(currentLevelLabel, lastUpdateLabel);
        levelRow.setAlignItems(FlexComponent.Alignment.BASELINE);
        levelRow.setSpacing(true);

        statusBadge.getElement().getThemeList().add("badge pill");
        trendLabel.getStyle()
                .set("font-size", "0.875rem")
                .set("font-weight", "600")
                .set("color", "#4b5563");

        HorizontalLayout levelFooter = new HorizontalLayout(statusBadge, trendLabel);
        levelFooter.setWidthFull();
        levelFooter.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        levelFooter.setAlignItems(FlexComponent.Alignment.CENTER);

        Div riverCard = createCard();
        riverCard.add(levelTitle, levelRow, levelFooter);

        // Card 2: Precipitazioni
        precipitationTitleLabel.getStyle()
                .set("font-size", "0.8rem")
                .set("font-weight", "600")
                .set("color", "#6b7280")
                .set("text-transform", "uppercase")
                .set("letter-spacing", "0.05em");

        precipitationLabel.getStyle()
                .set("font-size", "2.1rem")
                .set("font-weight", "800")
                .set("color", "#0ea5e9")
                .set("line-height", "1.1");

        precipitationStatusLabel.getStyle()
                .set("font-size", "0.875rem")
                .set("font-weight", "600")
                .set("color", "#6b7280");

        Div rainCard = createCard();
        rainCard.add(precipitationTitleLabel, precipitationLabel, precipitationStatusLabel);

        FlexLayout kpiGrid = new FlexLayout(riverCard, rainCard);
        kpiGrid.setWidthFull();
        kpiGrid.setFlexWrap(FlexLayout.FlexWrap.WRAP);
        kpiGrid.getStyle().set("gap", "16px");
        return kpiGrid;
    }

    private Div buildChartCard() {
        H3 chartTitle = new H3("Andamento Livello Idrometrico");
        chartTitle.getStyle()
                .set("margin", "0 0 16px 0")
                .set("font-size", "1.125rem")
                .set("font-weight", "700")
                .set("color", "#111827");

        Div chartWrapper = new Div(riverLevelChart);
        chartWrapper.getStyle()
                .set("position", "relative")
                .set("width", "100%")
                .set("height", "380px");

        Div chartCard = new Div(chartTitle, chartWrapper);
        chartCard.setWidthFull();
        chartCard.getStyle()
                .set("background-color", "#ffffff")
                .set("border-radius", "16px")
                .set("padding", "20px 24px")
                .set("box-shadow", "0 4px 20px rgba(0, 0, 0, 0.05)")
                .set("box-sizing", "border-box");
        return chartCard;
    }

    private Div createCard() {
        Div card = new Div();
        card.getStyle()
                .set("background-color", "#ffffff")
                .set("border-radius", "16px")
                .set("padding", "18px 24px")
                .set("box-shadow", "0 4px 20px rgba(0, 0, 0, 0.05)")
                .set("display", "flex")
                .set("flex-direction", "column")
                .set("gap", "10px")
                .set("flex", "1 1 280px")
                .set("box-sizing", "border-box");
        return card;
    }

    private Span createCardLabel(String text) {
        Span label = new Span(text);
        label.getStyle()
                .set("font-size", "0.8rem")
                .set("font-weight", "600")
                .set("color", "#6b7280")
                .set("text-transform", "uppercase")
                .set("letter-spacing", "0.05em");
        return label;
    }

    private void refreshData() {
        int hours = hoursSelect.getValue() != null ? hoursSelect.getValue() : 6;
        try {
            RiverResponse river = hydroService.getRiver(hours);
            double max = river.snapshots().stream()
                    .mapToDouble(WeatherSnapshot::value)
                    .max()
                    .orElse(0.0);
            double upper = 1.5;
            while (upper < max) {
                upper *= 2;
            }

            if (!river.snapshots().isEmpty()) {
                WeatherSnapshot last = river.snapshots().getLast();
                currentLevelLabel.setText(String.format("%.2f m", last.value()));
                lastUpdateLabel.setText("(" + last.getLocalTime() + ")");

                String color = switch (river.alert()) {
                    case RED -> "#fb3640";
                    case ORANGE -> "#f5a623";
                    case NORMAL -> "#247ba0";
                };
                currentLevelLabel.getStyle().set("color", color);

                String statusText = switch (river.alert()) {
                    case RED -> "Allerta Rossa";
                    case ORANGE -> "Allerta Arancione";
                    case NORMAL -> "Normale";
                };
                String badgeTheme = switch (river.alert()) {
                    case RED -> "badge pill error";
                    case ORANGE -> "badge pill warning";
                    case NORMAL -> "badge pill";
                };
                statusBadge.setText(statusText);
                statusBadge.getElement().setAttribute("theme", badgeTheme);

                String trendText = switch (river.trend()) {
                    case RISING -> "Tendenza: ↗ In salita";
                    case FALLING -> "Tendenza: ↘ In discesa";
                    case STEADY -> "Tendenza: → Stazionario";
                };
                trendLabel.setText(trendText);

                List<String> labels = new ArrayList<>(river.snapshots().size());
                List<Double> values = new ArrayList<>(river.snapshots().size());
                for (WeatherSnapshot s : river.snapshots()) {
                    ZonedDateTime dt = s.timestamp().atZone(ROME_ZONE);
                    int min = dt.getMinute();
                    String xLabel = switch (hours) {
                        case 48 -> (min == 0) ? s.getLocalTime() : "";
                        case 24 -> (min == 0 || min == 30) ? s.getLocalTime() : "";
                        default -> s.getLocalTime();
                    };
                    labels.add(xLabel);
                    values.add(s.value());
                }
                riverLevelChart.update(labels, values, upper);
            } else {
                currentLevelLabel.setText("-- m");
                currentLevelLabel.getStyle().set("color", "#247ba0");
                lastUpdateLabel.setText("");
                statusBadge.setText("Nessun dato");
                statusBadge.getElement().setAttribute("theme", "badge pill contrast");
                trendLabel.setText("Tendenza: --");
                riverLevelChart.update(List.of(), List.of(), 1.5);
            }

            RainResponse rain = hydroService.getRain(hours);
            precipitationTitleLabel.setText("Precipitazioni " + hours + "h");
            if (!rain.snapshots().isEmpty()) {
                precipitationLabel.setText(String.format("%.1f mm", rain.total()));
                precipitationStatusLabel.setText("Sensore attivo");
            } else {
                precipitationLabel.setText("0.0 mm");
                precipitationStatusLabel.setText("Nessun dato");
            }
        } catch (Exception e) {
            statusBadge.setText("Errore dati");
            statusBadge.getElement().setAttribute("theme", "badge pill error");
        }
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        UI ui = attachEvent.getUI();
        broadcasterRegistration = broadcaster.register(() -> ui.access(this::refreshData));
        refreshData();
    }

    @Override
    protected void onDetach(DetachEvent detachEvent) {
        if (broadcasterRegistration != null) {
            broadcasterRegistration.remove();
            broadcasterRegistration = null;
        }
        super.onDetach(detachEvent);
    }
}
