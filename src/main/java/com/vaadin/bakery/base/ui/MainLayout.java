package com.vaadin.bakery.base.ui;

import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.base.security.CurrentUser;
import com.vaadin.bakery.base.ui.AppearanceSettings.Theme;
import com.vaadin.bakery.ordering.CartSignals;
import com.vaadin.bakery.people.Role;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.badge.BadgeVariant;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.contextmenu.SubMenu;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.menubar.MenuBarVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.shared.Tooltip;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.RouteConfiguration;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.flow.server.menu.MenuConfiguration;
import com.vaadin.flow.server.menu.MenuEntry;
import com.vaadin.flow.spring.security.AuthenticationContext;
import com.vaadin.flow.signals.Signal;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The shell. Views never name it: it is annotated {@link Layout} and picked up
 * automatically. Cross view state here is held in signals, never in fields read
 * from several places.
 */
@Layout
@AnonymousAllowed
public class MainLayout extends AppLayout {

    private static final Set<String> OPERATIONS = Set.of("orders", "kitchen");
    private static final Set<String> ADMINISTRATION = Set.of("admin");
    /** The route the Shop group is, rather than one of the things inside it. */
    private static final String STOREFRONT = "shop";
    /** A public route that is a bottom bar destination and not a drawer entry. */
    private static final String CART = "cart";

    private final CurrentUser currentUser;
    private final CartSignals cart;
    private final AppearanceSettings appearance;
    private final AuthenticationContext authentication;
    private final Span viewTitle = new Span();
    private final Viewport viewport;

    public MainLayout(CurrentUser currentUser, CartSignals cart, AppearanceSettings appearance,
            AuthenticationContext authentication) {
        this.currentUser = currentUser;
        this.cart = cart;
        this.appearance = appearance;
        this.authentication = authentication;
        // The layout is built while a navigation runs, so the UI it is for is
        // the current one, and the device signals are that UI's.
        this.viewport = Viewport.of(UI.getCurrent());
        setPrimarySection(Section.DRAWER);
        viewTitle.addClassName("view-title");
        var toggle = new DrawerToggle();
        toggle.addClassName("app-drawer-toggle");
        // At the start of the header on every device, a phone included, where
        // an Android user looks for the navigation drawer. The bottom bar holds
        // destinations only, and where it holds every one the drawer has, a
        // visitor's or a baker's, the toggle would open nothing new, so on a
        // phone it goes.
        var barHoldsTheDrawer = destinations().containsAll(drawerPaths());
        toggle.bindVisible(Signal.computed(() -> !(viewport.phone().get() && barHoldsTheDrawer)));
        // The header stays at the top on every device. Only the bottom bar is
        // touch optimised, which is what moves it under the thumb.
        addToNavbar(toggle, headerBrand(), viewTitle, header());
        addToNavbar(true, bottomBar());
        addToDrawer(brand(), navigation());

        // Whatever this person chose last time they were here. The session bean
        // was built before they signed in, so it cannot have asked itself.
        appearance.loadForCurrentUser();

        // Attach scoped setup, the 25.3 way: no onAttach override, and whatever
        // the function returns is released when the layout detaches.
        // The theme and the colour scheme, applied the same way on every route
        // rather than only on the ones inside this shell.
        ThemeBinding.apply(this, appearance);

        // The title in the navbar answers to two things, not one. Binding it to
        // the router state alone leaves it in the language it was first drawn
        // in: the signal does not change when somebody switches language, so
        // the mapped text never runs again and the header stays English over a
        // Spanish page. Reading the locale signal inside the same effect is
        // what makes it depend on both.
        whenAttached(ui -> Signal.effect(this, () -> {
            ui.localeSignal().get();
            // Read here, unconditionally. An effect depends on the signals it
            // read on its last run, and titleFor reads the router state only
            // in its fallback: after a route that has a key of its own the
            // effect stopped depending on navigation, and the header kept the
            // last title it had while the tab moved on.
            var state = ui.routerStateSignal().get();
            var title = titleFor(ui, state);
            viewTitle.setText(title);
            // And the browser tab. The router sets it once from `@PageTitle`,
            // which is a literal, so nothing moves it when the language
            // changes: the tab keeps saying "Opening hours" over a page that
            // now says "Horario". Setting it here is what makes the two agree.
            //
            // Deferred to just before the response, because the router writes
            // the `@PageTitle` literal during the same round trip, after this
            // effect has run: set straight away, ours was overwritten and the
            // tab stayed English over a Spanish page on every navigation.
            if (!title.isBlank()) {
                ui.beforeClientResponse(this, context -> ui.getPage().setTitle(title));
            }
        }));

        // On a phone the drawer covers the page, so a navigation from it closes
        // it. AppLayout does this by itself in overlay mode, from the overlay
        // state the browser reports; this is the same rule stated on the phone
        // signal, so it also holds in a browserless test, which has no browser.
        whenAttached(ui -> Signal.effect(this, () -> {
            ui.routerStateSignal().get();
            if (Signal.untracked(() -> viewport.phone().get())) {
                setDrawerOpened(false);
            }
        }));

        // Back closes the drawer while it covers the page, like any overlay.
        // The client half is loaded on every page of the shell, before the
        // first overlay or detail: it remembers where each entry was pushed
        // from, which is what lets closing a detail go back instead of push.
        BackClosable.drawer(this, () -> viewport.phone().peek() || isOverlay());
        BackClosable.of(UI.getCurrent());
    }

    /**
     * The route's own name, in the reader's language.
     *
     * {@code MenuConfiguration.getPageHeader} answers from `@Menu` and
     * `@PageTitle`, which are English literals: it cannot be translated, and a
     * navbar bound to it stays English over a Spanish page however the binding
     * is written. So the shell resolves the same bundle key the side navigation
     * uses for that route, and falls back to the header when a route has no key
     * of its own, such as a panel opened over the board.
     */
    private String titleFor(UI ui, com.vaadin.flow.router.RouterState state) {
        var location = ui.getInternals().getActiveViewLocation();
        var key = location == null ? null : navigationKey(location.getPath());
        if (key != null) {
            var translated = getTranslation(key);
            if (!translated.isBlank() && !translated.contains(key)) {
                return translated;
            }
        }
        return state.currentView()
                .filter(view -> view instanceof Component)
                .flatMap(view -> MenuConfiguration.getPageHeader((Component) view))
                .orElse("");
    }

    /**
     * The application icon beside its name. The icon is the PWA one, at the
     * size Vaadin already generates from it, and named relatively so it is
     * found under the proxy prefix on v-herd too. It says nothing the name
     * beside it does not, so it is hidden from a screen reader.
     */
    private Component brand() {
        var logo = new Image("icons/icon-96x96.png", "");
        logo.addClassName("brand__logo");
        logo.getElement().setAttribute("aria-hidden", "true");
        var name = Translations.bindText(new Span(), "app.name");
        var brand = new Div(logo, name);
        brand.addClassName("brand");
        return brand;
    }

    /** Read by the tests, and by anything that needs to know which scheme is on. */
    boolean isDark() {
        return appearance.isDark();
    }

    /**
     * Lumo or Aura, chosen at runtime. Both are supported on purpose: Lumo is
     * what the old Bakery looked like and what most people recognise, Aura is
     * the new one, and the fastest way to have an opinion about them is to
     * switch between them on the same screen.
     *
     * Inline on a desktop, an icon with a tooltip. On a phone it is hidden and
     * the same choices are a submenu of the user menu.
     */
    private Component themeSelector() {
        var menu = new MenuBar();
        menu.addThemeVariants(MenuBarVariant.LUMO_TERTIARY_INLINE);
        var item = menu.addItem(new Icon(VaadinIcon.PALETTE));
        Translations.bind(menu, item::setAriaLabel, "app.theme");
        Translations.bind(menu, text -> menu.setTooltipText(item, text), "app.theme");
        themeEntries(menu, item.getSubMenu());
        return menu;
    }

    /**
     * The four themes as checkable entries. The tick follows the setting rather
     * than the click, so the inline menu and the one in the user menu agree
     * whichever of them was used.
     */
    private void themeEntries(Component owner, SubMenu submenu) {
        var entries = new EnumMap<Theme, MenuItem>(Theme.class);
        for (Theme theme : Theme.values()) {
            var entry = submenu.addItem("", event -> appearance.chooseTheme(theme));
            Translations.bind(owner, entry::setText, theme.translationKey());
            entry.setCheckable(true);
            entry.setChecked(appearance.currentTheme() == theme);
            entries.put(theme, entry);
        }
        // One theme at a time: checking one clears the rest. A checkable menu
        // item does not do this for you, so the loop is the difference between
        // a radio group and a set of checkboxes.
        Signal.effect(owner, () -> {
            var chosen = appearance.theme().get();
            entries.forEach((candidate, entry) -> entry.setChecked(candidate == chosen));
        });
    }

    /** Light and dark, as a choice of two, for the user menu on a phone. */
    private void schemeEntries(Component owner, SubMenu submenu) {
        var light = submenu.addItem("", event -> chooseDark(false));
        Translations.bind(owner, light::setText, "app.scheme.light");
        var dark = submenu.addItem("", event -> chooseDark(true));
        Translations.bind(owner, dark::setText, "app.scheme.dark");
        light.setCheckable(true);
        dark.setCheckable(true);
        Signal.effect(owner, () -> {
            var isDark = Boolean.TRUE.equals(appearance.dark().get());
            light.setChecked(!isDark);
            dark.setChecked(isDark);
        });
    }

    private void chooseDark(boolean wanted) {
        if (appearance.isDark() != wanted) {
            appearance.toggleDark();
        }
    }

    private Component header() {
        var themeToggle = new Button(new Icon(VaadinIcon.MOON));
        themeToggle.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE);
        Translations.bind(themeToggle, themeToggle::setAriaLabel, "app.theme.toggle");
        Translations.bind(themeToggle, themeToggle::setTooltipText, "app.theme.toggle");
        themeToggle.addClickListener(event -> appearance.toggleDark());

        var themeSelector = themeSelector();
        var languageSelector = languageSelector();
        // On a phone the header row holds four things and these three would
        // push it past the screen, so they leave the row and live in the user
        // menu instead. Bound to the same signal the user menu's copies are.
        var desktop = Signal.not(viewport.phone());
        themeSelector.bindVisible(desktop);
        themeToggle.bindVisible(desktop);
        languageSelector.bindVisible(desktop);

        // The language is about the person, so it sits with the person; the
        // two appearance controls stay together on its other side.
        var header = new HorizontalLayout(cartBadge(), themeSelector, themeToggle, languageSelector,
                userMenu());
        header.setAlignItems(FlexComponent.Alignment.CENTER);
        header.addClassName("app-header");
        header.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        // No full width: the stylesheet lets the row grow on a desktop and keeps
        // it at its own size on a phone, and an inline width beats both, which
        // squeezed the view title to nothing.
        return header;
    }

    /**
     * The application icon at the start of the header, on a phone only: there
     * the drawer that carries the brand is closed, and the icon is what says
     * whose application this is.
     */
    private Component headerBrand() {
        var logo = new Image("icons/icon-96x96.png", "");
        logo.addClassNames("brand__logo", "app-header__brand");
        logo.getElement().setAttribute("aria-hidden", "true");
        logo.bindVisible(viewport.phone());
        return logo;
    }

    /** The badge reads the same signal the cart page writes, so they agree by construction. */
    /**
     * The number of items in the cart, for the header's cart and the bottom
     * bar's: two components, one signal, so they never disagree.
     */
    private Badge cartCount() {
        // Lumo's `badge primary` has no variant of its own on the component:
        // FILLED is the nearest, and NUMBER_ONLY is what this badge actually
        // is, so the count binds as a number rather than as text.
        var count = new Badge();
        count.addThemeVariants(BadgeVariant.FILLED, BadgeVariant.NUMBER_ONLY, BadgeVariant.SMALL);
        count.bindNumber(cart.itemCount());
        count.bindVisible(Signal.computed(() -> cart.itemCount().get() > 0));
        return count;
    }

    private Component cartBadge() {
        var count = cartCount();

        var link = new com.vaadin.flow.component.html.Anchor("cart", "");
        link.addClassName("cart-badge");
        // Once is enough: where the bottom bar has the cart, on a phone, the
        // header does not show it as well.
        if (destinations().contains(CART)) {
            link.bindVisible(Signal.not(viewport.phone()));
        }
        Translations.bind(link, link::setAriaLabel, "cart.title");
        link.add(new Icon(VaadinIcon.CART), count);
        // An empty cart has nothing to show, so the link is off until there is.
        // Flow removes the href of a disabled anchor, so it cannot be followed.
        link.bindEnabled(Signal.computed(() -> cart.itemCount().get() > 0));
        return link;
    }

    private Component languageSelector() {
        var menu = new MenuBar();
        menu.addThemeVariants(MenuBarVariant.LUMO_TERTIARY_INLINE);
        menu.addClassName("language-menu");
        // The flag of the language in force is the button: it says which one
        // it is, which the globe it replaced did not.
        var current = flag(Locale.ENGLISH);
        var item = menu.addItem(current);
        Translations.bind(menu, item::setAriaLabel, "app.language");
        Translations.bind(menu, text -> menu.setTooltipText(item, text), "app.language");
        languageEntries(menu, item.getSubMenu());
        Translations.onLocale(menu, locale -> current.setSrc(flagPath(locale)));
        return menu;
    }

    /**
     * Each language named in itself, so somebody who cannot read the one in
     * force can still find theirs. Checkable, like the theme menu: a menu that
     * offers choices and says nothing about which one is in force makes the
     * reader work out the answer from the page behind it.
     */
    private void languageEntries(Component owner, SubMenu submenu) {
        var entries = new LinkedHashMap<Locale, MenuItem>();
        entries.put(Locale.ENGLISH, submenu.addItem(languageEntry(Locale.ENGLISH, "English"),
                event -> setLocale(Locale.ENGLISH)));
        entries.put(Locale.of("es"), submenu.addItem(languageEntry(Locale.of("es"), "Español"),
                event -> setLocale(Locale.of("es"))));
        entries.values().forEach(entry -> entry.setCheckable(true));
        // One tick at a time, and it follows the locale rather than the click:
        // the language can also change from somewhere else, and a menu that
        // ticked itself on click would then be lying.
        Translations.onLocale(owner, locale -> entries.forEach((candidate, entry) ->
                entry.setChecked(candidate.getLanguage().equals(locale.getLanguage()))));
    }

    private static Image flag(Locale locale) {
        var flag = new Image(flagPath(locale), "");
        // The name is on the button or next to the flag, so the flag is decoration.
        flag.getElement().setAttribute("aria-hidden", "true");
        flag.addClassName("language-menu__flag");
        return flag;
    }

    /** Relative, so it resolves under the application's base on a prefixed host too. */
    private static String flagPath(Locale locale) {
        return "es".equals(locale.getLanguage()) ? "icons/flags/es.svg" : "icons/flags/gb.svg";
    }

    private static Component languageEntry(Locale locale, String name) {
        var entry = new Span(flag(locale), new Span(name));
        entry.addClassName("language-menu__entry");
        return entry;
    }

    private void setLocale(Locale locale) {
        getUI().ifPresent(ui -> ui.setLocale(locale));
    }

    /**
     * The person, or a way in for somebody who has not signed in. On a phone it
     * also holds theme, dark mode and language, which have no room in the
     * header row there.
     */
    private Component userMenu() {
        var menu = new MenuBar();
        menu.addThemeVariants(MenuBarVariant.LUMO_TERTIARY_INLINE);
        menu.addClassName("user-menu");
        var name = currentUser.get().map(user -> user.getFirstName()).orElse(null);
        if (name == null) {
            // A desktop has room for the words. A phone gets a person icon
            // whose menu holds the appearance choices and the same Log in.
            var login = menu.addItem("");
            Translations.bind(menu, login::setText, "app.login");
            login.addClickListener(event -> navigateToLogin());
            Signal.effect(menu, () -> login.setVisible(!viewport.phone().get()));

            var visitor = menu.addItem(new Icon(VaadinIcon.USER));
            Translations.bind(menu, visitor::setAriaLabel, "app.account");
            Signal.effect(menu, () -> visitor.setVisible(viewport.phone().get()));
            appearanceSubmenus(menu, visitor.getSubMenu(), viewport.phone());
            // An icon and its label, like the three entries above it.
            visitor.getSubMenu().addItem(labelled(menu, VaadinIcon.SIGN_IN, "app.login"),
                    event -> navigateToLogin());
            return menu;
        }
        // The person, not just their name. Avatar draws initials when there is
        // no picture, so a user without one is never a broken image.
        var avatar = new Avatar(currentUser.get().map(user -> user.getFullName()).orElse(name));
        currentUser.get()
                .map(user -> user.getAvatarPath())
                .filter(path -> path != null && !path.isBlank())
                .ifPresent(avatar::setImage);
        avatar.setThemeName("xsmall");

        // A header menu is its icon, here the avatar, at every width: it
        // already says who it is, and its tooltip says it in words.
        avatar.setTooltipEnabled(true);
        var who = new Span(avatar);
        who.addClassName("app-header__user");
        var item = menu.addItem(who);
        Translations.bind(menu, item::setAriaLabel, "app.account");
        appearanceSubmenus(menu, item.getSubMenu(), viewport.phone());
        // Not a navigation to "/logout": Spring Security maps that as a POST, so
        // sending the browser there with a GET answered 403 and left the session
        // open, which is a Log out that logs nobody out. This clears the
        // context, invalidates the session and redirects, which is the whole
        // job.
        item.getSubMenu().addItem(labelled(menu, VaadinIcon.SIGN_OUT, "app.logout"),
                event -> authentication.logout());
        return menu;
    }

    private void navigateToLogin() {
        getUI().ifPresent(ui -> ui.navigate("login"));
    }

    /**
     * Theme, dark mode and language as three submenus, each an icon and its
     * label, shown while the signal holds: on a phone, where the header row has
     * no room for them.
     */
    private void appearanceSubmenus(MenuBar owner, SubMenu parent, Signal<Boolean> shown) {
        var theme = parent.addItem(labelled(owner, VaadinIcon.PALETTE, "app.theme"));
        themeEntries(owner, theme.getSubMenu());
        var scheme = parent.addItem(labelled(owner, VaadinIcon.MOON, "app.scheme"));
        schemeEntries(owner, scheme.getSubMenu());
        var language = parent.addItem(labelled(owner, VaadinIcon.GLOBE, "app.language"));
        languageEntries(owner, language.getSubMenu());
        for (MenuItem item : List.of(theme, scheme, language)) {
            item.addClassName("user-menu__appearance");
            Signal.effect(owner, () -> item.setVisible(shown.get()));
        }
    }

    private static Component labelled(Component owner, VaadinIcon icon, String key) {
        var label = new Span();
        Translations.bind(owner, label::setText, key);
        var entry = new Span(new Icon(icon), label);
        entry.addClassName("user-menu__entry");
        return entry;
    }

    /**
     * The places this person uses most, under the thumb on a phone.
     *
     * Each destination comes from the same route tree as the drawer, with the
     * icon its view declares in {@code @Menu}, so a destination the person may
     * not open is never offered: the tree only holds what they can open. The
     * cart is the one exception, a public route that is deliberately not in the
     * drawer. Everything else is in the drawer, opened from the header.
     *
     * Added with {@code addToNavbar(true, ...)}, the touch optimised slot that
     * the layout moves to the bottom on its own breakpoint. Where the layout
     * keeps it in the top navbar, on a desktop, a narrow mouse driven window or
     * a phone on its side, it is hidden: {@link Viewport#phone()} is that same
     * breakpoint, so the bar shows exactly when it is at the bottom.
     */
    private Component bottomBar() {
        var bar = new HorizontalLayout();
        bar.addClassName("bottom-nav");
        bar.setSpacing(false);
        bar.getElement().setAttribute("role", "navigation");
        Translations.bind(bar, text -> bar.getElement().setAttribute("aria-label", text), "nav.bottom");

        var tree = flatten(MenuConfiguration.getMenuEntriesTree());
        var paths = destinations();
        for (String path : paths) {
            var entry = tree.get(path);
            if (entry != null) {
                bar.add(destination(path, entry.menuClass(), new Icon(entry.icon()), paths));
            } else if (CART.equals(path)) {
                RouteConfiguration.forSessionScope().getRoute(CART).ifPresent(view -> {
                    var link = destination(path, view, new Icon(VaadinIcon.CART), paths);
                    // The count the header shows elsewhere, over the icon here.
                    var count = cartCount();
                    count.addClassName("bottom-nav__count");
                    link.add(count);
                    bar.add(link);
                });
            }
        }

        bar.bindVisible(viewport.phone());
        return bar;
    }

    /** The paths of the bottom bar, by role, in the order of the table in feature 19. */
    private List<String> destinations() {
        var chosen = currentUser.get().map(user -> switch (user.getRole()) {
            case ADMIN -> List.of("orders", "orders/new", "kitchen", "admin/products", "admin/dashboard");
            case BARISTA -> List.of("orders", "orders/new", "admin/dashboard");
            case BAKER -> List.of("orders", "kitchen");
        }).orElse(List.of(STOREFRONT, "hours", CART));
        // Everything the drawer has, after the role's own, when it all fits:
        // then the bar is the whole navigation and the drawer is not needed.
        var everything = new java.util.ArrayList<>(chosen);
        drawerPaths().stream().filter(path -> !everything.contains(path)).forEach(everything::add);
        return everything.size() <= BAR_SLOTS ? everything : chosen;
    }

    /** What the drawer offers this person: the route tree holds only what they may open. */
    private java.util.Set<String> drawerPaths() {
        return flatten(MenuConfiguration.getMenuEntriesTree()).keySet();
    }

    /** Material's limit for a bottom navigation bar, and what fits at 320 pixels with 44 pixel targets. */
    private static final int BAR_SLOTS = 5;

    private RouterLink destination(String path, Class<? extends Component> view, Icon icon,
            List<String> siblings) {
        var link = new RouterLink();
        link.setRoute(view);
        link.add(icon);
        link.addClassName("bottom-nav__item");
        var key = CART.equals(path) ? "nav.item.cart" : navigationKey(path);
        Translations.bind(link, text -> link.getElement().setAttribute("aria-label", text), key);
        Translations.bind(link, text -> Tooltip.forComponent(link).setText(text), key);
        // Current on its own route and on the routes under it, unless another
        // destination is nearer: the counter order is under the board, and
        // standing on it marks the counter order, not both.
        link.setHighlightCondition((candidate, event) -> isCurrent(path, event.getLocation().getPath(), siblings));
        link.setHighlightAction((candidate, current) -> {
            candidate.getElement().setAttribute("highlight", current);
            if (current) {
                candidate.getElement().setAttribute("aria-current", "page");
            } else {
                candidate.getElement().removeAttribute("aria-current");
            }
        });
        return link;
    }

    static boolean isCurrent(String path, String location, List<String> siblings) {
        if (!covers(path, location)) {
            return false;
        }
        return siblings.stream().noneMatch(other -> other.length() > path.length() && covers(other, location));
    }

    private static boolean covers(String path, String location) {
        return location.equals(path) || location.startsWith(path + "/");
    }

    /** Every entry of the route tree by its path, without the leading slash. */
    private static Map<String, MenuEntry> flatten(List<MenuEntry> roots) {
        var all = new LinkedHashMap<String, MenuEntry>();
        var pending = new ArrayDeque<>(roots);
        while (!pending.isEmpty()) {
            var entry = pending.poll();
            all.put(entry.path().startsWith("/") ? entry.path().substring(1) : entry.path(), entry);
            pending.addAll(entry.children());
        }
        return all;
    }

    /**
     * One navigation with three parents, each holding the entries that belong to
     * it. The groups used to be three separate {@code SideNav}s with a label
     * apiece, which reads as three headings rather than as a structure that can
     * be collapsed.
     *
     * The Shop parent carries the storefront's own path: the group and the
     * storefront are the same thing, and a child repeating its parent's name is
     * the only thing that arrangement adds. The other two parents are labels,
     * because neither operations nor administration has a landing page.
     */
    private Component navigation() {
        var nav = new SideNav();

        var shop = new SideNavItem("");
        Translations.bind(shop, shop::setLabel, "nav.group.shop");
        var operations = new SideNavItem("");
        Translations.bind(operations, operations::setLabel, "nav.group.operations");
        // Every parent carries an icon, because the Shop parent takes its own
        // from the storefront entry and a group without one starts its label in
        // the icon column, leaving the three parents out of line with each other.
        operations.setPrefixComponent(new Icon(VaadinIcon.TASKS));
        var administration = new SideNavItem("");
        Translations.bind(administration, administration::setLabel, "nav.group.administration");
        administration.setPrefixComponent(new Icon(VaadinIcon.COG));

        // The route tree, from 25.4: a root entry with the entries nested under
        // it. The storefront is a root whose child, the opening hours, says so
        // with `@Menu(parent = StorefrontView.class)`,
        // so the Shop group is built from the tree and not from a guess. The
        // other two groups are labels with no view behind them, which `parent`
        // cannot name, so their roots are still placed by the first segment of
        // the route. That gap is a row in specs/FEEDBACK-25.4.md.
        for (MenuEntry root : MenuConfiguration.getMenuEntriesTree()) {
            if (STOREFRONT.equals(head(root.path()))) {
                shop.setPath(root.path());
                // A product page is a route under the storefront, so the parent
                // stays current while one is open.
                shop.setMatchNested(true);
                if (root.icon() != null) {
                    shop.setPrefixComponent(new Icon(root.icon()));
                }
                root.children().forEach(child -> addFlat(shop, child));
                continue;
            }
            addFlat(groupFor(root.path(), shop, operations, administration), root);
        }

        for (SideNavItem group : List.of(shop, operations, administration)) {
            // A group nobody has access to is not an empty group, it is absent.
            if (group.getItems().isEmpty() && group.getPath() == null) {
                continue;
            }
            nav.addItem(group);
        }

        // One group opens on a cold load: the one this person works in. A baker
        // and a barista live in Operations, an administrator in Administration,
        // and somebody who has not signed in gets a closed drawer, because
        // every group they can see is one item deep anyway. Whatever route they
        // are on opens its own group as well, which the side nav does by itself
        // without being told.
        currentUser.get()
                .map(user -> user.getRole() == Role.ADMIN ? administration : operations)
                .filter(group -> group.getParent().isPresent())
                .ifPresent(group -> group.setExpanded(true));
        return nav;
    }

    /**
     * An entry and everything nested under it, side by side in one group. The
     * groups are one level deep on purpose, so a route the tree nests under
     * another, the counter order under the order board for instance, sits next
     * to it rather than inside it.
     */
    private void addFlat(SideNavItem group, MenuEntry entry) {
        var item = new SideNavItem(entry.title(), entry.path());
        Translations.bind(item, item::setLabel, navigationKey(entry.path()));
        if (entry.icon() != null) {
            item.setPrefixComponent(new Icon(entry.icon()));
        }
        group.addItem(item);
        entry.children().forEach(child -> addFlat(group, child));
    }

    /**
     * The route decides the key, so a navigation entry is translated like every
     * other visible string instead of carrying the English written in its
     * annotation.
     */
    private static String navigationKey(String path) {
        var route = path.startsWith("/") ? path.substring(1) : path;
        return "nav.item." + route.replace('/', '.');
    }

    /** The first segment of a route, which is what decides its group. */
    private static String head(String path) {
        var route = path.startsWith("/") ? path.substring(1) : path;
        return route.contains("/") ? route.substring(0, route.indexOf('/')) : route;
    }

    private SideNavItem groupFor(String path, SideNavItem shop, SideNavItem operations,
            SideNavItem administration) {
        var first = head(path);
        if (ADMINISTRATION.contains(first)) {
            return administration;
        }
        if (OPERATIONS.contains(first)) {
            return operations;
        }
        return shop;
    }

}
