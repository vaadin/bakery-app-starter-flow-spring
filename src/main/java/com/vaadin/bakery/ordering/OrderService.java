package com.vaadin.bakery.ordering;

import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.catalogue.Product;
import com.vaadin.bakery.catalogue.ProductRepository;
import com.vaadin.bakery.catalogue.VatRates;
import com.vaadin.bakery.people.Customer;
import com.vaadin.bakery.people.CustomerService;
import com.vaadin.bakery.people.Role;
import com.vaadin.bakery.people.User;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Year;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderRepository orders;
    private final ProductRepository products;
    private final SlotService slots;
    private final Clock clock;
    private final CustomerService customers;
    private final OrderActivity activity;
    private final VatRates vatRates;
    private final org.springframework.context.ApplicationEventPublisher events;

    public OrderService(OrderRepository orders, ProductRepository products, SlotService slots, Clock clock,
            CustomerService customers, OrderActivity activity, VatRates vatRates,
            org.springframework.context.ApplicationEventPublisher events) {
        this.orders = orders;
        this.products = products;
        this.slots = slots;
        this.clock = clock;
        this.customers = customers;
        this.activity = activity;
        this.vatRates = vatRates;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public Optional<Order> byReference(String reference) {
        return orders.findByReference(reference);
    }

    @Transactional(readOnly = true)
    public Optional<Order> byReferenceAndToken(String reference, String token) {
        return orders.findByReference(reference)
                .filter(order -> token != null && order.getTrackingToken().equals(token));
    }

    /** Row details, resolved while a session is still open. */
    @Transactional(readOnly = true)
    public List<OrderDetailLine> detailLines(String reference) {
        return orders.findByReference(reference)
                .map(order -> order.getItems().stream()
                        .map(item -> new OrderDetailLine(item.getProduct().getId(), item.getQuantity(),
                                item.getProduct().getName(), item.getComment(),
                                item.getProduct().getAllergens().stream()
                                        .map(allergen -> allergen.translationKey())
                                        .sorted()
                                        .toList(),
                                item.gross()))
                        .toList())
                .orElse(List.of());
    }

    /** The conversation, as data. */
    @Transactional(readOnly = true)
    public List<OrderMessageLine> messages(String reference) {
        return orders.findByReference(reference)
                .map(order -> order.getMessages().stream()
                        .map(message -> new OrderMessageLine(message.getId(), message.getAuthorName(),
                                message.isFromStaff(), message.getText(), message.getSentAt(),
                                message.isReadByStaff(),
                                message.getAttachments().stream()
                                        .map(attachment -> new OrderMessageLine.Attachment(attachment.getId(),
                                                attachment.getFilename(), attachment.getContentType(),
                                                attachment.isImage()))
                                        .toList()))
                        .toList())
                .orElse(List.of());
    }

    /** An attachment's bytes, as a file the browser can be sent. */
    public record AttachmentFile(String filename, String contentType, byte[] data) {
    }

    /**
     * One attachment of one order's conversation, for whoever may read it:
     * staff, or the customer holding that order's tracking token. Anything
     * else answers empty, an attachment of another order included, so a
     * caller cannot tell a refusal from a file that does not exist.
     */
    @Transactional(readOnly = true)
    public Optional<AttachmentFile> attachment(String reference, Long attachmentId, String token, boolean staff) {
        return orders.findByReference(reference)
                .filter(order -> staff || (token != null && order.getTrackingToken().equals(token)))
                .flatMap(order -> order.getMessages().stream()
                        .flatMap(message -> message.getAttachments().stream())
                        .filter(attachment -> attachment.getId().equals(attachmentId))
                        .findFirst())
                .map(attachment -> new AttachmentFile(attachment.getFilename(), attachment.getContentType(),
                        attachment.getData()));
    }

    /** The token that opens an order's tracking page, for the links on that page. */
    @Transactional(readOnly = true)
    public Optional<String> trackingToken(String reference) {
        return orders.findByReference(reference).map(Order::getTrackingToken);
    }

    /** Posting is what makes the badge move, so it also marks staff messages read. */
    @Transactional
    public OrderMessageLine post(String reference, String authorName, boolean fromStaff, User author, String text,
            List<OrderMessageAttachment> attachments) {
        var order = orders.findByReference(reference)
                .orElseThrow(() -> new com.vaadin.bakery.base.error.DomainException.NotFound(
                        "ordering.order.notFound"));
        if (order.getState() == OrderState.PICKED_UP || order.getState() == OrderState.CANCELLED) {
            throw new com.vaadin.bakery.base.error.DomainException.RuleViolation("ordering.message.closed");
        }
        var message = new OrderMessage();
        message.setAuthorName(authorName);
        message.setFromStaff(fromStaff);
        message.setAuthor(author);
        message.setText(com.vaadin.bakery.base.SafeHtml.text(text));
        message.setReadByStaff(fromStaff);
        attachments.forEach(attachment -> message.getAttachments().add(attachment));
        order.getMessages().add(message);
        orders.save(order);
        // Everybody with this order open hears about it, which is the
        // difference between a message thread and a page you have to reload.
        activity.changed(reference);
        return new OrderMessageLine(message.getId(), message.getAuthorName(), message.isFromStaff(),
                message.getText(), message.getSentAt(), message.isReadByStaff(),
                message.getAttachments().stream()
                        .map(attachment -> new OrderMessageLine.Attachment(attachment.getId(),
                                attachment.getFilename(), attachment.getContentType(), attachment.isImage()))
                        .toList());
    }

    @Transactional
    public void markMessagesRead(String reference) {
        orders.findByReference(reference).ifPresent(order -> {
            order.getMessages().forEach(message -> message.setReadByStaff(true));
            orders.save(order);
        });
    }

    @Transactional(readOnly = true)
    public long unreadMessages(String reference) {
        return orders.findByReference(reference)
                .map(order -> order.getMessages().stream()
                        .filter(message -> !message.isReadByStaff())
                        .count())
                .orElse(0L);
    }

    /** The whole history, with the author name read while the session is open. */
    @Transactional(readOnly = true)
    public List<OrderHistoryLine> historyLines(String reference) {
        return orders.findByReference(reference)
                .map(order -> order.getHistory().stream()
                        .map(entry -> new OrderHistoryLine(entry.getTimestamp(), entry.getMessage(),
                                entry.getNewState(),
                                entry.getCreatedBy() == null ? null : entry.getCreatedBy().getFullName(),
                                entry.getDetail()))
                        .toList())
                .orElse(List.of());
    }

    /** The last few history entries, already translated to keys and text. */
    @Transactional(readOnly = true)
    public List<String> recentHistoryKeys(String reference, int count) {
        return orders.findByReference(reference)
                .map(order -> order.getHistory().stream()
                        .skip(Math.max(0, order.getHistory().size() - count))
                        .map(entry -> entry.getMessage())
                        .toList())
                .orElse(List.of());
    }

    /** A one line summary of what is in the order, for the expensive column. */
    @Transactional(readOnly = true)
    public String itemsSummary(String reference) {
        return orders.findByReference(reference)
                .map(order -> order.getItems().stream()
                        .map(item -> item.getQuantity() + " x " + item.getProduct().getName())
                        .reduce((a, b) -> a + ", " + b)
                        .orElse(""))
                .orElse("");
    }

    @Transactional(readOnly = true)
    public Optional<Order> byId(Long id) {
        return orders.findById(id);
    }

    /**
     * The kitchen board, as data. Read inside a transaction, used outside one.
     */
    @Transactional(readOnly = true)
    public List<KitchenTicket> kitchenTickets(LocalDate from, LocalDate to) {
        return orders.findByPickupDateBetweenAndStateInOrderByPickupDateAscPickupTimeAsc(from, to,
                        OrderState.kitchenColumns())
                .stream()
                .map(this::kitchenTicket)
                .toList();
    }

    /**
     * One order as the kitchen sees it, when it belongs on the board: picked up
     * between {@code from} and {@code to} and in a kitchen column. Empty when it
     * does not, which is how a ticket that left the board is told to go.
     * A transaction of its own, because the board asks after another one
     * commits, and joining that finished transaction is not a read to rely on.
     */
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public Optional<KitchenTicket> kitchenTicket(Long orderId, LocalDate from, LocalDate to) {
        return orders.findById(orderId)
                .filter(order -> !order.getPickupDate().isBefore(from) && !order.getPickupDate().isAfter(to))
                .filter(order -> OrderState.kitchenColumns().contains(order.getState()))
                .map(this::kitchenTicket);
    }

    private KitchenTicket kitchenTicket(Order order) {
        var full = orders.findByReference(order.getReference()).orElse(order);
        return new KitchenTicket(full.getId(), full.getReference(), full.getPickupDate(),
                full.getPickupTime(), full.getCustomer().getFirstName(), full.getState(),
                full.getItems().stream()
                        .map(item -> item.getQuantity() + " x " + item.getProduct().getName()
                                + (item.getComment() == null || item.getComment().isBlank()
                                        ? "" : " (" + item.getComment() + ")"))
                        .toList(),
                full.getItems().stream()
                        .flatMap(item -> item.getProduct().getAllergens().stream())
                        .map(allergen -> allergen.translationKey())
                        .distinct()
                        .sorted()
                        .toList(),
                full.getAssignedBaker() == null ? null : full.getAssignedBaker().getFullName(),
                full.getAssignedBaker() == null ? null : full.getAssignedBaker().getId());
    }

    @Transactional(readOnly = true)
    public List<Order> kitchenBoard(LocalDate from, LocalDate to) {
        return orders.findByPickupDateBetweenAndStateInOrderByPickupDateAscPickupTimeAsc(from, to,
                OrderState.kitchenColumns());
    }

    /**
     * The whole of placing an order, in one transaction. Everything is
     * revalidated here because a cart may have been open for an hour: the
     * product may have gone, the price may have changed, and the day may have
     * been closed while the customer was choosing.
     */
    @Transactional
    public Order place(List<CartLine> cart, Customer customer, PickupLocation location, LocalDate date,
            LocalTime time, Channel channel, String customerNote, User createdBy) {
        if (cart.isEmpty()) {
            throw new DomainException.RuleViolation("ordering.cart.empty");
        }
        var order = new Order();
        order.setCustomer(customer);
        order.setPickupLocation(location);
        order.setPickupDate(date);
        order.setPickupTime(time);
        order.setChannel(channel);
        order.setCustomerNote(customerNote);
        order.setCreatedBy(createdBy);
        order.setState(OrderState.NEW);

        int maxLeadTime = 0;
        for (CartLine line : cart) {
            Product product = products.findById(line.productId())
                    .orElseThrow(() -> new DomainException.NotFound("catalogue.product.gone"));
            if (!product.isAvailable()) {
                throw new DomainException.RuleViolation("ordering.product.unavailable", product.getName());
            }
            if (!product.isAvailableOn(date.getDayOfWeek())) {
                throw new DomainException.RuleViolation("ordering.product.notOnThatDay", product.getName());
            }
            maxLeadTime = Math.max(maxLeadTime, product.getLeadTimeDays());

            var item = new OrderItem();
            item.setProduct(product);
            item.setQuantity(line.quantity());
            item.setUnitPriceCents(product.getPriceCents());
            item.setVat(product.getVatRate(), vatRates.percent(product.getVatRate()));
            item.setComment(line.comment());
            order.getItems().add(item);
        }

        if (date.isBefore(LocalDate.now(clock).plusDays(maxLeadTime))) {
            throw new DomainException.RuleViolation("ordering.slot.leadTimeViolated", maxLeadTime);
        }
        if (location == null || date == null || time == null) {
            throw new DomainException.RuleViolation("ordering.slot.notChosen");
        }
        if (!slots.isOpenAt(location, date, time)) {
            throw new DomainException.RuleViolation("ordering.slot.closedThen", location.getName(), time.toString());
        }

        order.recalculateTotals();
        order.setReference(nextReference());
        order.setTrackingToken(newToken());
        order.addHistory(new OrderHistoryItem(OrderState.NEW, "ordering.history.placed", createdBy));
        return changed(orders.save(order));
    }

    /**
     * The same placement, but for a screen that has not resolved a
     * {@code Customer} yet: the counter and the telephone, neither of which
     * has a session cart or a binder-validated contact step behind it.
     *
     * Resolving and placing happen in this one transaction rather than the
     * caller first calling {@code CustomerService.findOrCreate} and then this
     * class's other {@code place}: that call is {@code @Transactional} on its
     * own and commits immediately, so a refusal here (a product not baked on
     * that day, a lead time violation the client-side calendar missed, a slot
     * that filled up) would otherwise leave a created or renamed
     * {@code Customer} behind even though no order exists. Everything in this
     * method, the customer write included, rolls back together.
     */
    @Transactional
    public Order place(List<CartLine> cart, String firstName, String lastName, String email, String phone,
            PickupLocation location, LocalDate date, LocalTime time, Channel channel, String customerNote,
            User createdBy) {
        var customer = customers.findOrCreate(firstName, lastName, email, phone);
        return place(cart, customer, location, date, time, channel, customerNote, createdBy);
    }

    /**
     * Replaces an order's lines. The prices are taken again from the catalogue
     * rather than kept from the old items, because an order that is being
     * changed is being priced now.
     */
    @Transactional
    public Order updateLines(Order order, List<CartLine> lines, User actor) {
        if (lines.isEmpty()) {
            throw new DomainException.RuleViolation("ordering.cart.empty");
        }
        var current = orders.findById(order.getId())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        // The caller handed us the order as their screen had it. Loading it
        // again by id throws that away, and with it the version column, so two
        // baristas editing one order both saved and the second silently won.
        // Comparing the versions is what makes the second one lose out loud.
        if (order.getVersion() != current.getVersion()) {
            throw new OptimisticLockingFailureException(
                    "Order " + current.getReference() + " changed since it was opened: the screen had version "
                            + order.getVersion() + " and the database has " + current.getVersion());
        }

        // A product the order did not have is held to the rules a new order is:
        // baked that weekday, and early enough. One already on it was accepted
        // when it was ordered, and a day closer is not a reason to refuse it.
        var had = current.getItems().stream().map(item -> item.getProduct().getId())
                .collect(java.util.stream.Collectors.toSet());
        var items = new java.util.ArrayList<OrderItem>();
        for (CartLine line : lines) {
            Product product = products.findById(line.productId())
                    .orElseThrow(() -> new DomainException.NotFound("catalogue.product.gone"));
            if (!product.isAvailable()) {
                throw new DomainException.RuleViolation("ordering.product.unavailable", product.getName());
            }
            if (!had.contains(product.getId())) {
                if (!product.isAvailableOn(current.getPickupDate().getDayOfWeek())) {
                    throw new DomainException.RuleViolation("ordering.product.notOnThatDay", product.getName());
                }
                // Only for a product that asks for notice: one baked every morning
                // goes on any order, even one being corrected after its day.
                if (product.getLeadTimeDays() > 0
                        && current.getPickupDate().isBefore(LocalDate.now(clock).plusDays(product.getLeadTimeDays()))) {
                    throw new DomainException.RuleViolation("ordering.product.tooSoon", product.getName(),
                            product.getLeadTimeDays());
                }
            }
            var item = new OrderItem();
            item.setProduct(product);
            item.setQuantity(line.quantity());
            item.setUnitPriceCents(product.getPriceCents());
            item.setVat(product.getVatRate(), vatRates.percent(product.getVatRate()));
            item.setComment(line.comment());
            items.add(item);
        }

        // What the change cost, and what it was, before it is applied, so the
        // history can say what moved rather than only that something did.
        var wasCents = current.getTotalGrossCents();
        var was = current.getItems().stream()
                .map(item -> new CartLine(item.getProduct().getId(), item.getQuantity(), item.getComment()))
                .toList();
        int nowCents = items.stream().mapToInt(item -> item.net().cents() + item.vat().cents()).sum();

        // Saving is one button for the whole panel, so this runs whenever
        // anything on it was saved: a state moved, a note typed, the lines left
        // exactly as they were. An order whose history says its lines changed
        // when they did not is an order nobody can read the history of, and the
        // total is compared as well because the same lines reprice when a
        // product's price has moved since the order was taken. Compared before
        // the order is touched: replacing its items with equal ones still
        // bumped its version, and the next save from the same screen failed.
        if (was.equals(lines) && wasCents == nowCents) {
            return current;
        }

        // Mutated in place rather than replaced: the collection has orphan
        // removal, and Hibernate only tracks removals against the very
        // instance it manages, not a new list handed to the setter.
        current.getItems().clear();
        current.getItems().addAll(items);
        current.recalculateTotals();

        var detail = wasCents == current.getTotalGrossCents() ? null
                : wasCents + ">" + current.getTotalGrossCents();
        current.addHistory(new OrderHistoryItem(current.getState(), "ordering.history.linesChanged",
                detail, actor));
        return changed(orders.save(current));
    }

    /**
     * The internal note, by reference rather than by the caller's copy.
     *
     * It is a scratchpad, not a figure anybody reconciles, so it does not need
     * the version check the lines get. Loading the row here is what stops it
     * needing one: saving the caller's detached copy bumped the version under
     * the screen that was holding it, and the next line save then failed
     * against work nobody else had touched.
     */
    @Transactional
    public void updateInternalNote(String reference, String note, User actor) {
        orders.findByReference(reference).ifPresent(order -> {
            var written = note == null || note.isBlank() ? null : note;
            if (java.util.Objects.equals(written, order.getInternalNote())) {
                return;
            }
            order.setInternalNote(written);
            // That it changed and who changed it; the note itself is on the panel.
            order.addHistory(new OrderHistoryItem(order.getState(), "ordering.history.noteChanged", actor));
            changed(orders.save(order));
        });
    }

    @Transactional
    public Order changeState(Order order, OrderState target, String message, User actor) {
        var current = orders.findById(order.getId())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        if (current.getState() == target) {
            return current;
        }
        if (!current.getState().canMoveTo(target)) {
            throw new DomainException.RuleViolation("ordering.state.illegalTransition",
                    current.getState().name(), target.name());
        }
        // Enforced here rather than in the buttons, so no other path can route
        // around it. See the transition table in specs/04-security.md.
        if (actor != null && !target.settableBy(actor.getRole())) {
            throw new DomainException.RuleViolation("ordering.state.notYourRole", target.name());
        }
        // Reopening a cancelled order is the same commercial decision as
        // cancelling it, so the role rule that keeps a baker out of one keeps
        // them out of the other.
        if (current.getState() == OrderState.CANCELLED && actor != null && actor.getRole() == Role.BAKER) {
            throw new DomainException.RuleViolation("ordering.state.notYourRole", target.name());
        }
        // Read before the write, or the detail says "READY>READY".
        var was = current.getState();
        current.setState(target);
        // The transition itself, as data: the view translates both names, so a
        // change made in Spanish reads correctly in English.
        current.addHistory(new OrderHistoryItem(target, message, was + ">" + target, actor));
        var saved = orders.save(current);
        // Handing it over issues the invoice, in this transaction, whichever
        // screen did it: the panel, the kitchen's hand-over button, or a bulk
        // action on the board. Only the panel used to, so an order handed over
        // in the kitchen was picked up with no invoice.
        if (target == OrderState.PICKED_UP) {
            events.publishEvent(new OrderPickedUp(saved));
        }
        return changed(saved);
    }

    /**
     * The customer's own change to what they ordered, from the tracking page:
     * only while the bakery has not confirmed it, the same rule as moving the
     * pickup and cancelling. The history records it as the customer's.
     */
    @Transactional
    public Order updateLinesAsCustomer(Order order, List<CartLine> lines) {
        var current = orders.findById(order.getId())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        if (current.getState() != OrderState.NEW) {
            throw new DomainException.RuleViolation("ordering.edit.customerTooLate");
        }
        return updateLines(order, lines, null);
    }

    /** The states in which the staff may still move a pickup: nothing is ready yet. */
    private static final java.util.Set<OrderState> MOVABLE = java.util.EnumSet.of(OrderState.NEW,
            OrderState.CONFIRMED, OrderState.IN_PREPARATION);

    /**
     * Moves the pickup to another place, day or time, for a customer who rang.
     * Allowed until the order is ready, and checked like a new order: the
     * location open that day and at that time, the day far enough ahead for
     * every product on it, and every product baked that weekday.
     */
    @Transactional
    public Order reschedule(Order order, PickupLocation location, LocalDate date, LocalTime time, User actor) {
        var current = orders.findByReference(order.getReference())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        if (!MOVABLE.contains(current.getState())) {
            throw new DomainException.RuleViolation("ordering.reschedule.tooLate");
        }
        return moveTo(current, location, date, time, actor);
    }

    /**
     * The customer's own change, from the tracking page: only while the bakery
     * has not confirmed the order, the same rule as cancelling it.
     */
    @Transactional
    public Order rescheduleAsCustomer(Order order, PickupLocation location, LocalDate date, LocalTime time) {
        var current = orders.findByReference(order.getReference())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        if (current.getState() != OrderState.NEW) {
            throw new DomainException.RuleViolation("ordering.reschedule.customerTooLate");
        }
        return moveTo(current, location, date, time, null);
    }

    private Order moveTo(Order current, PickupLocation location, LocalDate date, LocalTime time, User actor) {
        if (location == null || date == null || time == null) {
            throw new DomainException.RuleViolation("ordering.slot.notChosen");
        }
        if (location.equals(current.getPickupLocation()) && date.equals(current.getPickupDate())
                && time.equals(current.getPickupTime())) {
            return current;
        }
        int maxLeadTime = 0;
        for (var item : current.getItems()) {
            var product = item.getProduct();
            if (!product.isAvailableOn(date.getDayOfWeek())) {
                throw new DomainException.RuleViolation("ordering.product.notOnThatDay", product.getName());
            }
            maxLeadTime = Math.max(maxLeadTime, product.getLeadTimeDays());
        }
        if (date.isBefore(LocalDate.now(clock).plusDays(maxLeadTime))) {
            throw new DomainException.RuleViolation("ordering.slot.leadTimeViolated", maxLeadTime);
        }
        if (!slots.isOpenAt(location, date, time) || !slots.options(location, date).contains(time)) {
            throw new DomainException.RuleViolation("ordering.slot.closedThen", location.getName(), time.toString());
        }
        // As data, both halves: the view formats the dates in the reader's language.
        var detail = pickup(current.getPickupDate(), current.getPickupTime(), current.getPickupLocation())
                + ">" + pickup(date, time, location);
        current.setPickupLocation(location);
        current.setPickupDate(date);
        current.setPickupTime(time);
        current.addHistory(new OrderHistoryItem(current.getState(), "ordering.history.rescheduled", detail, actor));
        var saved = orders.save(current);
        activity.changed(saved.getReference());
        return changed(saved);
    }

    /** "2026-12-05 12:30 Bakery", the form a reschedule's history detail keeps. */
    private static String pickup(LocalDate date, LocalTime time, PickupLocation location) {
        return date + " " + time + " " + location.getName();
    }

    /** A customer may withdraw only while nothing has been baked. */
    @Transactional
    public Order cancelAsCustomer(Order order) {
        var current = orders.findById(order.getId())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        if (current.getState() != OrderState.NEW) {
            throw new DomainException.RuleViolation("ordering.cancel.tooLate");
        }
        return changeState(current, OrderState.CANCELLED, "ordering.history.cancelledByCustomer", null);
    }

    @Transactional
    public Order assign(Order order, User baker) {
        var current = orders.findById(order.getId())
                .orElseThrow(() -> new DomainException.NotFound("ordering.order.notFound"));
        current.setAssignedBaker(baker);
        // Who took it, written by whoever took it.
        current.addHistory(new OrderHistoryItem(current.getState(), "ordering.history.assigned",
                baker == null ? null : baker.getFullName(), baker));
        return changed(orders.save(current));
    }

    @Transactional
    public Order save(Order order) {
        order.recalculateTotals();
        return changed(orders.save(order));
    }

    /**
     * Tells whoever keeps a copy of the orders, the kitchen board first of all,
     * that this one changed. Every write path ends here, so an order placed in
     * the shop or moved on the order board reaches the kitchen as well as one
     * moved in the kitchen itself.
     */
    private Order changed(Order order) {
        // The customer's tracking page and every panel open on the order.
        activity.changed(order.getReference());
        events.publishEvent(new OrderChanged(order.getId()));
        return order;
    }

    String nextReference() {
        String year = String.valueOf(Year.now(clock).getValue());
        for (int attempt = 0; attempt < 50; attempt++) {
            long sequence = orders.count() + 1 + attempt;
            String candidate = "ORD-%s-%06d".formatted(year, sequence);
            if (!orders.existsByReference(candidate)) {
                return candidate;
            }
        }
        throw new DomainException.Conflict("ordering.reference.exhausted");
    }

    private static String newToken() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
