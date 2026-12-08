package com.vaadin.bakery.base.ui;

import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsInvokers;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import java.io.Serializable;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The connection indicator in the reader's language, and the layer that blocks
 * the page while the connection is lost.
 *
 * Flow's client shows a connection indicator with three texts, online, offline
 * and reconnecting, in English. They are public properties of
 * {@code window.Vaadin.connectionIndicator}; this sets all three from the
 * bundles when a UI starts and again whenever its language changes.
 * {@code ReconnectDialogConfiguration} would set two of them from Java, but its
 * texts are deprecated on the client and it has nothing for the online one,
 * which is a row in {@code FEEDBACK-25.4.md}.
 *
 * It also loads {@code META-INF/resources/scripts/connection-scrim.js}, the
 * client half that shows a modal layer over the page while the connection is
 * lost or reconnecting, using the same texts.
 *
 * Every UI gets it, through a UI init listener rather than the shell: the
 * kitchen, the counter order screen and the login page are routes outside the
 * shell, and an order can be lost from any of them.
 */
@Component
public class ConnectionIndicatorBinding implements VaadinServiceInitListener {

    /** The client half, served from {@code META-INF/resources}. */
    static final String SCRIPT = "context://scripts/connection-scrim.js";

    static final String ONLINE = "connection.online";
    static final String OFFLINE = "connection.offline";
    static final String RECONNECTING = "connection.reconnecting";

    /** The three texts last sent to a browser. */
    public record Texts(String online, String offline, String reconnecting) implements Serializable {
    }

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.getSource().addUIInitListener(init -> install(init.getUI()));
    }

    /** Loads the client half and keeps the texts in the UI's language. Once per UI. */
    public static void install(UI ui) {
        if (ComponentUtil.getData(ui, ConnectionIndicatorBinding.class) != null) {
            return;
        }
        ComponentUtil.setData(ui, ConnectionIndicatorBinding.class, new ConnectionIndicatorBinding());
        ui.getPage().addJavaScript(SCRIPT);
        Translations.onLocale(ui, locale -> send(ui, locale));
    }

    /** What the browser of this UI was last told, for the tests. */
    public static Optional<Texts> texts(UI ui) {
        return Optional.ofNullable(ComponentUtil.getData(ui, Texts.class));
    }

    private static void send(UI ui, Locale locale) {
        var texts = new Texts(ui.getTranslation(locale, ONLINE), ui.getTranslation(locale, OFFLINE),
                ui.getTranslation(locale, RECONNECTING));
        ComponentUtil.setData(ui, Texts.class, texts);
        ui.getPage().executeJs(ClientJs.class).texts(texts.online(), texts.offline(), texts.reconnecting());
    }

    /**
     * The call into the client. Declared rather than sent as a string, so the
     * page needs no {@code unsafe-eval} under the content security policy. The
     * indicator is created by Flow's bootstrap before the first response, so
     * it is there; the guard only keeps a page without it from throwing.
     */
    @JsDefinition
    public interface ClientJs extends JsInvokers {

        @JsExpression("window.Vaadin.connectionIndicator && Object.assign(window.Vaadin.connectionIndicator,"
                + " {onlineText: $0, offlineText: $1, reconnectingText: $2})")
        void texts(String online, String offline, String reconnecting);
    }
}
