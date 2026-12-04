# Feature 06: Staff order board

## Overview

The screen the counter lives on. It replaces the old `StorefrontView`, and it is where an order is found, read, changed and taken. Everything a member of staff does to a single order happens without leaving the list, because losing the list is losing the queue.

Covers B1, B6, B9, A9, A10, K4.

## Behaviour

### The list, route `/orders`

- Orders, filtered to today and later by default, ordered by pickup date and time.
- Grouped by relative date, with the group heading staying put while its group scrolls: Recent, Yesterday, Today, Tomorrow, This week, Upcoming.
- A search field matches reference, customer name, phone and email. A toggle brings back the past.
- Selecting several orders allows confirming or cancelling them together. A bulk action asks first, then says how many it changed and names every order it refused, with the reason for each.
- The select all box, the per row boxes and every sorter carry a name a screen reader can read.
- On a narrow screen the table becomes a list of cards, because a table with seven columns on a phone is unreadable.

### Which columns are shown

- The columns are reference, customer, slot, state, items summary, channel and total.
- Reference, customer, slot and state are shown to begin with. Items summary, channel and total are not.
- A column menu lists **every** column, each showing whether it is currently on, and turning one on or off changes the table straight away. Nothing about a column is discoverable only by guessing: the menu is the full inventory.
- A column that is off costs nothing. The application never works out the contents of a cell nobody can see, and never asks the database for it. The items summary column is expensive on purpose so that this can be proved rather than claimed.

### Reading an order without leaving the list

Expanding a row opens a band underneath it. This is the quick answer, for the question "what is in this one", asked while keeping an eye on the rest of the queue.

- The band never sits flush against the left edge with the rest of the row empty. Its boxes share the whole width of the row, as many to a line as fit at their minimum width, so an order of two lines has four wide boxes rather than four narrow ones and an empty half.
- The items are the point, so they are the largest thing in the band: each one a tile carrying its quantity as the prominent figure, the product beneath it, and any comment on that line beneath that. Somebody glancing at the band should read the quantities before they read anything else.
- The tiles reflow according to **how wide the table is, not how wide the window is**. Narrowing the table changes how many tiles sit on a row even though the browser window never changed.
- Allergens follow as one line of chips, and the last two things that happened to the order follow as a short timeline.
- Expanding a row leaves the selection exactly as it was, and selecting a row does not expand it. A baker can read one order while a different one is selected for a bulk action.

### Opening an order

Opening an order lays a panel over the right of the list, on a background a shade off the page so it reads as a sheet on top of the queue. The list keeps its full width underneath, stays on screen and keeps its place.

- The address carries the order's reference while the panel is open, so the order can be linked to and the link shared. Following such a link arrives at the list with that order already open, not at a bare page.
- Closing the panel returns to the plain list. Pressing Escape, clicking outside the panel, and the panel's own close control all do it.
- The panel carries the whole order: who it is for, the slot, the lines, the history, the internal note and the conversation with the customer from feature 09.
- The state actions are the ones this order can actually move to, for this role, right now. Not a list of choices that will be refused. Every action taken writes an entry in the history naming who did it.

### Changing what was ordered

The lines of an order are edited in that same panel, and the shape of the editor is the same whether the order already existed or is being taken now.

- One row per line: which product, how many, what that line costs, a comment, and a way to remove it.
- An empty row waits at the end at all times, so adding a product is a matter of typing into it rather than first asking for a row. Filling it produces a new empty one behind it.
- Until a row has a product, its quantity, comment and remove control do nothing, because they have nothing to act on.
- Any quantity the catalogue allows is allowed here. Setting a quantity to zero removes the line, because that is what everybody tries first.
- A total sits below the lines and follows them as they change, before anything is saved.
- Saving writes the order and the list behind the panel reflects it at once. Abandoning the panel with unsaved changes asks first.

### Taking a new order

An order reaches the bakery two ways, and one of them has three doors. The application has to be able to record all of them. Until now it could record only the customer's own checkout, while the seeded data contains hundreds of orders that no part of the application was able to produce.

- **The customer's own basket and checkout.** Unchanged, recorded as an online order.
- **A member of staff taking it.** Two screens, and how the order arrived is a field on both rather than a property of which screen was used: `PHONE`, `EMAIL` or `COUNTER`. The board offers to take one by hand, in the same panel, empty, with the same line editor. The counter order screen takes it from what the customer said or from a photograph of a scribbled note, worked out by the assistant.
- Both staff screens use the same line editor. Somebody who has learned one has learned the other, which is the whole reason for not building two.

### The panel's width

The detail panel is a fixed 32rem, always an overlay over the master (`setForceOverlay`), with the master expanded to the full width underneath. Not a share of the window: the panel holds one order and a column that grows with the monitor holds the same order in a wider column, which is how a form of five fields ends up with a hundred millimetres of nothing down its right side. What the extra width is worth goes to the list, which has seven columns.

## Edge cases

| Scenario | Behaviour |
| --- | --- |
| A bulk cancel includes an already picked up order | It is skipped and named in the result |
| Two staff members change the same order | The second save is refused and offers to reload rather than overwrite |
| An order is cancelled elsewhere while its panel is open | The panel shows the new state and the actions that no longer apply stop being offered |
| The search finds nothing | An empty state naming what was searched for, and a way to clear it |
| A baker opens the board | Reads everything, changes only the states their role allows |
| The panel is open and the table is now narrow | The tiles in an expanded row reflow to the narrower table, without the window having changed |
| A new order is saved with no lines | Refused, saying so, rather than writing an empty order |
| A product is removed from the catalogue while a line for it is being edited | The line says so and the order cannot be saved until it is resolved |
| Every column is turned off | Refused: the last remaining column cannot be turned off, so the table can never become unreadable |

## Acceptance criteria

### AC1: The list reads well
- [ ] Orders are grouped by relative date and the group heading stays visible while its group scrolls
- [x] The default filter shows today and later, and the toggle reveals the past
- [x] Search matches reference, name, phone and email

### AC2: Columns the reader controls, and hidden ones cost nothing
- [x] The column menu lists every column, each showing whether it is on
- [x] Turning a column on or off changes the table immediately
- [x] Turning off the expensive column does not increase the number of database queries on the next fetch, and its contents are never worked out
- [x] The last visible column cannot be turned off

### AC3: Details and selection are independent
- [x] Expanding a row does not change the selection
- [x] Selecting a row does not open its details

### AC4: The details band reads well
- [x] The band's boxes fill the width of the row rather than gathering on the left
- [x] Each item appears as a tile whose quantity is its most prominent element
- [x] Narrowing the table reflows the tiles, with the browser window unchanged
- [x] Allergens and the last two history entries are both present

### AC5: Opening an order keeps the list
- [x] Opening an order leaves the list on screen and in place
- [x] The address carries the reference, and following that address later arrives with the order open
- [x] Escape, clicking outside, and the close control each return to the plain list

### AC6: Lines can be composed freely
- [x] A product can be added in any quantity the catalogue allows
- [x] An empty row is always available at the end without asking for one
- [x] Setting a quantity to zero removes the line
- [x] The total follows the lines before anything is saved
- [x] Leaving with unsaved changes asks first

### AC7: Every channel can be recorded
- [x] An order taken at the board is recorded as a counter order
- [ ] An order taken on the assistant screen is recorded with the channel chosen on it, `PHONE` by default
- [x] An order placed by a customer is recorded as an online order
- [x] The counter and the telephone present the same line editor

### AC8: Accessibility
- [x] The select all box, the row boxes and every sorter are named
- [x] Reference, customer, pickup, state and total sort from their headers, both ways, with pickup order breaking ties

### AC10: A pickup can be moved
- [x] The staff who take orders move an order's location, day and time from its panel, with the checkout's picker, until it is ready
- [x] The customer moves it from the tracking page while it is new, the same rule as cancelling
- [x] A move is checked like a new order: open that day and time, far enough ahead for its products, every product baked that weekday
- [x] The history says from where and when to where and when, and the kitchen hears of it

### AC11: Every change is in the history, with who made it
- [x] The customer changes the items of a new order from the tracking page, in the counter's line editor, and not once it is confirmed
- [x] A product added to an order, by anybody, is held to its notice and its weekdays against the pickup day; one already on it is not
- [x] State, items, pickup, who took it in the kitchen and the internal note each write a history entry, named for the staff member, or for the customer when it was them
- [x] The tracking page says which entries were the customer's and which the bakery's, and leaves out the kitchen and the internal note
- [x] Select all selects every order the filter matches, and a bulk action over more than 25 of them says how many before it runs
- [ ] The column menu, the order panel and the line editor are reachable and operable from the keyboard

### AC9: Bulk actions are honest
- [x] A bulk action reports how many succeeded and names every refusal with a reason
- [x] Every state change appends a history entry naming the actor

### Still open

- The board does not become cards on a narrow screen. The behaviour section asks for it, BOARD-08 names `ResponsiveBoardBrowserlessTest` for it, and the board is a `Grid` at every width: there is no card renderer to switch to. The test stays named and unwritten, because a test written against the grid would pass and prove nothing.

- AC1 is the weakest covered part of this epic. The board is tested for sorting, for search by name and by reference, and nothing yet asserts the date grouping, the sticky group heading, the today and later default with its toggle to the past, or search by phone and by email.
- Selecting a row not opening its details is untested. The other direction, expanding not changing the selection, is.
- The band's allergens and its last two history entries are not asserted. The tiles and their quantities are.
- The band's centring and its reflow are now measured by `OrderDetailsBandIT`, which is the only place they can be: the tiles answer to the width of the table through a container query, and the table can narrow while the browser window never moves. The order panel opened over the board from the 25.4 migration on, so the test narrows the grid itself.
- An order placed by a customer being recorded as an online order is not asserted anywhere. The counter and the telephone both are, which makes this the only channel taken on trust.
- Keyboard operability of the column menu, the panel and the editor is unproven. Browserless cannot press Tab, so this needs either a browser test or removing the claim.
- Escape does not close the order panel when it was opened with a click on the edit column. Known, not worked around, kept to be tested again on every new version. The layout moves focus to the first tabbable element of the panel, which is the overflow button of the breadcrumbs while they still measure zero pixels; a moment later the breadcrumbs fit and hide that button with focus in it, focus falls to `body`, the board behind is `inert`, and `detail-escape-press` never fires. The click outside and the Close button still close it. The catalogue product panel, which does not start with breadcrumbs, closes with Escape; the counter order assistant was not tried, and the kitchen summary listens for no Escape at all. To test it: open `/orders`, click the pencil of any row, press Escape; it is fixed when the panel closes. Reported as https://github.com/vaadin/web-components/issues/13577, same on 25.3.7.

## Changed by the second polish pass

The board's shape moved in `16-polish-02.md`, which is where the reasons are. What is different here: the toolbar answers to the board's own width and puts its filters on a row of their own when the board is narrow; the row's edit control is a bare icon under both themes rather than a Lumo variant Aura does not know; the details band's allergen chips are the platform's `Badge`; the internal note has the vertical rhythm of the blocks around it; Confirmed and Cancelled are told apart by hue and by a line through the cancelled word; and a line's comment waits for the row to have focus unless somebody has written one.

## Test cases

| Id | Given | When | Then | Tier | Verified by |
| --- | --- | --- | --- | --- | --- |
| BOARD-01 | The seeded orders | Opening the board as a barista | Today's orders are visible and grouped | browserless | `OrderBoardBrowserlessTest` |
| BOARD-02 | The board | Searching for a customer's phone | Only their orders remain | browserless | `OrderBoardBrowserlessTest` |
| BOARD-03 | The expensive column visible, a query counter running | Turning the column off and fetching the next page | The query count does not grow and the cell contents are never worked out | browserless | `HiddenColumnCostBrowserlessTest` |
| BOARD-04 | A selected row | Expanding a different row | The selection is unchanged | browserless | `OrderBoardBrowserlessTest` |
| BOARD-05 | The grid | Reading the accessible names | Select all, row select and sorters are named | browserless | `GridI18nBrowserlessTest` |
| BOARD-06 | Three selected orders, one already picked up | Bulk cancelling | Two cancelled, one named as refused | browserless | `BulkActionsBrowserlessTest` |
| BOARD-07 | An order open in two sessions | Saving in both | The second is refused with a reload offer | browserless | `ConcurrentEditBrowserlessTest` |
| BOARD-08 | A narrow viewport | Opening the board | Cards render instead of a table | browserless | `ResponsiveBoardBrowserlessTest` |
| BOARD-10 | The board, filtered to what is not past | Clicking select all | Every listed order is selected, not just the loaded page | browserless | `BoardToolbarBrowserlessTest` |
| BOARD-09 | An order panel | Confirming the order | The history gains an entry naming the barista | browserless | `OrderDetailBrowserlessTest` |
| BOARD-10 | The column menu | Opening it | Every column is listed with its current state, and toggling one changes the table | browserless | `ColumnVisibilityBrowserlessTest` |
| BOARD-11 | A table showing one column | Turning that column off | Refused, the table keeps a column | browserless | `ColumnVisibilityBrowserlessTest` |
| BOARD-12 | An expanded row | Reading the band | One tile per line, each carrying its quantity, plus allergens and the last two history entries | browserless | `OrderBoardBrowserlessTest` |
| BOARD-13 | An expanded row in a wide table | Narrowing the table to under half its width | The tiles reflow, with the browser window unchanged | testbench | `OrderDetailsBandIT` |
| BOARD-14 | The list | Opening an order | The list is still on screen and the address carries the reference | browserless | `OrderPanelBrowserlessTest` |
| BOARD-15 | An address naming an order | Following it directly | The list is shown with that order already open | browserless | `OrderPanelBrowserlessTest` |
| BOARD-16 | An open order panel | Pressing Escape | The panel closes and the address returns to the list | browserless | `OrderPanelBrowserlessTest` |
| BOARD-17 | An order being edited | Adding a product with a quantity of four | The line and the total both show it before saving | browserless | `OrderEditorBrowserlessTest` |
| BOARD-18 | An order line | Setting its quantity to zero | The line is removed and the total follows | browserless | `OrderEditorBrowserlessTest` |
| BOARD-19 | An edited order with unsaved changes | Closing the panel | It asks before discarding | browserless | `OrderEditorBrowserlessTest` |
| BOARD-20 | The board | Taking a new order and saving it | It is recorded as a counter order and appears in the list | browserless | `OrderCreationBrowserlessTest` |
| BOARD-21 | The assistant screen with lines worked out from pasted text | Saving with the channel left at its default, and again with it set to email | The first is recorded as a phone order and the second as an email order | browserless | `OrderCreationBrowserlessTest` |
| BOARD-22 | A new order with no lines | Saving | Refused, saying why, and nothing is written | browserless | `OrderCreationBrowserlessTest` |
| BOARD-23 | A baker | Trying to hand an order over or cancel one | Refused, and the order does not move | unit | `OrderServiceTest` |
| BOARD-24 | A barista and an order the kitchen left behind | Moving it on themselves | Allowed, so the counter can unstick it | unit | `OrderServiceTest` |
| BOARD-25 | The board | Sorting by the customer column, each way | The rows come back in that order | browserless | `OrderBoardBrowserlessTest` |
| BOARD-26 | A confirmed order | The staff moving its pickup | The new day and time are the order's, and the history names both | browserless | `RescheduleBrowserlessTest` |
| BOARD-27 | A ready order, and a move to a time the shop is closed at | Moving it | Both refused | browserless | `RescheduleBrowserlessTest` |
| BOARD-28 | A new order, then the same order confirmed | The customer moving it | Moved while new, refused once confirmed | browserless | `RescheduleBrowserlessTest` |
| BOARD-29 | The tracking page of a new order, then of a confirmed one | Looking for the move | Offered, then not | browserless | `RescheduleBrowserlessTest` |
| BOARD-30 | A new order, then the same order confirmed | The customer changing its items | Changed while new, as the customer's in the history; refused once confirmed | browserless | `RescheduleBrowserlessTest` |
| BOARD-31 | An order two days out | Adding a product that needs three days' notice | Refused, naming the product | browserless | `RescheduleBrowserlessTest` |
| BOARD-32 | An order | Taking it in the kitchen and changing its note twice to the same text | One entry each, with who; the same note again is no entry | browserless | `RescheduleBrowserlessTest` |
| BOARD-33 | A new order taken in the kitchen and with a note | Opening its tracking page | The item change is offered, entries say "by you", and the kitchen and note entries are not there | browserless | `RescheduleBrowserlessTest` |
| BOARD-34 | An order | Saving its lines unchanged, then changed | The first leaves the version alone, so the second is not refused as a concurrent edit | browserless | `RescheduleBrowserlessTest` |

BOARD-13 is the only case here that a browser has to answer. Everything else is about what the application does, which is settled without one. The reflow is about what the layout does at a given table width, and no component API can be asked that question.
