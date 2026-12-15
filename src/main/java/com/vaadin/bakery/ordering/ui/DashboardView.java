package com.vaadin.bakery.ordering.ui;

import com.vaadin.bakery.assistant.AssistantConfiguration.AssistantStatus;
import com.vaadin.bakery.assistant.AssistantHistory;
import com.vaadin.bakery.assistant.AssistantPolicy;
import com.vaadin.bakery.assistant.BakeryDatabase;
import com.vaadin.bakery.assistant.ui.AskPanel;
import com.vaadin.bakery.ordering.DashboardService;
import com.vaadin.bakery.ordering.DashboardService.ProductSales;
import com.vaadin.bakery.ordering.DashboardService.RevenuePoint;
import com.vaadin.bakery.ordering.DashboardService.StateCount;
import com.vaadin.bakery.people.Role;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.charts.Chart;
import com.vaadin.flow.component.ai.chart.ChartAiController;
import com.vaadin.flow.component.charts.model.ChartType;
import com.vaadin.flow.component.charts.model.DataLabels;
import com.vaadin.flow.component.charts.model.DataSeries;
import com.vaadin.flow.component.charts.model.DataSeriesItem;
import com.vaadin.flow.component.charts.model.ListSeries;
import com.vaadin.flow.component.charts.model.Marker;
import com.vaadin.flow.component.charts.model.PlotOptionsSpline;
import com.vaadin.flow.component.charts.model.XAxis;
import com.vaadin.flow.component.charts.model.YAxis;
import com.vaadin.flow.component.dashboard.Dashboard;
import com.vaadin.flow.component.dashboard.DashboardVariant;
import com.vaadin.flow.component.dashboard.DashboardWidget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.signals.local.ValueSignal;
import jakarta.annotation.security.RolesAllowed;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The numbers, on one screen.
 *
 * The range is a signal and a single effect rebuilds every panel from it, so
 * there is one place where the dashboard decides what it is showing. The three
 * series panels are Charts, which this build is licensed for: there is no
 * second rendering beside them and nothing here asks what the machine is
 * allowed to run. See Licensing in specs/00-overview.md.
 */
@Route("admin/dashboard")
@PageTitle("Dashboard")
@Menu(order = 19, title = "Dashboard", icon = "vaadin:chart")
@RolesAllowed({ Role.ADMIN_NAME, Role.BARISTA_NAME })
public class DashboardView extends VerticalLayout {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM");

    public enum Range {
        WEEK(7), FORTNIGHT(14), MONTH(30), QUARTER(90);

        private final int days;

        Range(int days) {
            this.days = days;
        }

        public int days() {
            return days;
        }

        public String translationKey() {
            return "dashboard.range." + name();
        }
    }

    private final DashboardService dashboard;
    private final Clock clock;
    private final ValueSignal<Range> range = new ValueSignal<>(Range.WEEK);
    private final Dashboard panels = new Dashboard();
    private final AskPanel ask;

    public DashboardView(DashboardService dashboard, Clock clock, AssistantStatus assistant,
            AssistantPolicy policy, BakeryDatabase database, AssistantHistory history) {
        this.dashboard = dashboard;
        this.clock = clock;
        addClassName("dashboard");

        var selector = new Select<Range>();
        BackClosable.dropdown(selector);
        selector.setItems(Range.values());
        Translations.onLocale(selector, locale ->
                selector.setItemLabelGenerator(value -> getTranslation(locale, value.translationKey())));
        // A calendar and the range it shows: the word "Range" above it said
        // less than the icon and made the field wider than "This week".
        com.vaadin.bakery.base.ui.Toolbars.dropdown(selector,
                com.vaadin.flow.component.icon.VaadinIcon.CALENDAR, "dashboard.range");
        selector.setValue(Range.WEEK);
        selector.addValueChangeListener(event -> range.set(event.getValue()));

        panels.addClassName("dashboard__panels");
        // Widgets take a column count rather than a share of a CSS grid, so a
        // chart can be wide and a row of counters need not be. The component
        // reflows to fewer columns as the screen narrows, which is the media
        // query this view used to carry.
        panels.setMinimumColumnWidth("16rem");
        panels.setMaximumColumnCount(4);
        panels.addThemeVariants(DashboardVariant.LUMO_ELEVATED_WIDGETS);

        // A question, drawn. The chart is built here rather than in a panel
        // because the panels are rebuilt on every range and language change and
        // the controller holds on to the one it was given.
        var asked = chart(ChartType.COLUMN);
        asked.addClassName("dashboard__asked");
        ask = new AskPanel(assistant, policy, history, "dashboard.ask", "dashboard", asked,
                () -> new ChartAiController(asked, database));

        add(Translations.bindText(new H2(), "dashboard.title"), selector, panels, ask);

        // One effect over two signals: every panel is rebuilt from the same
        // range, and again when the language changes, because the labels, the
        // month names and the amounts all follow the locale.
        Translations.onLocale(this, locale -> render(range.get(), locale));
    }

    private void render(Range selected, Locale locale) {
        panels.removeAll();
        var to = LocalDate.now(clock);
        var from = to.minusDays(selected.days());
        // The period immediately before this one, same length, so the two
        // series line up index by index on the revenue chart.
        var comparisonTo = from.minusDays(1);
        var comparisonFrom = comparisonTo.minusDays(selected.days());

        // The order is the order a baker asks in: what is happening today,
        // then what the range came to, then what is going wrong, then the
        // trends underneath.
        //
        // Today is a banner rather than one panel among five. It is the only
        // block on the screen about right now rather than about a period, it is
        // the one a person opens this page to read first, and a card the size
        // of the pie chart beside it said so to nobody.
        var today = dashboard.today();
        var headline = new Div(
                Translations.bindText(new H3(), "dashboard.today"),
                new Span(LocalDate.now(clock).format(BANNER_DAY.withLocale(locale))));
        headline.addClassName("dashboard__banner-headline");

        var counters = new Div(
                counter(getTranslation(locale, "dashboard.today.due"), String.valueOf(today.due())),
                counter(getTranslation(locale, "dashboard.today.ready"), String.valueOf(today.ready())),
                counter(getTranslation(locale, "dashboard.today.problems"), String.valueOf(today.problems())),
                counter(getTranslation(locale, "dashboard.today.next"),
                        today.nextPickup().isBlank() ? "-" : today.nextPickup()),
                counter(getTranslation(locale, "dashboard.today.takings"), today.takings().format(locale)));
        counters.addClassName("dashboard__counters");

        var banner = new Div(headline, counters);
        banner.addClassName("dashboard__banner");
        var bannerWidget = widget(getTranslation(locale, "dashboard.today"), 4, banner);
        // The title is inside the banner, where it can sit beside the date.
        bannerWidget.setTitle(null);
        bannerWidget.addClassName("dashboard__banner-widget");
        panels.add(bannerWidget);

        // What the chosen range came to, as three numbers. The charts under it
        // show the shape; this says the size, which no chart on the page does.
        var period = dashboard.period(from, to);
        var totals = new Div(
                counter(getTranslation(locale, "dashboard.period.orders"), String.valueOf(period.orders())),
                counter(getTranslation(locale, "dashboard.period.takings"), period.gross().format(locale)),
                counter(getTranslation(locale, "dashboard.period.average"), period.average().format(locale)));
        totals.addClassName("dashboard__counters");
        panels.add(widget(getTranslation(locale, "dashboard.period"), 2, totals));

        panels.add(widget(getTranslation(locale, "dashboard.states"), 2,
                statesChart(dashboard.byState(from, to), locale)));

        // When the counter is busy, which is a staffing question and the one
        // thing the other panels cannot answer: they are all about days.
        panels.add(widget(getTranslation(locale, "dashboard.hours"), 4,
                pickupHoursChart(period.byHour(), locale)));

        // The widest, because a series over ninety days needs the room and a
        // number does not.
        panels.add(widget(getTranslation(locale, "dashboard.revenue"), 4,
                revenueChart(dashboard.revenue(from, to), dashboard.revenue(comparisonFrom, comparisonTo),
                        locale)));

        // Ten horizontal bars with a product name on each: also a full row,
        // for the same reason.
        panels.add(widget(getTranslation(locale, "dashboard.topProducts"), 4,
                topProductsChart(dashboard.topProducts(from, to, 10), locale)));
    }

    /** The banner's date, spelled out, because a banner has room for words. */
    private static final DateTimeFormatter BANNER_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM");

    /**
     * Orders per hour of the day over the range. A bakery's counter is busy in
     * bursts and every other panel here is measured in days, so this is the one
     * that answers when to have somebody on the till.
     */
    Component pickupHoursChart(List<DashboardService.HourLoad> hours, Locale locale) {
        if (hours.isEmpty()) {
            return emptyState(locale);
        }
        var chart = chart(ChartType.COLUMN);
        var configuration = chart.getConfiguration();

        var clock = new XAxis();
        clock.setCategories(hours.stream()
                .map(hour -> String.format("%02d:00", hour.hour()))
                .toArray(String[]::new));
        configuration.addxAxis(clock);

        var count = new YAxis();
        count.setTitle(getTranslation(locale, "dashboard.axis.orders"));
        count.setMin(0);
        configuration.addyAxis(count);

        var series = new ListSeries(getTranslation(locale, "dashboard.series.orders"));
        hours.forEach(hour -> series.addData(hour.orders()));
        configuration.addSeries(series);
        configuration.getLegend().setEnabled(false);
        return chart;
    }

    /** Gross per day, with the period before it drawn behind as a plain spline. */
    Component revenueChart(List<RevenuePoint> current, List<RevenuePoint> comparison, Locale locale) {
        if (current.stream().mapToInt(point -> point.gross().cents()).sum() == 0) {
            return emptyState(locale);
        }
        var chart = chart(ChartType.AREASPLINE);
        var configuration = chart.getConfiguration();

        var days = new XAxis();
        days.setCategories(current.stream()
                .map(point -> point.date().format(DAY.withLocale(locale)))
                .toArray(String[]::new));
        configuration.addxAxis(days);

        var amount = new YAxis();
        amount.setTitle(getTranslation(locale, "dashboard.axis.revenue"));
        amount.setMin(0);
        configuration.addyAxis(amount);

        configuration.addSeries(euros(getTranslation(locale, "dashboard.series.current"), current));

        var behind = euros(getTranslation(locale, "dashboard.series.previous"), comparison);
        var plain = new PlotOptionsSpline();
        plain.setMarker(new Marker(false));
        behind.setPlotOptions(plain);
        configuration.addSeries(behind);
        return chart;
    }

    /** Distribution over the range. States with no orders are left out entirely. */
    Component statesChart(List<StateCount> states, Locale locale) {
        var present = states.stream().filter(state -> state.count() > 0).toList();
        if (present.isEmpty()) {
            return emptyState(locale);
        }
        var chart = chart(ChartType.PIE);
        var series = new DataSeries(getTranslation(locale, "dashboard.series.orders"));
        present.forEach(state -> series.add(
                new DataSeriesItem(getTranslation(locale, state.state().translationKey()), state.count())));
        chart.getConfiguration().addSeries(series);
        return chart;
    }

    /**
     * Top ten by units. The bar is the units and the money rides on the data
     * label, so one panel answers both halves of the question the specification
     * asks without a second axis at a second scale.
     */
    Component topProductsChart(List<ProductSales> products, Locale locale) {
        if (products.isEmpty()) {
            return emptyState(locale);
        }
        var chart = chart(ChartType.BAR);
        // Ten bars need the room of ten bars: at the height of the other
        // charts they came out as hairlines with their labels on top of each
        // other.
        chart.addClassName("dashboard__chart--tall");
        var configuration = chart.getConfiguration();

        var names = new XAxis();
        names.setCategories(products.stream().map(ProductSales::product).toArray(String[]::new));
        configuration.addxAxis(names);

        var units = new YAxis();
        units.setTitle(getTranslation(locale, "dashboard.axis.units"));
        units.setMin(0);
        // Headroom past the longest bar, so the money label has somewhere to
        // sit instead of straddling the bar's end.
        units.setMax(Math.ceil(products.stream().mapToInt(ProductSales::units).max().orElse(1) * 1.4));
        configuration.addyAxis(units);

        var series = new DataSeries(getTranslation(locale, "dashboard.series.units"));
        products.forEach(product -> {
            var item = new DataSeriesItem(product.product(), product.units());
            var money = new DataLabels(true);
            money.setFormat(product.gross().format(locale));
            // Ten bars in one panel put the labels close enough that Charts
            // drops every other one to avoid a collision they do not have.
            money.setAllowOverlap(true);
            item.setDataLabels(money);
            series.add(item);
        });
        configuration.addSeries(series);
        configuration.getLegend().setEnabled(false);
        return chart;
    }

    private Chart chart(ChartType type) {
        var chart = new Chart(type);
        chart.addClassName("dashboard__chart");
        var configuration = chart.getConfiguration();
        // Flow defaults a chart to the Java styling API, which bakes Highcharts'
        // own palette into fill attributes and leaves the chart white on a dark
        // page. Styled mode is what makes it read the --vaadin-charts-*
        // properties instead, and those follow the colour scheme.
        configuration.getChart().setStyledMode(true);
        // The panel already carries the heading, and the attribution belongs on
        // the diagnostics page rather than under every panel.
        configuration.setTitle("");
        configuration.disableCredits();
        return chart;
    }

    private ListSeries euros(String name, List<RevenuePoint> points) {
        var series = new ListSeries(name);
        points.forEach(point -> series.addData(point.gross().cents() / 100.0));
        return series;
    }

    private Component emptyState(Locale locale) {
        var empty = new Span(getTranslation(locale, "dashboard.empty"));
        empty.addClassName("dashboard__empty");
        return empty;
    }

    private Div counter(String label, String value) {
        var counter = new Div(new Span(value), new Span(label));
        counter.addClassName("dashboard__counter");
        return counter;
    }

    /** The question box, for the tests that assert on what it is offering. */
    public AskPanel ask() {
        return ask;
    }

    /**
     * One widget. The colspan is what the panel could never say: a chart asks
     * for room and a counter does not, and at a narrow screen the dashboard
     * takes the room back on its own.
     */
    private DashboardWidget widget(String title, int columns, Component content) {
        var widget = new DashboardWidget(title, content);
        widget.setColspan(columns);
        return widget;
    }
}
