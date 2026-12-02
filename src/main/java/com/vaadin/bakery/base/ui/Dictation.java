package com.vaadin.bakery.base.ui;

import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.flow.component.HasValue;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.shared.Tooltip;
import java.util.Map;
import org.vaadin.webspeech.RecognitionEngine;
import org.vaadin.webspeech.RecognitionErrorCode;
import org.vaadin.webspeech.RecognitionOptions;
import org.vaadin.webspeech.SpeechRecognition;
import org.vaadin.webspeech.SpeechSupport;
import org.vaadin.webspeech.TriggerMode;
import org.vaadin.webspeech.ui.DictationButton;

/**
 * A microphone beside a text field: tap to speak, tap again to stop, and what
 * was heard is added to what is already there.
 *
 * Built on WebSpeech for Vaadin 3.0.0, `org.parttio:web-speech`, which until
 * 2.x was Voice Engine under other coordinates, another package and a
 * different API. Nothing written for Voice Engine applies.
 *
 * The browser does the recognition. On device recognition is asked for, and
 * where the browser has no local model the audio goes to its vendor's service,
 * which is what the browser's own microphone prompt already says. Where the
 * browser has no speech recognition at all the button is hidden, so nobody is
 * offered a control that cannot work.
 */
public final class Dictation {

    /**
     * The add on's tooltips are English literals it sets itself on every state
     * change, with no setter, so they are translated on the way in. A text not
     * in this map passes through unchanged. Reported upstream as
     * https://github.com/parttio/web-speech/issues/4, and recorded in
     * specs/FEEDBACK-PLATFORM.md.
     */
    private static final Map<String, String> TOOLTIPS = Map.of(
            "Speech recognition is not supported by this browser", "dictation.unsupported",
            "Stop listening, Escape to cancel", "dictation.listening",
            "Dictate text using your microphone", "dictation.idle");

    private Dictation() {
    }

    public static DictationButton forField(HasValue<?, String> field) {
        var button = new TranslatedDictationButton(field, RecognitionOptions.builder()
                .engine(RecognitionEngine.PREFER_ON_DEVICE)
                .build());
        button.setTriggerMode(TriggerMode.TOGGLE);
        // Continuous: without it the browser ends recognition at the first
        // pause, which on a phone call is after a few words. The barista ends
        // it, with the same button.
        button.setContinuous(true);
        // The barista often types the name and speaks the items, so what is
        // heard is added rather than written over what was typed.
        button.setAppend(true);
        button.setIconOnly(true);
        button.addClassName("dictation");
        Translations.onLocale(button, locale -> {
            button.setLang(locale);
            button.setTexts(button.getTranslation(locale, "dictation.start"),
                    button.getTranslation(locale, "dictation.stop"));
            button.setAriaLabel(button.getTranslation(locale, "dictation.start"));
        });
        button.getRecognition().addErrorListener(error -> {
            // Escape cancels on purpose, and that is not an error to report.
            if (error.code() == RecognitionErrorCode.ABORTED) {
                return;
            }
            Notification.show(button.getTranslation("dictation.error." + errorKey(error.code())))
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        });
        // Hidden until the browser has said it can, and for good if it cannot.
        button.setVisible(SpeechRecognition.getSupport() == SpeechSupport.SUPPORTED);
        button.whenAttached(ui -> {
            SpeechRecognition.whenSupportKnown(ui,
                    support -> button.setVisible(support == SpeechSupport.SUPPORTED));
            return () -> {
            };
        });
        return button;
    }

    /** The two errors a person can do something about get their own sentence. */
    private static String errorKey(RecognitionErrorCode code) {
        return switch (code) {
            case NOT_ALLOWED, SERVICE_NOT_ALLOWED -> "notAllowed";
            case NO_SPEECH -> "noSpeech";
            default -> "other";
        };
    }

    private static final class TranslatedDictationButton extends DictationButton {

        TranslatedDictationButton(HasValue<?, String> target, RecognitionOptions options) {
            super(target, options);
        }

        @Override
        public Tooltip setTooltipText(String text) {
            var key = text == null ? null : TOOLTIPS.get(text);
            return super.setTooltipText(key == null ? text : getTranslation(key));
        }
    }
}
