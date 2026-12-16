package com.vaadin.bakery.assistant.ui;

import com.vaadin.bakery.base.CommercialLicence;
import com.vaadin.bakery.base.ui.Fields;
import com.vaadin.bakery.assistant.AssistantConfiguration.AssistantStatus;
import com.vaadin.bakery.assistant.AssistantHistory;
import com.vaadin.bakery.assistant.AssistantPolicy;
import com.vaadin.bakery.assistant.Controllers;
import com.vaadin.bakery.assistant.OrderLineTool;
import com.vaadin.bakery.assistant.PickupSlotTool;
import com.vaadin.bakery.assistant.ToolSources;
import com.vaadin.bakery.assistant.Prompts;
import com.vaadin.bakery.assistant.UiWork;
import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.base.security.CurrentUser;
import com.vaadin.bakery.catalogue.CatalogueService;
import com.vaadin.bakery.ordering.CartLine;
import com.vaadin.bakery.ordering.Channel;
import com.vaadin.bakery.ordering.OrderService;
import com.vaadin.bakery.ordering.PickupLocationRepository;
import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.bakery.ordering.ui.OrderBoardView;
import com.vaadin.bakery.ordering.ui.OrderLineEditor;
import com.vaadin.bakery.ordering.ui.SlotPicker;
import com.vaadin.bakery.people.Customer;
import com.vaadin.bakery.people.CustomerService;
import com.vaadin.bakery.people.Role;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.InputMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.badge.BadgeVariant;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.shared.DisableOnClickMode;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.NativeButton;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.masterdetaillayout.MasterDetailLayout;
import com.vaadin.flow.component.messages.MessageList;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.bakery.base.ui.Dictation;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.UploadCapture;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.common.ConfidenceLevel;
import com.vaadin.flow.component.ai.common.SourceExtract;
import com.vaadin.flow.component.ai.form.FieldMarkerI18n;
import com.vaadin.flow.component.ai.form.FieldValueChangeEvent;
import com.vaadin.flow.component.ai.common.ConfidenceLevel;
import com.vaadin.flow.component.ai.form.FormAiController;
import com.vaadin.flow.component.ai.form.ValueOptions;
import com.vaadin.flow.component.ai.orchestrator.AiOrchestrator;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Taking an order over the telephone.
 *
 * The barista pastes what the customer said, or photographs the note they
 * scribbled while the customer talked, and one button hands both to the
 * assistant, which fills the form. Every write goes through the binder, so a
 * value the domain refuses is reported back and the model corrects itself
 * rather than writing nonsense.
 *
 * The screen is not only for the telephone, so it does not claim to be: how
 * the order arrived is a field, and the same form takes a call, an email and
 * somebody standing at the counter dictating.
 *
 * Two things are deliberate. The policy interceptor runs before anything leaves
 * the machine, and the turn meter shows what each answer cost and whether it
 * was cut off.
 *
 * There is no second way to fill this form. A regular expression parser stood
 * beside the assistant here and was removed: a free substitute next to a
 * commercial component is the one thing `00-overview.md` rules out by name, and
 * offering both meant the screen never had to be honest about which one worked.
 * With no model, the panel says so in red and the form is filled by hand.
 */
@Route("orders/new")
@PageTitle("Counter order")
@Menu(order = 11, title = "Counter order", icon = "vaadin:file-add")
@RolesAllowed({ Role.ADMIN_NAME, Role.BARISTA_NAME })
public class PhoneOrderView extends MasterDetailLayout {

    private static final Logger LOG = LoggerFactory.getLogger(PhoneOrderView.class);

    /** This panel's name in the session's assistant history. */
    private static final String PANEL = "phone-order";

    private final CatalogueService catalogue;
    private final TextField firstName = new TextField();
    private final TextField lastName = new TextField();
    private final EmailField email = Fields.email("checkout.email");
    private final TextField phone = new TextField();
    private final TextArea whatTheySaid = new TextArea();
    private final TextArea internalNote = new TextArea();
    private final ComboBox<Customer> knownCustomer = new ComboBox<>();
    private final Select<Channel> channel = new Select<>();
    private final OrderLineEditor editor;
    private final SlotPicker picker;
    private final TurnMeter meter = new TurnMeter();
    private final Div aiForm = new Div();
    /** The part of the form only our tools write: the lines and the pickup. */
    private final Div toolFields = new Div();
    /** The two ways in: a file from this machine, and the camera on the phone. */
    private Upload photo;
    private Upload camera;
    /** What is waiting to ride with the next prompt, said in words. */
    private final Div stagedPhoto = new Div();
    /** The panel's history entry, pushed when it opens over the form. */
    private final com.vaadin.bakery.base.ui.BackClosable.Overlay assistantEntry;
    /** The assistant's side of the layout, or null while it is closed. */
    private Div detail;
    /** Whether there is a model behind the panel at all. */
    private boolean assistantReady;
    /** What the assistant wrote in the last turn, in the order it wrote it. */
    private final java.util.List<String> written = new java.util.ArrayList<>();
    private final Div filled = new Div();
    /** The photograph waiting to ride with the next prompt, if there is one. */
    private AiAttachment staged;
    private AiOrchestrator orchestrator;
    private final CustomerService customerSearch;
    private final SlotService slotService;
    private FormAiController controller;
    /** Marks what our tools write. Its own tools are never handed to the model. */
    private FormAiController toolMarker;
    /** What the orchestrator is given: the form's controller, ours, and the marker. */
    private com.vaadin.flow.component.ai.orchestrator.AiController assistantController;

    public PhoneOrderView(CatalogueService catalogue, AssistantStatus assistant, AssistantPolicy policy,
            OrderService orders, PickupLocationRepository locations, SlotService slots, CurrentUser currentUser,
            CustomerService customers, AssistantHistory history) {
        this.catalogue = catalogue;
        this.customerSearch = customers;
        this.slotService = slots;
        addClassName("phone-order");

        Translations.bind(firstName, firstName::setLabel, "checkout.firstName");
        Translations.bind(lastName, lastName::setLabel, "checkout.lastName");
        Translations.bind(phone, phone::setLabel, "checkout.phone");
        // A telephone keypad rather than a full keyboard: the field takes digits
        // and spaces, and on a phone at the counter that is the whole difference.
        phone.setInputMode(InputMode.TEL);
        // The controller names each field by its component id, and a field with
        // none gets a random UUID. A model reading a note writes "email" for
        // the email field, the UUID rejects it as an unknown id, and the model
        // retries until the turn runs out: every field it may fill carries an
        // id that is also the word a model would choose. See FEEDBACK-25.4.md.
        firstName.setId("firstName");
        lastName.setId("lastName");
        email.setId("email");
        phone.setId("phone");
        knownCustomer.setId("knownCustomer");
        BackClosable.dropdown(knownCustomer);

        Translations.bind(knownCustomer, knownCustomer::setLabel, "assistant.knownCustomer");
        knownCustomer.setItemLabelGenerator(customer -> customer.getFullName() + " <" + customer.getEmail() + ">");
        // The model may search this list and it cannot add to it, because the
        // only values the field accepts are rows that already exist. That is
        // the whole of "the model may search but not create".
        knownCustomer.setItems(query -> {
            var term = query.getFilter().orElse("");
            var wanted = query.getOffset() + query.getLimit();
            // Opened rather than typed into: offer the people the bakery has
            // served, most recent first. A search of nothing is nothing, which
            // left the field looking as though it knew nobody at all.
            var found = term.isBlank() ? customers.servedRecently(wanted) : customers.search(term, wanted);
            return found.stream().skip(query.getOffset()).limit(query.getLimit());
        });
        knownCustomer.addValueChangeListener(event -> {
            if (event.getValue() != null) {
                firstName.setValue(event.getValue().getFirstName());
                lastName.setValue(event.getValue().getLastName());
                email.setValue(event.getValue().getEmail() == null ? "" : event.getValue().getEmail());
                phone.setValue(event.getValue().getPhone() == null ? "" : event.getValue().getPhone());
            }
        });

        var form = com.vaadin.bakery.base.ui.Forms.autoResponsive(
                new FormLayout(knownCustomer, firstName, lastName, email, phone));
        form.addClassName("phone-order__form");

        // Staff only, and the customer's own words must never land in it.
        Translations.bind(internalNote, internalNote::setLabel, "assistant.internalNote");
        internalNote.setId("internalNote");
        internalNote.setHeight("4rem");
        internalNote.setSuffixComponent(Dictation.forField(internalNote));

        // How the order reached the bakery. Deliberately outside the container
        // the controller walks: the customer's words cannot know this, only the
        // person taking it can, and a model guessing it would be guessing about
        // its own conversation. ONLINE is missing because that is the channel a
        // customer uses on their own, and nobody is here to record it.
        Translations.bind(channel, channel::setLabel, "assistant.channel");
        channel.setItemLabelGenerator(value -> getTranslation(value.translationKey()));
        channel.setItems(Channel.PHONE, Channel.EMAIL, Channel.COUNTER);
        channel.setValue(Channel.PHONE);
        BackClosable.dropdown(channel);
        channel.addClassName("phone-order__channel");

        Translations.bind(whatTheySaid, whatTheySaid::setLabel, "assistant.whatTheySaid");
        // Four lines to start with, so it reads as the place to paste a
        // message rather than a one line field, and it grows to twelve as they
        // talk. An explicit height would defeat the growing, so there is none.
        whatTheySaid.setWidthFull();
        whatTheySaid.setMinRows(4);
        whatTheySaid.setMaxRows(12);
        Translations.bind(whatTheySaid, whatTheySaid::setPlaceholder, "assistant.whatTheySaid.placeholder");
        // Spoken rather than typed, while the customer talks. The assistant
        // reads the same text whichever way it arrived.
        whatTheySaid.setSuffixComponent(Dictation.forField(whatTheySaid));

        editor = new OrderLineEditor(catalogue);
        editor.addClassName("phone-order__lines");

        // No customer session cart here either: the lead time follows what
        // the barista actually typed into the editor, same as the counter.
        picker = new SlotPicker(slots, () -> editor.getLines().stream()
                .mapToInt(line -> catalogue.require(line.productId()).getLeadTimeDays())
                .max().orElse(0), locations.findByActiveTrueOrderByNameAsc());
        editor.addLinesChangeListener(event -> picker.refresh());

        var save = Translations.bindText(new Button("", event -> {
            var refusal = refuse();
            if (refusal != null) {
                Notification.show(getTranslation(refusal)).addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                orders.place(editor.getLines(), firstName.getValue(), lastName.getValue(), email.getValue(),
                        phone.getValue(), picker.getLocation(), picker.getDate(), picker.getTime(),
                        channel.getValue(), null, currentUser.get().orElse(null));
                getUI().ifPresent(ui -> com.vaadin.bakery.base.ui.Details.close(ui, OrderBoardView.ROUTE));
            } catch (DomainException failure) {
                Notification.show(getTranslation(failure.translationKey(), failure.arguments()))
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }), "board.editor.save");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        // One container holds everything the assistant may fill, which is what
        // the controller walks to discover the fields. What the barista pastes
        // stays outside it: it is the input, not part of the form.
        aiForm.addClassName("phone-order__ai-form");
        //
        // The lines and the pickup sit in a box of their own inside it, which
        // a second controller walks only to mark what our tools wrote there.
        // The box takes no space of its own: the form's grid lays its
        // children out as before.
        toolFields.addClassName("phone-order__tool-fields");
        toolFields.add(editor, picker);
        aiForm.add(form, toolFields, internalNote);

        var header = new Div(Translations.bindText(new H2(), "assistant.counterOrder"), channel);
        header.addClassName("phone-order__header");

        // Built before the master, because it is what decides whether the
        // master carries a button that opens it or the red panel itself.
        var assistantPanel = assistantPanel(assistant, policy, history);

        var master = new Div(header);
        master.addClassName("phone-order__master");
        if (assistantReady) {
            var open = Translations.bindText(new Button("", event -> openAssistant()),
                    "assistant.open");
            open.setIcon(new Icon(VaadinIcon.MAGIC));
            open.addClassName("phone-order__open");
            header.add(open);

            // The assistant sits beside the form and never inside it: what it
            // writes lands in fields the barista is looking at, and closing it
            // takes the whole conversation, the photograph and the cost line
            // off the screen in one gesture.
            detail = new Div();
            detail.addClassName("phone-order__panel");
            var close = new Button(new Icon(VaadinIcon.CLOSE_SMALL), event -> closeAssistant());
            close.addThemeVariants(ButtonVariant.TERTIARY);
            Translations.bind(close, text -> {
                close.setAriaLabel(text);
                close.setTooltipText(text);
            }, "assistant.close");
            var panelHeader = new Div(Translations.bindText(new H2(), "assistant.panel.title"), close);
            panelHeader.addClassName("phone-order__panel-header");
            detail.add(panelHeader, assistantPanel, meter);
        } else {
            // Nothing to open, so the panel says why on the page rather than
            // behind a button that would lead to an explanation of itself. The
            // meter goes with it: a turn counter under a form nothing can fill
            // is a number that will always be nought.
            master.add(assistantPanel);
        }
        master.add(aiForm, save);
        setMaster(master);

        setSizeFull();
        setDetailSize(ASSISTANT_WIDTH);
        setExpandMaster(true);
        setOverlayContainment(OverlayContainment.LAYOUT);
        // On a phone the panel, when it arrives over the form, covers it.
        com.vaadin.bakery.base.ui.PhoneOverlays.detail(this);
        // The two gestures everybody already knows, for the width where the
        // panel arrives over the form rather than beside it.
        addBackdropClickListener(event -> closeAssistant());
        addDetailEscapePressListener(event -> closeAssistant());
        // Back closes the panel too, where it covers the form. Beside the form
        // it is part of the page, and back leaves the page as it always has.
        assistantEntry = com.vaadin.bakery.base.ui.BackClosable.track(this, this::closeAssistant);

        // Open on arrival when there is a model and room for it beside the
        // form: taking an order by talking to the assistant is what this screen
        // is for, and a barista who wants the form on its own closes it and it
        // stays closed for that order. Where it would cover the form, on a
        // phone, the form comes first and Ask the assistant opens it.
        var arriving = UI.getCurrent();
        if (assistantReady && arriving != null && !coversTheForm(arriving)) {
            openAssistant();
        }
    }

    /** What the assistant gets when it is beside the form rather than over it. */
    private static final String ASSISTANT_WIDTH = "32rem";

    /** Package private: a test opens and closes it without a mouse. */
    void openAssistant() {
        if (detail != null) {
            setDetail(detail);
            var ui = UI.getCurrent();
            if (ui != null && coversTheForm(ui)) {
                assistantEntry.changed(true);
            }
        }
    }

    void closeAssistant() {
        setDetail(null);
        assistantEntry.changed(false);
    }

    /**
     * Whether the panel arrives over the form: on a phone, and under 600 pixels
     * with any pointer, where 32rem beside the form cannot fit.
     */
    private static boolean coversTheForm(UI ui) {
        var viewport = com.vaadin.bakery.base.ui.Viewport.of(ui);
        return Boolean.TRUE.equals(viewport.phone().peek()) || Boolean.TRUE.equals(viewport.narrow().peek());
    }

    /** Whether there is a model behind the panel, which decides the shape. */
    boolean hasAssistant() {
        return assistantReady;
    }

    /**
     * What the barista types into, and the one control that acts on it.
     *
     * There used to be a chat box here beside the paste area, which meant the
     * screen had two places to type and no way to tell what either did: the
     * paste area was labelled and inert, and the thing that actually reached
     * the model was a message input with a Send button. Now the paste area is
     * the input, the photograph is the other input, and one button sends
     * whichever of them is filled.
     *
     * The provider is not named here any more. It is on the diagnostics page, which
     * is where a reader looks for what the build is made of, and a badge over
     * every assistant repeated it without ever being the answer to a question
     * somebody had while taking an order.
     */
    private Div assistantPanel(AssistantStatus assistant, AssistantPolicy policy, AssistantHistory history) {
        var panel = new Div();
        panel.addClassName("phone-order__assistant");

        // The controller is built whether or not there is a model behind it.
        // It is what decides which fields the model may see and what it may
        // write, and those rules are worth having, and worth asserting, on a
        // machine with no key.
        //
        // What it does need is a commercial key, and not because of what it
        // does: `FormAiController`'s constructor validates the licence over
        // HTTP, and with no key that call blocks for five minutes and then
        // throws, which takes this whole view down with it. So the question is
        // asked first, from a file rather than from the network, and the view
        // works without it minus the form filling. That is in
        // specs/FEEDBACK-25.3.md and it is why CommercialLicence exists.
        controller = CommercialLicence.isPresent() ? formController() : null;
        toolMarker = CommercialLicence.isPresent() ? toolMarker() : null;
        assistantController = Controllers.of(controller, tools(UI.getCurrent())).watching(toolMarker);

        if (!assistant.isAvailable()) {
            // And nothing to paste into either: an input that cannot reach a
            // model is worse than no input, because it looks like one that can.
            panel.add(Assistants.unavailable(assistant));
            return panel;
        }

        // Captured while the view is being built, because a response arrives on
        // a worker thread where there is no current UI to ask for.
        var ui = UI.getCurrent();

        var messages = new MessageList();
        // A model writes markdown whether or not anybody asked it to, and a
        // message list renders text, so its emphasis arrived as asterisks
        // around the words it meant to stress.
        messages.setMarkdown(true);

        try {
            // The orchestrator itself is free. The policy hook and the turn meter
            // are the two things this application cares about most. The lines
            // ride alongside the controller as a tool of ours, because a list
            // that grows has no field to fill until it has grown.
            //
            // No input component: this one is prompted from code, so that one
            // button can carry the pasted words and the photograph together.
            orchestrator = AiOrchestrator.builder(assistant.newSession(), Prompts.of("phone-order"))
                    .withMessageList(messages)
                    // What this panel said before the barista walked away from
                    // the screen. The map is empty because attachments are not
                    // kept: see AssistantHistory.
                    .withHistory(history.of(PANEL), java.util.Map.of())
                    .withController(assistantController)
                    .withRequestInterceptor(policy.interceptor())
                    .withResponseListener(event -> {
                        event.getMetadata().ifPresent(metadata -> meter.record(
                                metadata.tokenUsage() == null ? 0 : metadata.tokenUsage().totalTokens(),
                                metadata.finishReason()));
                        UiWork.on(ui, this::sayIfTheSlotIsMissing);
                        if (event.getError().isEmpty()) {
                            history.keep(PANEL, orchestrator.getHistory());
                        }
                    })
                    .withAssistantName(getTranslation("app.name"))
                    .build();
            panel.add(whatTheySaid, actions(), filled, messages);
            assistantReady = true;
        } catch (RuntimeException unavailable) {
            // A licence the machine does not have, or the components switched
            // off. Same treatment: say so where it can be seen.
            LOG.warn("The assistant panel could not be built: {}", unavailable.getMessage());
            panel.add(Assistants.unavailable(assistant));
        }

        return panel;
    }

    /**
     * The fill button and the photograph, on one line under the paste area.
     *
     * The photograph is an upload of ours rather than the orchestrator's file
     * receiver. The receiver hands its files to the orchestrator when a user
     * submits a message through an input component, and there is no input
     * component here, so keeping the bytes ourselves is what lets one button
     * send words and a picture in the same turn. Source tracking allows one
     * attachment per prompt, which is also why the upload takes one file.
     */
    private Div actions() {
        var fill = new Button(new Icon(VaadinIcon.MAGIC), event -> fill());
        fill.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        // A second click would start a second, paid turn.
        fill.setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE);
        Translations.bindText(fill, "assistant.fill");

        photo = attachment(VaadinIcon.FILE_PICTURE, "assistant.photo", null);
        // The camera, straight to it: on a phone or a tablet at the counter the
        // barista takes the picture of the scribbled note there and then. A
        // desktop browser ignores `capture` and opens the same file chooser as
        // the button beside it, so there the two were one button twice; the
        // camera is shown only on a touch device, where it saves the step of
        // the system's own menu.
        camera = attachment(VaadinIcon.CAMERA, "assistant.photo.camera", UploadCapture.ENVIRONMENT);
        // One column of buttons, all as wide as the widest, and the staged
        // photograph beside the whole column, as tall as it. A touch device
        // has one row more, the camera, and the column says so, because the
        // photograph is given the column's height rather than read from it.
        var actions = new Div(photo, camera, fill, stagedPhoto);
        actions.addClassName("phone-order__action-grid");
        camera.setVisible(false);
        camera.whenAttached(ui -> {
            ui.getPage().retrieveExtendedClientDetails(details -> {
                camera.setVisible(details.isTouchDevice());
                actions.setClassName("phone-order__action-grid--camera", details.isTouchDevice());
            });
            return () -> {
            };
        });

        stagedPhoto.addClassName("phone-order__staged");
        stagedPhoto.setVisible(false);

        filled.addClassName("phone-order__filled");
        filled.setVisible(false);
        return actions;
    }

    /**
     * One way of handing the assistant a picture.
     *
     * The file list is emptied the moment the bytes are ours, and that is the
     * repair rather than a tidy-up. `vaadin-upload` counts what is in its list
     * against {@code maxFiles} and disables its own add button when the count
     * is reached: with a limit of one, the second click did nothing at all,
     * while a browser that had not taken a picture yet opened the chooser
     * normally. Same screen, two behaviours, and neither of them said why. With
     * the list cleared the control never reaches its limit, so it opens the
     * chooser every time, everywhere; what is attached is said in words beside
     * it instead, which is also the only place it was ever legible.
     */
    private Upload attachment(VaadinIcon icon, String labelKey, UploadCapture capture) {
        var upload = new Upload(UploadHandler.inMemory((metadata, data) -> staged = new AiAttachment(
                metadata.fileName(), metadata.contentType(), data)));
        upload.setMaxFiles(1);
        upload.setAcceptedMimeTypes("image/*");
        upload.setMaxFileSize(8 * 1024 * 1024);
        // Nothing to drop onto: the drop target is a box the size of the form,
        // and this sits on one line beside a button.
        upload.setDropAllowed(false);
        upload.addClassName("phone-order__photo");
        if (capture != null) {
            upload.setCapture(capture);
        }
        upload.addAllFinishedListener(event -> {
            upload.clearFileList();
            showStagedPhoto();
        });

        var button = new Button(new Icon(icon));
        button.addThemeVariants(ButtonVariant.TERTIARY);
        Translations.bindText(button, labelKey);
        upload.setUploadButton(button);
        return upload;
    }

    /**
     * What is waiting to be sent, and the way to change your mind about it.
     *
     * The picture itself, beside the buttons that took it: a file name says
     * nothing about whether the note is legible, cut off or the wrong one, and
     * a phone names every photograph the same way. Seeing it here is the last
     * moment it costs nothing to take another. A thumbnail is too small to
     * read a scribble, so it opens full size on a click.
     */
    private void showStagedPhoto() {
        stagedPhoto.removeAll();
        stagedPhoto.setVisible(staged != null);
        if (staged == null) {
            return;
        }
        var photograph = staged;
        // A button rather than a clickable image, so the keyboard and a screen
        // reader reach it too.
        var zoom = new NativeButton("", event -> openPhoto(photograph));
        zoom.addClassName("phone-order__staged-zoom");
        zoom.add(new Image(photograph.data(), photograph.name(), photograph.mimeType()));
        Translations.bind(zoom, text -> {
            zoom.getElement().setAttribute("aria-label", text);
            zoom.getElement().setAttribute("title", text);
        }, "assistant.photo.zoom", photograph.name());

        var drop = new Button(new Icon(VaadinIcon.CLOSE_SMALL), event -> {
            staged = null;
            showStagedPhoto();
        });
        drop.addThemeVariants(ButtonVariant.TERTIARY);
        drop.addClassName("phone-order__staged-remove");
        Translations.bind(drop, text -> {
            drop.setAriaLabel(text);
            drop.setTooltipText(text);
        }, "assistant.photo.remove");
        stagedPhoto.add(zoom, drop);
    }

    /** The photograph at the size it was taken, as far as the screen allows. */
    private void openPhoto(AiAttachment photograph) {
        var full = new Image(photograph.data(), photograph.name(), photograph.mimeType());
        full.addClassName("phone-order__photo-full");
        Translations.bind(full, full::setAlt, "assistant.photo.preview");
        var dialog = new Dialog(full);
        dialog.addClassName("phone-order__photo-dialog");
        dialog.setHeaderTitle(photograph.name());
        var close = new Button(new Icon(VaadinIcon.CLOSE_SMALL), event -> dialog.close());
        close.addThemeVariants(ButtonVariant.TERTIARY);
        Translations.bind(close, close::setAriaLabel, "assistant.photo.close");
        dialog.getHeader().add(close);
        com.vaadin.bakery.base.ui.BackClosable.dialog(dialog);
        dialog.open();
    }

    /**
     * One turn, from whatever the barista has given us.
     *
     * A photograph with no words still needs a sentence, because a prompt is
     * what the turn is made of, so an empty paste area supplies one saying to
     * read the note. Both empty is the one case that asks rather than guesses.
     */
    private void fill() {
        var said = whatTheySaid.getValue() == null ? "" : whatTheySaid.getValue().trim();
        var attachment = staged;
        if (said.isBlank() && attachment == null) {
            Notification.show(getTranslation("assistant.fill.nothing"))
                    .addThemeVariants(NotificationVariant.LUMO_CONTRAST);
            return;
        }
        // The record is of this turn, so the previous turn's is not left
        // standing next to values it no longer describes.
        written.clear();
        showWhatWasFilled();

        var message = said.isBlank() ? getTranslation("assistant.fill.fromPhoto") : said;
        if (attachment == null) {
            orchestrator.prompt(message);
            return;
        }
        orchestrator.prompt(message, java.util.List.of(attachment));
        // Sent, so it is no longer waiting. The next turn is about the next
        // note, and the same picture twice is a second bill for nothing.
        staged = null;
        showStagedPhoto();
    }

    /**
     * Which fields the assistant wrote, as a line under the button.
     *
     * The marker on each field is the platform's answer to this and it is not
     * the same answer: it clears itself the moment the barista edits the field,
     * which is exactly when somebody wants to know what the assistant had done.
     * This line is built from the controller's own change events rather than
     * from the model's account of itself, so it says what actually happened to
     * the form and it survives the first keystroke.
     *
     * Lines and the pickup are absent from it on purpose: they are not fields,
     * they arrive through tools of ours, and the tools already report them.
     */
    private void showWhatWasFilled() {
        filled.setVisible(!written.isEmpty());
        if (!written.isEmpty()) {
            filled.setText(getTranslation("assistant.filled", String.join(", ", written)));
        }
    }

    /**
     * Says so when the turn left the pickup empty.
     *
     * The slot is the one thing on this screen the model cannot write directly,
     * and a model that skips the tool still writes a sentence saying when the
     * order will be collected: watched twice, it announced a Friday at five
     * that no field held. The form is what the bakery reads, so when the lines
     * are there and the pickup is not, the screen says it out loud rather than
     * leaving the chat's account of it standing.
     */
    private Void sayIfTheSlotIsMissing() {
        if (!editor.getLines().isEmpty() && picker.getDate() == null) {
            // Longer than the default five seconds: it arrives at the end of a
            // turn the reader spent watching the form fill itself, and it is
            // the one thing on the screen that is missing rather than wrong.
            var warning = Notification.show(getTranslation("assistant.slot.missing"), 9000,
                    Notification.Position.BOTTOM_START);
            warning.addThemeVariants(NotificationVariant.LUMO_WARNING);
        }
        return null;
    }

    /**
     * The controller, and every rule the specification puts on what the model
     * may touch.
     *
     * The container it walks holds the customer form, the lines and the slot
     * picker, so a field is in scope by being on the form rather than by being
     * listed here. What is listed here is the exceptions: the one field the
     * model must never see, and the one field whose values it may search but
     * not invent.
     */
    private FormAiController formController() {
        var built = new FormAiController(aiForm);

        // AC2, first rule. A staff only note is not a field the model gets to
        // have an opinion about, and a customer's words must never land in it.
        built.ignoreField(internalNote);

        // The order lines and the pickup slot are written by tools of ours,
        // which check what the form cannot: that the product is sold, that the
        // day is open and the slot has room, and they refuse with a reason the
        // model corrects itself from. Up to 25.3.0-beta2 the controller did not
        // walk into a composite, so it never saw these fields. Since beta3 it does,
        // and without this it offered them to the model to write directly,
        // past every one of those checks. Line fields come and go with the
        // lines, so each one is ignored as it is created. The price is the
        // marker: an ignored field is not marked when our tool writes it, and
        // nothing keeps a field from fill_form while still marking it.
        // https://github.com/vaadin/flow-components/issues/10916
        //
        // The marker is not the price any more: toolMarker() puts it back on
        // these fields with a controller of their own, whose fill_form the
        // model never sees.
        built.ignoreField(picker.locationSelect());
        built.ignoreField(picker.datePicker());
        built.ignoreField(picker.timeSelect());
        editor.forEachLineFieldFromNowOn(built::ignoreField);

        // AC2, second rule. The field offers the people the bakery already
        // knows and accepts nothing else, so "search but do not create" is a
        // property of the option set rather than an instruction in a prompt.
        built.fieldValueOptions(ValueOptions.forField(knownCustomer)
                .options((filter, limit) -> {
                    var wanted = limit == null ? 20 : limit;
                    // Same rule as the field itself: with nothing to search
                    // for, the option set is the customers on existing orders
                    // rather than the empty list a blank search returns.
                    return filter == null || filter.isBlank()
                            ? customerSearch.servedRecently(wanted)
                            : customerSearch.search(filter, wanted);
                })
                .itemLabelGenerator(customer -> customer.getFullName() + " <" + customer.getEmail() + ">"));

        built.describeField(firstName, "The caller's first name, as they said it.");
        built.describeField(lastName, "The caller's surname. Leave empty rather than guessing one.");
        built.describeField(email, "The caller's email, only if they actually gave one.");
        built.describeField(phone, "The caller's telephone number, digits and spaces as they said it.");
        built.describeField(knownCustomer,
                "An existing customer of the bakery. Search it before filling the name fields by hand. "
                        + "If nobody matches, leave it empty: only a person may add a customer.");

        // One line per field the model wrote, after a successful turn, on the
        // UI thread with the lock held, so it can touch components directly.
        built.addFieldValueChangeListener(event -> {
            if (event.getField() instanceof HasLabel labelled && labelled.getLabel() != null
                    && !labelled.getLabel().isBlank()) {
                written.add(labelled.getLabel());
            }
            showWhatWasFilled();
        });

        // Every value comes back with the words it was read from and how sure
        // the model was, which is what the marker popover below shows.
        built.setSourceTrackingEnabled(true);
        markLikeTheForm(built);
        return built;
    }

    /**
     * The marker for the lines and the pickup, which our tools write.
     *
     * A {@code FormAiController} marks every field that changed during a turn,
     * whoever changed it, and shimmers every field it could write while the
     * turn runs. Both come from the request and response events alone. So a
     * controller over the box that holds the lines and the slot picker, taking
     * part in each turn but with none of its tools handed to the model, gives
     * those fields the same animation and marker as the customer fields while
     * {@code add_order_line} and {@code propose_pickup_slot} stay the only way
     * to write them. The controller has no public way to mark a field or to
     * give it a source from outside {@code fill_form}, which is what this
     * stands in for: see FEEDBACK-25.4.md.
     */
    private FormAiController toolMarker() {
        var built = new FormAiController(toolFields);
        markLikeTheForm(built);
        return built;
    }

    private void markLikeTheForm(FormAiController built) {
        built.setFieldMarkerEnabled(true);
        Translations.onLocale(this, locale -> built.setFieldMarkerI18n(markerTexts(locale)));
        built.setFieldMarkerPopoverContentProvider(this::whereItCameFrom);
    }

    /**
     * The marker's own popover content: the snippet the value was read from,
     * and how sure the model was of it. The platform supplies the badge, the
     * explanation and the revert control around this.
     */
    private com.vaadin.flow.component.Component whereItCameFrom(FieldValueChangeEvent event) {
        var content = new Div();
        content.addClassName("phone-order__source");

        // What fill_form recorded, or else what our own tool was told.
        var source = event.getFieldSource().or(() -> ToolSources.of(event.getField())).orElse(null);
        if (source == null) {
            return Translations.bindText(new Span(), "assistant.source.none");
        }

        if (source.confidence() != null) {
            var confidence = Translations.bindText(new Badge(), confidenceKey(source.confidence()));
            confidence.addThemeVariants(BadgeVariant.SMALL, confidenceVariant(source.confidence()));
            content.add(confidence);
        }

        source.extracts().stream().map(SourceExtract::text)
                .filter(text -> text != null && !text.isBlank())
                .forEach(text -> {
                    // The quotation marks are CSS, so they follow the reader's
                    // language instead of being a literal in here.
                    var quote = new Span(text);
                    quote.addClassName("phone-order__quote");
                    content.add(quote);
                });
        if (source.extracts().isEmpty()) {
            content.add(Translations.bindText(new Span(), "assistant.source.noExtract"));
        }
        return content;
    }

    private FieldMarkerI18n markerTexts(java.util.Locale locale) {
        var texts = new FieldMarkerI18n();
        texts.setBadgeLabel(getTranslation(locale, "assistant.marker.badge"));
        texts.setBadgeTooltip(getTranslation(locale, "assistant.marker.tooltip"));
        texts.setMessage(getTranslation(locale, "assistant.marker.message"));
        texts.setRevert(getTranslation(locale, "assistant.marker.revert"));
        return texts;
    }

    private static String confidenceKey(ConfidenceLevel level) {
        return "assistant.confidence." + level.name();
    }

    private static BadgeVariant confidenceVariant(ConfidenceLevel level) {
        return switch (level) {
            case HIGH -> BadgeVariant.SUCCESS;
            case MEDIUM -> BadgeVariant.CONTRAST;
            case LOW -> BadgeVariant.ERROR;
        };
    }

    /** The note the barista keeps for the kitchen, which takes dictation with or without the assistant. */
    TextArea internalNoteField() {
        return internalNote;
    }

    /** What is waiting to ride with the next prompt, for the test that asserts it can be seen. */
    Div stagedPhoto() {
        return stagedPhoto;
    }

    /** The two photograph uploads, for the test that asserts how each one asks for a picture. */
    java.util.List<Upload> photoUploads() {
        return java.util.Arrays.asList(photo, camera);
    }

    /** The controller, for the tests that assert on what the model may do. */
    FormAiController controller() {
        return controller;
    }

    /**
     * Ours, beside the controller's.
     *
     * The lines are here rather than on the form because a list that grows has
     * no field to fill until it has grown, and the slot is here because the
     * bakery has to be allowed to say no with a reason. Both are also invisible
     * to field discovery, which does not walk into a {@code Composite}.
     */
    private com.vaadin.flow.component.ai.provider.LlmProvider.ToolSpec[] tools(com.vaadin.flow.component.UI ui) {
        return new com.vaadin.flow.component.ai.provider.LlmProvider.ToolSpec[] {
                new OrderLineTool(catalogue, editor, ui),
                new PickupSlotTool(slotService, picker, ui) };
    }

    /** What the orchestrator is handed, for the tests that bracket a turn by hand. */
    com.vaadin.flow.component.ai.orchestrator.AiController assistantController() {
        return assistantController;
    }

    /** Where a field's value came from, for the tests that assert on the popover. */
    java.util.Optional<com.vaadin.flow.component.ai.common.ValueSource> sourceOf(
            com.vaadin.flow.component.HasValue<?, ?> field) {
        return (controller == null ? java.util.Optional.<com.vaadin.flow.component.ai.common.ValueSource>empty()
                : controller.getFieldSource(field)).or(() -> ToolSources.of(field));
    }

    /** Exactly what the model is handed, for the tests that assert on it. */
    java.util.List<com.vaadin.flow.component.ai.provider.LlmProvider.ToolSpec> allTools() {
        return assistantController.getTools();
    }

    SlotPicker picker() {
        return picker;
    }

    /** One turn, for the tests that drive the assistant rather than a person. */
    void ask(String message) {
        orchestrator.prompt(message);
    }

    /** Any product the bakery really sells, for a test that needs a valid one. */
    String anyProductName() {
        return catalogue.availableProducts().getFirst().getName();
    }

    /**
     * What stops this save, as a translation key, or {@code null} when nothing
     * does. This only catches what the view itself can know before asking:
     * whether there is anything to order, a way to reach the customer, and a
     * chosen slot. Everything {@code OrderService.place} can still refuse
     * (a product not baked that day, a lead time violation, a full slot) rolls
     * back cleanly on its own, because resolving the customer and placing the
     * order now happen in the one transaction that method runs.
     */
    private String refuse() {
        if (editor.getLines().isEmpty()) {
            return "board.editor.linesRequired";
        }
        if (email.getValue() == null || email.getValue().isBlank()) {
            return "board.editor.emailRequired";
        }
        if (picker.getDate() == null || picker.getTime() == null) {
            return "ordering.slot.notChosen";
        }
        return null;
    }


    TurnMeter meter() {
        return meter;
    }

    TextField firstNameField() {
        return firstName;
    }

    TextField lastNameField() {
        return lastName;
    }

    TextField phoneField() {
        return phone;
    }

    TextArea pasteField() {
        return whatTheySaid;
    }

    OrderLineEditor editor() {
        return editor;
    }
}
