package com.vaadin.bakery.assistant;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.HasValue;
import com.vaadin.flow.component.ai.common.ConfidenceLevel;
import com.vaadin.flow.component.ai.common.SourceExtract;
import com.vaadin.flow.component.ai.common.ValueSource;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * Where a value our own tools wrote came from, in the controller's own shape.
 *
 * {@code fill_form} takes a source beside every value and the controller keeps
 * it on the field, which is what the marker popover shows. A value written by
 * {@code add_order_line} or {@code propose_pickup_slot} never passes through
 * {@code fill_form}, and the controller has no public way to be told a source
 * for a field it did not write, so these tools take the same two things as
 * arguments and keep them on the field here. The popover reads the
 * controller's first and this second. See FEEDBACK-25.4.md.
 */
public final class ToolSources {

    /** The JSON schema fragment both tools add to their parameters. */
    public static final String SCHEMA = """
            "source": { "type": "string", "description": "The exact words you read this from, copied from the message or the note." },
                "confidence": { "type": "string", "enum": ["HIGH", "MEDIUM", "LOW"], "description": "How sure you are of what you read." }""";

    private static final String KEY = ToolSources.class.getName();

    private ToolSources() {
    }

    /**
     * Keeps the source the model reported in these arguments on every given
     * field. Nothing is kept when it reported neither words nor a confidence,
     * and a confidence that is not one of the three is left out rather than
     * refusing the line over it: the value matters more than the note on it.
     */
    public static void record(JsonNode arguments, List<? extends HasValue<?, ?>> fields) {
        var words = arguments.path("source").asString("").trim();
        var confidence = confidence(arguments.path("confidence").asString(""));
        var source = words.isEmpty() && confidence == null ? null
                : new ValueSource(confidence, words.isEmpty() ? List.of() : List.of(new SourceExtract(words, null)));
        fields.forEach(field -> ComponentUtil.setData((Component) field, KEY, source));
    }

    public static Optional<ValueSource> of(HasValue<?, ?> field) {
        return field instanceof Component component
                ? Optional.ofNullable((ValueSource) ComponentUtil.getData(component, KEY))
                : Optional.empty();
    }

    private static ConfidenceLevel confidence(String raw) {
        try {
            return raw.isBlank() ? null : ConfidenceLevel.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
