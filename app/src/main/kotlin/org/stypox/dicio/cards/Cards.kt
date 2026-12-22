package org.stypox.dicio.cards

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A local address book entry: the action chooses which field is used, the keyword chooses the card. */
@Serializable
data class Card(
    val id: String,
    val keywords: List<String>,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val site: String = "",
    val usage: Int = 0,
) {
    fun fieldFor(tool: Tool?): String? = when (tool) {
        Tool.CALL, Tool.MSG -> phone
        Tool.MAP -> address
        Tool.MAIL, Tool.URL -> site
        else -> null
    }.takeUnless { it.isNullOrBlank() }
}

@Serializable
enum class PersonalAction {
    FLASHLIGHT,
    QR_SCANNER,
}

@Serializable
sealed interface TriggerTarget {
    @Serializable
    @SerialName("skill")
    data class Skill(val action: PersonalAction) : TriggerTarget

    @Serializable
    @SerialName("app")
    data class App(val packageName: String = "") : TriggerTarget

    @Serializable
    @SerialName("url")
    data class Url(val url: String = "") : TriggerTarget
}

/**
 * A user-defined keyword list triggering an action directly (e.g. "lumos" -> flashlight,
 * "allume la télé" -> Jellyfin). Uses the same hyperlink dynamics as [Card]s.
 */
@Serializable
data class PersonalTrigger(
    val id: String,
    val keywords: List<String>,
    val target: TriggerTarget,
    val usage: Int = 0,
)

enum class Tool {
    CALL, MAIL, MAP, MUSIC, MSG, TIMER, NOTE, TORCH, URL;
}

enum class ToolSelectionMode {
    OFF, MANUAL, AUTO, BOTH;
}

data class ProcessorConfig(
    val mode: ToolSelectionMode = ToolSelectionMode.AUTO,
    val lockedTool: Tool? = null,
    val suppressionKeywords: List<String> = DEFAULT_SUPPRESSION_KEYWORDS,
    val cancelledIds: Set<String> = emptySet(),
)

sealed interface ActionRequest {
    val label: String
    val tool: Tool?
    val requireConfirmation: Boolean

    data class Dial(val number: String, override val label: String) : ActionRequest {
        override val tool = Tool.CALL
        override val requireConfirmation = true
    }

    data class Sms(val recipient: String, override val label: String) : ActionRequest {
        override val tool = Tool.MSG
        override val requireConfirmation = true
    }

    data class Mail(val recipient: String, override val label: String) : ActionRequest {
        override val tool = Tool.MAIL
        override val requireConfirmation = true
    }

    data class Navigate(val address: String, override val label: String) : ActionRequest {
        override val tool = Tool.MAP
        override val requireConfirmation = false
    }

    data class OpenUrl(val url: String, override val label: String) : ActionRequest {
        override val tool = Tool.URL
        override val requireConfirmation = false
    }

    data class LaunchApp(val packageName: String, override val label: String) : ActionRequest {
        override val tool = null
        override val requireConfirmation = false
    }

    data class DeviceAction(val action: PersonalAction, override val label: String) : ActionRequest {
        override val tool = null
        override val requireConfirmation = false
    }
}

enum class AnnotationKind { ENTITY, TRIGGER, KW, VERB }

data class Annotation(
    val kind: AnnotationKind,
    val ref: String,
    val start: Int,
    val len: Int,
    val warn: Boolean = false,
    val tool: Tool? = null,
)

data class ProcessedUtterance(
    /** Normalized words, as shown in the overlay transcription. */
    val words: List<String>,
    val annotations: List<Annotation?>,
    /** Text after removing suppression keywords, with spoken numbers converted to digits. */
    val modelText: String,
    /** Text sent to Dicio / FunctionGemma, with card fields already substituted. */
    val resolvedText: String,
    val sentTools: List<Tool>,
    val allTools: Boolean,
    val pick: Tool?,
    val verbs: List<Tool>,
    val detected: List<Tool>,
    val suppressed: Boolean,
    val substitutionNotes: List<String>,
    val action: ActionRequest?,
    val ambiguousCards: List<Card>? = null,
    val missingField: String? = null,
    val multipleTokens: Boolean = false,
)

/** Keywords that disable substitution, aligned with the overlay mockup. */
val DEFAULT_SUPPRESSION_KEYWORDS = listOf("tel quel", "sans contexte", "mordue")

/** Standalone words already handled by the upstream French Dicio grammar (collision warning). */
val BUILTIN_FR_PHRASES = setOf(
    "lampe", "lumière", "lumiere", "lampe torche", "lampe de poche", "torche", "flash",
    "allume", "allumer", "allumez", "active", "activer", "activez",
    "éteins", "éteindre", "éteind", "éteint", "éteignez",
    "mute", "muet", "coupe", "désactive", "silence",
    "calcule", "calcul", "combien font", "combien fait", "évalue", "résous",
    "minuteur", "chrono", "réveil", "blague", "météo", "weather",
    "appelle", "appeler", "envoie", "message", "sms", "mail", "note", "musique",
    "emmène", "navigue", "itinéraire", "carte", "traduis", "heure",
)

/** Roots of detectable tools, from `Overlay vocal (1).html`. */
val TOOL_ROOTS: Map<Tool, List<String>> = mapOf(
    Tool.CALL to listOf("appel", "telephon", "sonne", "contacte"),
    Tool.MAIL to listOf("mail", "courriel"),
    Tool.MAP to listOf("emmene", "itineraire", "navigu", "carte", "route", "direction"),
    Tool.MUSIC to listOf("musique", "joue", "ecout", "chanson", "morceau", "playlist"),
    Tool.MSG to listOf("message", "sms", "envoie", "ecris"),
    Tool.TIMER to listOf("minut", "chrono", "reveil", "compte a rebours"),
    Tool.NOTE to listOf("note", "memo", "retiens"),
    Tool.TORCH to listOf("lampe", "torche", "lumiere", "eclaire", "allume", "active"),
    Tool.URL to listOf("ouvre", "site", "lien", "url"),
)

/** Filler words skipped when extracting the query after a detected verb. */
val FILL_WORDS = setOf(
    "moi", "a", "au", "aux", "de", "du", "des", "la", "le", "les", "chez",
    "vers", "pour", "un", "une", "d", "l",
)

val GENERIC_CARD_NEXT = setOf("du", "de", "des")
val GENERIC_CARD_KEYWORDS = setOf("maison", "chez moi", "domicile")
