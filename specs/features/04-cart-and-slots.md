# Feature 04: Cart and pickup day and time

## Overview

The cart, and the part that makes a bakery a bakery: you cannot pick up a cake on a day the shop is closed, on a day that is already full, or tomorrow when the cake needs two days.

Covers V5 to V11.

## Behaviour

### The cart

- Lives in a `@VaadinSessionScope` bean holding a `ListSignal<CartLine>` where `CartLine` is a record of product id, quantity and comment. Never persisted.
- The header badge binds to a computed signal of the total quantity. It updates the moment a card's add button is pressed, from any view.
- The cart page lists lines with a quantity stepper, a per line comment, a remove action, and the running net, VAT and gross totals, all computed signals.
- Setting a quantity to zero removes the line.
- The cart survives navigation and a language switch. It does not survive a session timeout, and the page says so if it happens.

### Location and date

- The visitor picks a pickup location. Changing it re invalidates the calendar, because closures and opening hours are per location.
- The date picker disables:
  - weekdays the location is closed, with `setDisabledWeekdays`,
  - closure dates for that location,
  - any date earlier than today plus the largest lead time in the cart.
- Each rendered day carries metadata from a `DateMetadataProvider`: a custom part name, `closed` or `free`, and the reason a day is disabled, using the closure reason when there is one.
- Changing the location or the cart contents calls `refreshDateMetadata()` rather than rebuilding the picker.

### Time

- The time is when the customer will come, so the bakery has the order ready by then. It is not a slot: there is no capacity behind it, and no time is ever full.
- The time picker offers the location's opening periods every 15 minutes: one period, or two for a shop that closes at midday, with nothing offered while it is closed. On today, times already past are not offered.
- The default time is the first one the day offers. It saves the most common click.
- The service is authoritative: an order for a day or a time the location is closed at is refused with the location and the time named, whatever the picker offered.

### The cart line on a phone

Below 700 pixels a line is three rows rather than six columns, and the rows are what somebody reads in order: the photograph, the name and the price; then anything they wanted to say about it; then how many, with the way to remove it at the right edge.

Named areas rather than a narrower version of the same columns, which is what it was and what went wrong: a three rem column held a four rem photograph, so the photograph ran under the product name, and another three rem column held a quantity stepper, whose plus button was clipped by 32 pixels off the right edge. Measured at 390: no overflow on the page and none in the row. Measured at 1280: still one line of six columns, 65 pixels tall.

## Edge cases

| Scenario | Behaviour |
| --- | --- |
| The cart holds a two day lead time cake | Today and tomorrow are disabled, and the picker explains why |
| The cart is emptied while a date is chosen | The date stays, and the constraint relaxes on the next refresh |
| The chosen time is one the location is closed at by the time it is submitted | Submit is refused with the location and time named, and the cart is untouched |
| The location changes after a date was chosen | The date is kept if it is still valid, cleared with a message if it is not |
| A product becomes unavailable while it sits in the cart | The line is flagged on the cart page and blocks checkout until it is removed |
| The session expires | The cart page explains that the basket expired and offers the catalogue |

## Acceptance criteria

### AC1: The badge is always right
- [x] Adding from a card updates the badge without a navigation
- [x] Changing a quantity on the cart page updates the badge and the totals
- [x] Setting a quantity to zero removes the line

### AC2: The calendar tells the truth
- [x] Closed weekdays for the chosen location are not selectable
- [x] Closure dates are not selectable and show their reason
- [x] Dates before the cart's earliest possible day are not selectable

### AC3: Metadata renders
- [x] A closed day is visually distinct from an open one
- [ ] Changing the location refreshes the metadata without rebuilding the picker

### AC4: Time defaults are useful
- [x] Choosing a date prefills the first time of that date
- [x] No time is offered while the location is closed, including at midday for a shop with two periods

### AC5: Opening hours are enforced
- [x] An order for a time the location is closed at is refused with the location and the time named, and nothing is written

### Still open

- Changing a quantity to something other than zero is not asserted against the badge and the totals. Removal is, and adding is, and the case in between is not.
- Changing the location refreshes the metadata without rebuilding the picker: implemented, never asserted.
- CART-06 is browser tier by design and waits on `DatePickerMetadataIT`. The part name is covered browserless, the hover reason is not.
- Pickup times were slots once, with a length and a capacity per location, and a day could be full. They were removed: the time only tells the bakery when to have the order ready.

## Test cases

| Id | Given | When | Then | Tier | Verified by |
| --- | --- | --- | --- | --- | --- |
| CART-01 | An empty cart | Adding a product from a card | The badge shows one | browserless | `CartBrowserlessTest` |
| CART-02 | A cart with two lines | Opening the cart page | Both lines and correct totals are shown | browserless | `CartBrowserlessTest` |
| CART-03 | A cart with two croissants | Setting the quantity to zero | The line disappears and the badge updates | browserless | `CartBrowserlessTest` |
| CART-04 | A cart containing a two day lead time product | Opening the date picker | Today and tomorrow are disabled | browserless | `SlotSelectionBrowserlessTest` |
| CART-05 | A location closed on Sundays | Opening the date picker | Every Sunday is disabled | browserless | `SlotSelectionBrowserlessTest` |
| CART-06 | A holiday closure with a reason | Hovering that day | The reason is shown | testbench | `DatePickerMetadataIT` |
| CART-08 | A date chosen | Opening the time picker | The default is the first time of the day | browserless | `SlotSelectionBrowserlessTest` |
| CART-11 | A shop that closes at midday | Asking for a day's times, and ordering for a time it is closed at | Nothing is offered while it is closed, and the order is refused with the location and time named | browserless | `SlotSelectionBrowserlessTest` |
| CART-10 | A product made unavailable while in the cart | Opening the cart | The line is flagged and checkout is blocked | browserless | `CartBrowserlessTest` |
