package com.vaadin.bakery.assistant.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.UI;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.vaadin.webspeech.SimulatedSpeech;
import org.vaadin.webspeech.SpeechSupport;
import org.vaadin.webspeech.ui.DictationButton;

/**
 * Dictation on the counter order, through the add on's own simulator: no
 * microphone, no browser and no network, which is what hard rule 8 asks of the
 * default build. The internal note is the field asserted on, because it is on
 * the screen with or without the assistant.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class DictationBrowserlessTest extends SpringBrowserlessTest {

    @BeforeEach
    void signIn() {
        TestLogin.asBarista();
    }

    private DictationButton dictationOf(PhoneOrderView view) {
        return (DictationButton) view.internalNoteField().getSuffixComponent();
    }

    /** ADOPT-14. What is heard is added to what was typed. */
    @Test
    void aFinalResultIsAppendedToTheNote() {
        var view = navigate(PhoneOrderView.class);
        SimulatedSpeech.setSupport(UI.getCurrent(), SpeechSupport.SUPPORTED, SpeechSupport.SUPPORTED);
        var note = view.internalNoteField();
        note.setValue("Marta:");
        var recognition = dictationOf(view).getRecognition();

        SimulatedSpeech.start(recognition);
        SimulatedSpeech.finalResult(recognition, "two croissants for Friday");
        SimulatedSpeech.end(recognition);

        assertTrue(note.getValue().startsWith("Marta:"), "what was typed stays: " + note.getValue());
        assertTrue(note.getValue().contains("two croissants for Friday"), "and what was heard is added: "
                + note.getValue());
    }

    /** ADOPT-15. No speech recognition, no button. */
    @Test
    void anUnsupportedBrowserGetsNoButton() {
        var view = navigate(PhoneOrderView.class);
        SimulatedSpeech.setSupport(UI.getCurrent(), SpeechSupport.SUPPORTED, SpeechSupport.UNSUPPORTED);

        assertFalse(dictationOf(view).isVisible(), "the microphone is hidden");
    }

    /** ADOPT-16. In Spanish, the button speaks Spanish and listens for it. */
    @Test
    void inSpanishTheButtonAndTheRecognitionAreSpanish() {
        UI.getCurrent().setLocale(new Locale("es"));
        var view = navigate(PhoneOrderView.class);
        SimulatedSpeech.setSupport(UI.getCurrent(), SpeechSupport.SUPPORTED, SpeechSupport.SUPPORTED);
        var button = dictationOf(view);

        assertTrue(button.isVisible(), "shown where recognition works");
        assertEquals("Dictar", button.getAriaLabel().orElse(""));
        assertEquals("Dictar con el micrófono", button.getTooltip().getText(),
                "the add on's own English tooltip is translated");
        assertEquals(new Locale("es"), button.getRecognition().getOptions().lang());
    }
}
