package org.stypox.dicio.cards

import org.dicio.numbers.ParserFormatter

private enum class PhrasePriority { KW, TRIGGER, ENTITY }

private data class Phrase(
    val kind: AnnotationKind,
    val ref: String,
    val parts: List<String>,
    val priority: PhrasePriority,
)

private data class Match(
    val annotation: Annotation,
    val score: Double,
    val priority: PhrasePriority,
)

private data class TokenSpan(
    val kind: AnnotationKind,
    val ref: String,
    val start: Int,
    val len: Int,
    val warn: Boolean,
)

val ALL_TOOLS: List<Tool> = listOf(
    Tool.CALL, Tool.MAIL, Tool.MAP, Tool.MUSIC, Tool.MSG, Tool.TIMER, Tool.NOTE, Tool.TORCH
)

/**
 * Single post-Vosk serialization pipeline for cards, personal triggers and tool preselection.
 * Pure Kotlin so the exact same behavior can be unit-tested and reused for FunctionGemma training
 * data generation.
 */
class UtteranceProcessor(
    private val cards: List<Card>,
    private val triggers: List<PersonalTrigger>,
    private val formatter: ParserFormatter = defaultFrenchFormatter,
) {
    private val cardsById = cards.associateBy { it.id }
    private val triggersById = triggers.associateBy { it.id }

    fun process(raw: String, config: ProcessorConfig = ProcessorConfig()): ProcessedUtterance {
        val words = normalizedWords(raw)
        val phrases = buildPhrases(config)
        val (initialAnnotations, ambiguousCards) = annotate(words, phrases)

        val suppressed = initialAnnotations.any { it?.kind == AnnotationKind.KW }
        val annotations: List<Annotation?>
        val modelWords: List<String>
        if (suppressed) {
            val keep = mutableListOf<Pair<Int, String>>()
            var i = 0
            while (i < words.size) {
                val ann = initialAnnotations[i]
                if (ann?.kind == AnnotationKind.KW) {
                    i += ann.len
                } else {
                    keep.add(i to words[i])
                    i++
                }
            }
            modelWords = keep.map { it.second }
            // After removing the keywords, substitution/trigger resolution is disabled, but verbs
            // are still detected from the remaining words.
            annotations = detectVerbs(modelWords)
        } else {
            modelWords = words
            annotations = initialAnnotations
        }

        val modelText = modelWords.joinToString(" ")
        val converted = convertSpokenNumbers(formatter, modelText)
        val verbs = annotations.filterNotNull()
            .filter { it.kind == AnnotationKind.VERB }
            .mapNotNull { it.tool }
            .distinct()

        val detectOn = config.mode == ToolSelectionMode.AUTO || config.mode == ToolSelectionMode.BOTH
        val detected = if (detectOn) verbs else emptyList()
        val allTools = when (config.mode) {
            ToolSelectionMode.OFF -> true
            ToolSelectionMode.MANUAL -> config.lockedTool == null
            ToolSelectionMode.AUTO -> detected.isEmpty()
            ToolSelectionMode.BOTH -> config.lockedTool == null && detected.isEmpty()
        }
        val sentTools = when {
            allTools -> ALL_TOOLS
            config.lockedTool != null && config.mode != ToolSelectionMode.OFF -> listOf(config.lockedTool)
            detected.isNotEmpty() -> detected
            else -> ALL_TOOLS
        }
        val locked = if (config.mode == ToolSelectionMode.MANUAL || config.mode == ToolSelectionMode.BOTH) {
            config.lockedTool
        } else {
            null
        }
        // Rule from the master plan: a pronounced verb beats a selected icon.
        val pick = detected.firstOrNull() ?: locked ?: sentTools.singleOrNull()

        val notes = mutableListOf<String>()
        var action: ActionRequest? = null
        var substitution: Pair<String, String>? = null
        var missingField: String? = null
        var multipleTokens = false

        if (!suppressed && ambiguousCards == null) {
            val tokenSpans = tokenSpans(annotations)
            if (tokenSpans.size > 1) {
                multipleTokens = true
                notes.add("Plusieurs fiches/déclencheurs dans une même phrase : aucune action lancée")
            } else if (tokenSpans.size == 1) {
                val span = tokenSpans.single()
                val phrase = modelWords.slice(span.start until span.start + span.len).joinToString(" ")
                when (span.kind) {
                    AnnotationKind.TRIGGER -> {
                        val trigger = triggersById[span.ref]
                        if (trigger != null && !config.cancelledIds.contains(trigger.id)) {
                            action = triggerAction(trigger)
                            if (action != null) {
                                notes.add("« $phrase » : ${action.label}")
                            } else {
                                missingField = "Le déclencheur « $phrase » n'a pas de cible configurée"
                            }
                        }
                    }
                    AnnotationKind.ENTITY -> {
                        val card = cardsById[span.ref]
                        if (card != null && !config.cancelledIds.contains(card.id)) {
                            if (pick == null) {
                                notes.add("« $phrase » : aucune action détectée pour la fiche « ${card.name} »")
                            } else {
                                val fieldValue = card.fieldFor(pick)
                                if (fieldValue == null) {
                                    val fieldName = when (pick) {
                                        Tool.CALL, Tool.MSG -> "numéro"
                                        Tool.MAP -> "adresse"
                                        Tool.MAIL, Tool.URL -> "site"
                                        else -> "champ"
                                    }
                                    missingField = "La fiche « ${card.name} » n'a pas de $fieldName"
                                } else {
                                    substitution = phrase to fieldValue
                                    notes.add("« $phrase » devient $fieldValue")
                                    action = cardAction(card, pick, fieldValue)
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        val resolvedText = substitution?.let { (phrase, value) ->
            converted.replaceFirst(phrase, value, ignoreCase = true)
        } ?: converted

        return ProcessedUtterance(
            words = words,
            annotations = annotations,
            modelText = converted,
            resolvedText = resolvedText,
            sentTools = sentTools,
            allTools = allTools,
            pick = pick,
            verbs = verbs,
            detected = detected,
            suppressed = suppressed,
            substitutionNotes = notes,
            action = action,
            ambiguousCards = ambiguousCards,
            missingField = missingField,
            multipleTokens = multipleTokens,
        )
    }

    private fun buildPhrases(config: ProcessorConfig): List<Phrase> {
        val phrases = mutableListOf<Phrase>()
        config.suppressionKeywords.forEach { keyword ->
            phrases.add(Phrase(AnnotationKind.KW, keyword, normalizedWords(keyword), PhrasePriority.KW))
        }
        triggers.forEach { trigger ->
            trigger.keywords.forEach { keyword ->
                phrases.add(
                    Phrase(AnnotationKind.TRIGGER, trigger.id, normalizedWords(keyword), PhrasePriority.TRIGGER)
                )
            }
        }
        cards.forEach { card ->
            card.keywords.forEach { keyword ->
                phrases.add(Phrase(AnnotationKind.ENTITY, card.id, normalizedWords(keyword), PhrasePriority.ENTITY))
            }
        }
        return phrases
            .filter { it.parts.isNotEmpty() }
            .sortedWith(
                compareByDescending<Phrase> { it.parts.size }
                    .thenBy { it.priority.ordinal }
            )
    }

    private fun annotate(words: List<String>, phrases: List<Phrase>): Pair<List<Annotation?>, List<Card>?> {
        val result = arrayOfNulls<Annotation>(words.size)
        var ambiguousCards: List<Card>? = null
        var i = 0
        while (i < words.size) {
            if (result[i] != null) {
                i++
                continue
            }
            val candidates = mutableListOf<Match>()
            for (phrase in phrases) {
                val len = phrase.parts.size
                if (words.size - i < len) continue
                if ((i until i + len).any { result[it] != null }) continue
                val scores = (0 until len).map { j -> wordSimilarity(words[i + j], phrase.parts[j]) }
                if (scores.any { it < FUZZY_WORD_THRESHOLD }) continue
                candidates.add(
                    Match(
                        Annotation(phrase.kind, phrase.ref, i, len),
                        scores.average(),
                        phrase.priority,
                    )
                )
            }
            val best = candidates.sortedWith(
                compareByDescending<Match> { it.annotation.len }
                    .thenBy { it.priority.ordinal }
                    .thenByDescending { it.score }
            ).firstOrNull()
            if (best != null) {
                val tiedCards = candidates
                    .filter {
                        it.annotation.len == best.annotation.len &&
                            it.annotation.kind == AnnotationKind.ENTITY &&
                            it.annotation.ref != best.annotation.ref &&
                            cardsById.containsKey(it.annotation.ref)
                    }
                    .mapNotNull { cardsById[it.annotation.ref] }
                if (best.annotation.kind == AnnotationKind.ENTITY &&
                    tiedCards.isNotEmpty() &&
                    cardsById.containsKey(best.annotation.ref)
                ) {
                    ambiguousCards = (listOfNotNull(cardsById[best.annotation.ref]) + tiedCards).distinctBy { it.id }
                }
                val warn = best.annotation.kind == AnnotationKind.ENTITY &&
                    best.annotation.ref.let { cardsById[it]?.keywords?.any { kw -> kw in GENERIC_CARD_KEYWORDS } } == true &&
                    words.getOrNull(i + best.annotation.len) in GENERIC_CARD_NEXT
                for (j in 0 until best.annotation.len) {
                    result[i + j] = best.annotation.copy(warn = warn)
                }
                i += best.annotation.len
            } else {
                TOOL_ROOTS.entries.firstOrNull { (tool, roots) ->
                    roots.any { root -> words[i].startsWith(root) }
                }?.let { (tool, _) ->
                    result[i] = Annotation(
                        kind = AnnotationKind.VERB,
                        ref = tool.name,
                        start = i,
                        len = 1,
                        tool = tool,
                    )
                }
                i++
            }
        }
        return result.toList() to ambiguousCards
    }

    private fun detectVerbs(words: List<String>): List<Annotation?> =
        annotate(words, emptyList()).first

    private fun tokenSpans(annotations: List<Annotation?>): List<TokenSpan> {
        val spans = mutableListOf<TokenSpan>()
        for (ann in annotations.filterNotNull()) {
            if (ann.kind == AnnotationKind.ENTITY || ann.kind == AnnotationKind.TRIGGER) {
                spans.add(TokenSpan(ann.kind, ann.ref, ann.start, ann.len, ann.warn))
            }
        }
        return spans.distinctBy { "${it.kind}:${it.ref}" }
    }

    private fun triggerAction(trigger: PersonalTrigger): ActionRequest? = when (val target = trigger.target) {
        is TriggerTarget.Skill -> ActionRequest.DeviceAction(
            target.action,
            when (target.action) {
                PersonalAction.FLASHLIGHT -> "Lampe de poche allumée"
                PersonalAction.QR_SCANNER -> "Ouverture du scanner QR"
            },
        )
        is TriggerTarget.App -> target.packageName.takeIf { it.isNotBlank() }
            ?.let { ActionRequest.LaunchApp(it, "Ouverture de $it") }
        is TriggerTarget.Url -> target.url.takeIf { it.isNotBlank() }
            ?.let { ActionRequest.OpenUrl(it, "Ouverture de ${target.url}") }
    }

    private fun cardAction(card: Card, tool: Tool, value: String): ActionRequest? = when (tool) {
        Tool.CALL -> ActionRequest.Dial(value, "Appeler ${card.name} ($value)")
        Tool.MSG -> ActionRequest.Sms(value, "Écrire à ${card.name} ($value)")
        Tool.MAIL -> ActionRequest.Mail(value, "Mail à ${card.name} ($value)")
        Tool.MAP -> ActionRequest.Navigate(value, "Itinéraire vers ${card.name} ($value)")
        Tool.URL -> ActionRequest.OpenUrl(value, "Ouvrir ${card.name} ($value)")
        else -> null
    }
}
