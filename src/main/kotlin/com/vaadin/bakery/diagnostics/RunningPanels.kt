package com.vaadin.bakery.diagnostics

import com.vaadin.bakery.assistant.AssistantConfiguration.AssistantStatus
import com.vaadin.bakery.base.RequiredFeatures
import com.vaadin.experimental.FeatureFlags
import com.vaadin.flow.component.Component
import com.vaadin.flow.component.html.Div
import com.vaadin.flow.component.html.H3
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.html.Table
import com.vaadin.flow.server.VaadinService
import com.vaadin.flow.server.Version
import org.springframework.core.env.Environment
import java.util.Locale

/**
 * What is actually running: the first panels of the diagnostics page.
 *
 * This is what to read first when a demo behaves strangely: the version, the
 * active profiles, the state of every feature flag this application depends
 * on, and which assistant is answering. It used to be a page of its own, at
 * `/about`, open to anybody; nothing on it means anything to a customer, so it
 * moved here, next to the other answers about the running application.
 *
 * It says nothing about licences. This is the full featured version, it expects
 * a Pro subscription, and Vaadin enforces that in the browser and in the
 * production build. A row here could only ever be a second, worse copy of a
 * check that already exists, and the platform offers no honest way to ask: see
 * `specs/FEEDBACK-25.3.md`. The diagnostics page says whether a key is on the
 * machine, which is a different question.
 *
 * It is the one Kotlin file in the repository, written to exercise the Copilot
 * Kotlin support. Note for whoever edits it: the coding agent dev loop compiles
 * Java only, so a change here needs a restart rather than a hot swap.
 */
class RunningPanels(
    private val environment: Environment,
    private val assistant: AssistantStatus,
) {

    /** The three panels, translated for [locale] through [owner]. */
    fun build(owner: Component, locale: Locale): List<Component> {
        fun t(key: String) = owner.getTranslation(locale, "diagnostics.running.$key")
        return listOf(
            panel(t("platform"), platformTable(::t)),
            // Three columns of text, one of them a sentence, so it takes two
            // of the grid's columns where there are two to take.
            panel(t("flags"), flagTable(::t)).apply { addClassName("diagnostics__panel--wide") },
            panel(t("capabilities"), capabilityTable(::t)),
        )
    }

    private fun panel(title: String, content: Component) =
        Div(H3(title), content).apply { addClassNames("panel", "diagnostics__panel") }

    private fun platformTable(t: (String) -> String) = Table().apply {
        addHeaderRow(t("what"), t("value"))
        addRowWithHeader("Vaadin", Version.getFullVersion())
        addRowWithHeader("Java", System.getProperty("java.version"))
        addRowWithHeader(
            t("profiles"),
            environment.activeProfiles.joinToString(", ").ifBlank { t("none") },
        )
        addRowWithHeader(
            t("mode"),
            if (VaadinService.getCurrent()?.deploymentConfiguration?.isProductionMode == true) {
                "production"
            } else {
                "development"
            },
        )
    }

    private fun flagTable(t: (String) -> String) = Table().apply {
        addClassName("diagnostics__flags")
        addHeaderRow(t("flag"), t("state"), t("usedFor"))
        val flags = VaadinService.getCurrent()?.let { FeatureFlags.get(it.context) }
        // The same list the startup check reads, so the log and this page can
        // never disagree about which flags this application depends on.
        RequiredFeatures.ALL.forEach { feature ->
            val enabled = flags?.isEnabled(feature.id) ?: false
            addRowWithHeader(feature.id, if (enabled) t("on") else t("off"), feature.usedFor)
        }
    }

    private fun capabilityTable(t: (String) -> String) = Div().apply {
        addClassName("diagnostics__capabilities")
        add(
            // There is one provider and it is real, so this row is either its
            // name or the word off. It is never the name of a stand in.
            capability(t("assistant"), assistant.describe() ?: t("off")),
            capability(
                t("observability"),
                if (environment.activeProfiles.contains("observability")) t("on") else t("off"),
            ),
        )
    }

    private fun capability(label: String, value: String) = Div(
        Span(value).apply { element.themeList.add("badge small") },
        Span(" $label"),
    ).apply { addClassName("diagnostics__capability") }
}
