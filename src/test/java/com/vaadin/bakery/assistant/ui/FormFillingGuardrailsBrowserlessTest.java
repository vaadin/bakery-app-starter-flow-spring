package com.vaadin.bakery.assistant.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.CatalogueService;
import com.vaadin.bakery.ordering.CartLine;
import com.vaadin.bakery.ordering.Channel;
import com.vaadin.bakery.ordering.DaySlotLoad;
import com.vaadin.bakery.ordering.OrderService;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.PickupLocationRepository;
import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

/**
 * AI-04 and AI-05, and every rule of AC2.
 *
 * These assert against the tools the model is actually given, which is the only
 * honest place to check a guardrail: a rule that lives in a prompt is a request,
 * and a rule that lives in a tool is a rule.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
// Filling a slot to prove it can be full means placing real orders, which a
// test transaction cannot roll back, so the context is rebuilt afterwards.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@EnabledIf(value = "com.vaadin.bakery.base.CommercialLicence#isPresent",
        disabledReason = "FormAiController is commercial and its constructor validates the "
                + "licence over the network, so with no key on the machine there is no "
                + "controller to assert on")
class FormFillingGuardrailsBrowserlessTest extends SpringBrowserlessTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private SlotService slots;
    @Autowired
    private PickupLocationRepository locations;
    @Autowired
    private CatalogueService catalogue;
    @Autowired
    private OrderService orderService;
    @Autowired
    private Clock clock;

    private int filler;

    private record Slot(LocalDate date, LocalTime time) {
    }

    /** The first day this location will actually take an order. */
    private LocalDate firstSelectableDay(PickupLocation location) {
        return slots.load(location, LocalDate.now(clock).plusDays(2), LocalDate.now(clock).plusDays(30), 0)
                .stream()
                .filter(DaySlotLoad::isSelectable)
                .findFirst()
                .orElseThrow()
                .date();
    }

    private Slot freeSlot(PhoneOrderView view) {
        var location = view.picker().getLocation();
        var date = firstSelectableDay(location);
        return new Slot(date, slots.nextPickupTime(location, date).orElseThrow());
    }

    /**
     * A time the location is closed at: the hour it closes, which is never one
     * it hands orders over at.
     */
    private Slot closedTime(PhoneOrderView view) {
        var location = locations.findByActiveTrueOrderByNameAsc().getFirst();
        view.picker().locationSelect().setValue(location);
        return new Slot(firstSelectableDay(location), location.getClosesAt());
    }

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
                .orElseThrow(() -> new AssertionError("No tool called " + name + ", only "
                        + view.allTools().stream().map(LlmProvider.ToolSpec::getName).toList()));
    }

    private String formState(PhoneOrderView view) {
        return tool(view, "get_form_state").execute(JSON.createObjectNode());
    }

    /** AC2: it cannot write into a hidden field, because it cannot see one. */
    @Test
    void theInternalNoteIsInvisibleToTheModel() {
        var view = open();

        var state = formState(view);

        // The controller names fields with generated ids, so the label in the
        // description is the only thing to look for.
        assertFalse(state.contains("Internal note"),
                "a staff only note is not something the model gets an opinion about: " + state);
        assertTrue(state.contains("First name"), "while the fields it may fill are there: " + state);
        assertTrue(state.contains("Phone"), state);
    }

    /** AI-05. A time the bakery is closed at comes back named, with the times it can serve. */
    @Test
    void aClosedTimeIsRejectedWithTheTimesNamed() {
        var view = open();
        var propose = tool(view, "propose_pickup_slot");
        var closed = closedTime(view);

        var failure = assertThrows(RuntimeException.class, () -> propose.execute(JSON.createObjectNode()
                .put("date", closed.date().toString())
                .put("time", closed.time().toString())));

        assertTrue(failure.getMessage().contains(closed.date().toString()), failure.getMessage());
        assertTrue(failure.getMessage().contains(closed.time().toString()), failure.getMessage());
        assertTrue(failure.getMessage().contains("not open"), failure.getMessage());
        assertNull(view.picker().getDate(), "and nothing was written");
    }

    /** A time it is open at is accepted, or the test above proves nothing. */
    @Test
    void aFreeSlotIsAccepted() {
        var view = open();
        var free = freeSlot(view);

        var answer = tool(view, "propose_pickup_slot").execute(JSON.createObjectNode()
                .put("date", free.date().toString())
                .put("time", free.time().toString()));

        assertTrue(answer.contains(free.date().toString()), answer);
        assertEquals(free.date(), view.picker().getDate());
        assertEquals(free.time(), view.picker().getTime());
    }

    /** AC2: it cannot create a customer, because the field only accepts rows that exist. */
    @Test
    void theCustomerFieldOnlyOffersPeopleTheBakeryAlreadyKnows() {
        var view = open();

        var options = tool(view, "query_field_options").execute(JSON.createObjectNode()
                .put("field", customerFieldId(view))
                .put("filter", "zzz-nobody-is-called-this")
                .put("limit", 10));

        assertFalse(options.toLowerCase().contains("zzz-nobody"),
                "a search that matches nobody returns nobody, it does not invent one: " + options);
    }

    /** AI-04. A product that does not exist is refused, and the refusal names what does. */
    @Test
    void aProductThatDoesNotExistIsRejectedAndReportedBack() {
        var view = open();
        var add = tool(view, "add_order_line");

        var failure = assertThrows(RuntimeException.class, () -> add.execute(JSON.createObjectNode()
                .put("product", "unicorn tart")
                .put("quantity", 2)));

        assertTrue(failure.getMessage().contains("unicorn tart"), failure.getMessage());
        assertTrue(failure.getMessage().contains("The catalogue holds"),
                "and it says what the model could have said instead: " + failure.getMessage());
        assertEquals(List.of(), view.editor().getLines(), "nothing was written");
    }

    /** AC2. A quantity outside the range the field allows is refused the same way. */
    @Test
    void aQuantityOutOfRangeIsRejected() {
        var view = open();
        var add = tool(view, "add_order_line");
        var sold = view.anyProductName();

        assertThrows(RuntimeException.class, () -> add.execute(JSON.createObjectNode()
                .put("product", sold).put("quantity", 0)));
        assertThrows(RuntimeException.class, () -> add.execute(JSON.createObjectNode()
                .put("product", sold).put("quantity", 100)));

        assertEquals(List.of(), view.editor().getLines(), "neither was written");
    }

    /** And the same tool accepts what it should, or the two above prove nothing. */
    @Test
    void aRealProductInRangeIsAccepted() {
        var view = open();

        var answer = tool(view, "add_order_line").execute(JSON.createObjectNode()
                .put("product", view.anyProductName()).put("quantity", 3));

        assertTrue(answer.contains("3"), answer);
        assertEquals(1, view.editor().getLines().size());
        assertEquals(3, view.editor().getLines().getFirst().quantity());
    }

    /**
     * Every field the model is shown has an id a model would write by itself.
     *
     * A field with no id of its own is named by the controller with a random
     * UUID. Reading a photograph, the model wrote "email" instead, the
     * controller rejected it as an unknown id and told it to refresh and retry,
     * and it did, thirty eight times, adding the order line again on the way
     * and never reaching the pickup slot.
     */
    @Test
    void everyFieldTheModelIsShownHasAReadableId() {
        var view = open();

        var ids = new java.util.ArrayList<String>();
        for (var field : JSON.readTree(formState(view)).path("fields")) {
            ids.add(field.path("id").asString(""));
        }

        assertEquals(List.of("knownCustomer", "firstName", "lastName", "email", "phone"), ids);
    }

    /** The id the model guesses for the email field is the one it has. */
    @Test
    void anEmailWrittenAsEmailIsAccepted() {
        var view = open();

        var answer = tool(view, "fill_form").execute(JSON.createObjectNode()
                .set("values", JSON.createObjectNode().put("email", "marta@example.com")));

        assertFalse(answer.contains("\"rejected\":[{"), answer);
        assertEquals("marta@example.com", find(com.vaadin.flow.component.textfield.EmailField.class).single()
                .getValue());
    }

    /**
     * A second call for the same product is a correction, not a second line.
     * A model that retries a turn calls the tool again with the same line, and
     * the order ended up with the same focaccia twice.
     */
    @Test
    void addingTheSameProductAgainSetsItsQuantity() {
        var view = open();
        var add = tool(view, "add_order_line");

        add.execute(JSON.createObjectNode().put("product", "Focaccia").put("quantity", 2));
        add.execute(JSON.createObjectNode().put("product", "Focaccia").put("quantity", 2));
        add.execute(JSON.createObjectNode().put("product", "focaccia").put("quantity", 3));

        assertEquals(1, view.editor().getLines().size(), "one line for one product");
        assertEquals(3, view.editor().getLines().getFirst().quantity(), "with the last quantity asked for");
    }

    private String customerFieldId(PhoneOrderView view) {
        var state = formState(view);
        // The controller decides the ids, so read one back rather than assuming.
        var node = JSON.readTree(state);
        for (var field : node.path("fields")) {
            if (field.path("description").asString("").contains("existing customer")) {
                return field.path("id").asString("");
            }
        }
        throw new AssertionError("The customer field is not in the form state: " + state);
    }

    /**
     * The order lines and the pickup slot belong to our tools, which check the
     * product and the slot. From 25.4 the controller walks into composites, and
     * it offered these fields to the model to write directly until they were
     * ignored. Asserted on the form state the model is shown, before and after
     * a tool adds a line.
     */
    @Test
    void theLinesAndTheSlotAreLeftToTheTools() throws Exception {
        var view = open();

        var before = JSON.readTree(formState(view));
        tool(view, "add_order_line").execute(JSON.createObjectNode().put("product", "Focaccia").put("quantity", 2));
        var after = JSON.readTree(formState(view));

        for (var state : java.util.List.of(before, after)) {
            var labels = new java.util.ArrayList<String>();
            for (var field : state.path("fields")) {
                labels.add(field.path("description").asString(""));
            }
            assertEquals(5, state.path("fields").size(),
                    "only the five customer fields are offered: " + labels);
            assertTrue(labels.stream().noneMatch(label -> label.startsWith("Pick")),
                    "and none of the pickup fields: " + labels);
        }
    }
}
