package com.vaadin.bakery.assistant;

import com.vaadin.flow.component.ai.orchestrator.AiController;
import com.vaadin.flow.component.ai.orchestrator.RequestListener;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import java.util.List;
import java.util.stream.Stream;

/**
 * Putting an application's own tools next to a platform controller.
 *
 * Two things in the orchestrator make this necessary. The tools a provider
 * actually receives as {@code explicitTools()} come from
 * {@code controller.getTools()} and from nowhere else: {@code withTools(...)}
 * fills a separate, opaque {@code Object[]} meant for a provider that knows how
 * to read annotated objects, so an application that implements {@code
 * LlmProvider} itself, as the mock here does, never sees them. And
 * {@code withController} takes one controller, so a surface cannot have both a
 * {@code FormAiController} and a tool of its own.
 *
 * Delegating is the whole of the workaround, and it is small enough to keep.
 * Recorded in {@code specs/FEEDBACK-25.3.md}.
 */
public record Controllers(AiController delegate, List<AiController> watchers, List<LlmProvider.ToolSpec> extra)
        implements AiController {

    public static Controllers of(AiController delegate, LlmProvider.ToolSpec... extra) {
        return new Controllers(delegate, List.of(), List.of(extra));
    }

    /**
     * The same, plus controllers that take part in every turn without handing
     * the model a single tool.
     *
     * A {@code FormAiController} marks the fields a turn changed and shimmers
     * them while it runs, and it does that from the request and response
     * events alone, whoever wrote the field. One over the fields only our tools
     * write gives them the same marker as the rest of the form, and leaving
     * its tools out is what keeps {@code fill_form} away from them. A null
     * watcher is skipped, for the same reason a null delegate is.
     */
    public Controllers watching(AiController... more) {
        var all = new java.util.ArrayList<>(watchers);
        Stream.of(more).filter(java.util.Objects::nonNull).forEach(all::add);
        return new Controllers(delegate, List.copyOf(all), extra);
    }

    /**
     * A null delegate is a real case and not a defect: the form controller is a
     * commercial component and is not built on a machine with no key, and the
     * tools of our own still work without it.
     */
    @Override
    public List<LlmProvider.ToolSpec> getTools() {
        return delegate == null ? extra
                : Stream.concat(delegate.getTools().stream(), extra.stream()).toList();
    }

    @Override
    public void onRequest(RequestListener.RequestEvent event) {
        if (delegate != null) {
            delegate.onRequest(event);
        }
        watchers.forEach(watcher -> watcher.onRequest(event));
    }

    @Override
    public void onResponse(ResponseListener.ResponseEvent event) {
        if (delegate != null) {
            delegate.onResponse(event);
        }
        watchers.forEach(watcher -> watcher.onResponse(event));
    }
}
