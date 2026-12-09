package com.vaadin.bakery.assistant.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.ordering.DaySlotLoad;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.PickupLocationRepository;
import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasValue;
import com.vaadin.flow.component.ai.common.ConfidenceLevel;
import com.vaadin.flow.component.ai.common.SourceExtract;
import com.vaadin.flow.component.ai.orchestrator.RequestListener;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.textfield.IntegerField;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

/**
 * AC1, second criterion, for what our own tools write.
 *
 * The order lines and the pickup are written by {@code add_order_line} and
 * {@code propose_pickup_slot}, never by {@code fill_form}, so that the bakery's
 * checks cannot be skipped. They still have to look like the assistant's work:
 * a marker on every field the turn changed, and a popover with the words the
 * value was read from and how sure the model was.
 *
 * No model is needed for this. The turn is the controller's own request and
 * response events around the tool calls, which is exactly what the
 * orchestrator does with them, so this runs in the default tier.
 *
 * The marker is asserted as the element the controller appends to the field,
 * out of its working state, because that element is the marker: the
 * controller has no public way to ask whether a field is marked.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@EnabledIf(value = "com.vaadin.bakery.base.CommercialLicence#isPresent",
        disabledReason = "FormAiController is commercial and its constructor validates the "
                + "licence over the network, so with no key on the machine nothing marks a field")
class ToolFilledMarkersBrowserlessTest extends SpringBrowserlessTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MARKER = "vaadin-ai-field-marker";

    @Autowired
    private SlotService slots;
    @Autowired
    private PickupLocationRepository locations;
    @Autowired
    private Clock clock;

    @BeforeEach
    void signIn() {
        TestLogin.asBarista();
    }

    private PhoneOrderView open() {
        navigate(PhoneOrderView.class);
        return find(PhoneOrderView.class).single();
    }

    private LlmProvider.ToolSpec tool(PhoneOrderView view, String name) {
        return view.allTools().stream()
                .filter(candidate -> candidate.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No tool called " + name));
    }

    /** One turn, the way the orchestrator brackets it. */
    private void turn(PhoneOrderView view, Runnable toolCalls) {
        var controller = view.assistantController();
        controller.onRequest(new RequestListener.RequestEvent("a note", "turn-1", List.of()));
        toolCalls.run();
        controller.onResponse(new ResponseListener.ResponseEvent("done", null, null));
    }

    /**
     * A marker that is not in its working state. The same element carries
     * the shimmer while a turn runs, on every field the controller could
     * write, so its presence alone says nothing until the turn has ended.
     */
    static boolean marked(HasValue<?, ?> field) {
        return ((Component) field).getElement().getChildren()
                .anyMatch(child -> MARKER.equals(child.getTag()) && !child.getProperty("working", false));
    }

    private static List<HasValue<?, ?>> lineFields(PhoneOrderView view) {
        var fields = new ArrayList<HasValue<?, ?>>();
        view.editor().forEachLineField(fields::add);
        return fields;
    }

    private LocalDate firstSelectableDay(PickupLocation location) {
        return slots.load(location, LocalDate.now(clock).plusDays(2), LocalDate.now(clock).plusDays(30), 0)
                .stream()
                .filter(DaySlotLoad::isSelectable)
                .findFirst()
                .orElseThrow()
                .date();
    }

    @Test
    void aLineTheAssistantAddedIsMarkedWithItsSource() {
        var view = open();

        turn(view, () -> tool(view, "add_order_line").execute(JSON.createObjectNode()
                .put("product", "Focaccia").put("quantity", 2)
                .put("source", "2 focaccias").put("confidence", "HIGH")));

        var fields = lineFields(view);
        var product = (ComboBox<?>) fields.get(0);
        var quantity = (IntegerField) fields.get(1);
        assertTrue(marked(product), "the product the tool chose is marked");
        assertTrue(marked(quantity), "and so is the quantity");

        var source = view.sourceOf(product).orElseThrow(() -> new AssertionError("no source for the product"));
        assertEquals(ConfidenceLevel.HIGH, source.confidence());
        assertEquals(List.of("2 focaccias"), source.extracts().stream().map(SourceExtract::text).toList());
        assertTrue(view.sourceOf(quantity).isPresent(), "the quantity was read from the same words");

        // The empty row behind it is where the barista types the next line.
        // The assistant did not write it, so it carries nothing.
        var trailing = fields.subList(3, fields.size());
        assertFalse(trailing.isEmpty(), "there is a row left to type into");
        trailing.forEach(field -> assertFalse(marked(field), "the empty row is not the assistant's work"));
    }

    /** The reference message has two lines and a slot, all in one turn. */
    @Test
    void everyLineOfATurnIsMarked() {
        var view = open();
        var location = view.picker().getLocation();
        var day = firstSelectableDay(location);

        turn(view, () -> {
            tool(view, "add_order_line").execute(JSON.createObjectNode()
                    .put("product", "Butter croissant").put("quantity", 6));
            tool(view, "add_order_line").execute(JSON.createObjectNode()
                    .put("product", "Carrot cake").put("quantity", 2));
            tool(view, "propose_pickup_slot").execute(JSON.createObjectNode()
                    .put("date", day.toString())
                    .put("time", slots.nextPickupTime(location, day).orElseThrow().toString()));
        });

        var fields = lineFields(view);
        for (int index : new int[] { 0, 1, 3, 4 }) {
            assertTrue(marked(fields.get(index)), "line field " + index + " holding " + fields.get(index).getValue());
        }
        assertTrue(marked(view.picker().datePicker()));
        assertTrue(marked(view.picker().timeSelect()));
    }

    @Test
    void theLineFieldsStayOutOfFillForm() {
        var view = open();

        var fillForms = view.allTools().stream().filter(tool -> tool.getName().equals("fill_form")).count();

        assertEquals(1, fillForms, "the model is handed one fill_form, the customer form's");
    }

    @Test
    void aPickupTheAssistantSetIsMarkedWithItsSource() {
        var view = open();
        var stall = locations.findByActiveTrueOrderByNameAsc().stream()
                .filter(location -> !location.equals(view.picker().getLocation()))
                .findFirst()
                .orElseThrow();
        var day = firstSelectableDay(stall);
        var time = slots.nextPickupTime(stall, day).orElseThrow();

        turn(view, () -> tool(view, "propose_pickup_slot").execute(JSON.createObjectNode()
                .put("location", stall.getName())
                .put("date", day.toString())
                .put("time", time.toString())
                .put("source", "pick it up at the stall")
                .put("confidence", "MEDIUM")));

        var picker = view.picker();
        assertEquals(stall, picker.getLocation());
        assertEquals(day, picker.getDate());
        assertEquals(time, picker.getTime());
        for (HasValue<?, ?> field : List.<HasValue<?, ?>>of(picker.locationSelect(), picker.datePicker(),
                picker.timeSelect())) {
            assertTrue(marked(field), "every pickup field the tool set is marked: " + field);
            assertEquals(ConfidenceLevel.MEDIUM, view.sourceOf(field).orElseThrow().confidence());
        }
    }

    @Test
    void aPickupLocationLeftAsItWasIsNotMarked() {
        var view = open();
        var location = view.picker().getLocation();
        var day = firstSelectableDay(location);

        turn(view, () -> tool(view, "propose_pickup_slot").execute(JSON.createObjectNode()
                .put("date", day.toString())
                .put("time", slots.nextPickupTime(location, day).orElseThrow().toString())));

        assertTrue(marked(view.picker().datePicker()), "the day was the assistant's");
        assertFalse(marked(view.picker().locationSelect()), "the shop was already chosen, so it is not");
    }

    @Test
    void anUnknownPickupLocationIsRefusedWithTheShopsNamed() {
        var view = open();
        var before = view.picker().getLocation();

        var failure = org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> tool(view, "propose_pickup_slot").execute(JSON.createObjectNode()
                        .put("location", "the moon").put("date", "soonest").put("time", "soonest")));

        assertTrue(failure.getMessage().contains("the moon"), failure.getMessage());
        for (var location : locations.findByActiveTrueOrderByNameAsc()) {
            assertTrue(failure.getMessage().contains(location.getName()), failure.getMessage());
        }
        assertEquals(before, view.picker().getLocation(), "and the shop did not move");
    }
}
