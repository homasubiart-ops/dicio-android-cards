package org.stypox.dicio.cards

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class CardList(val items: List<Card> = emptyList())

@Serializable
private data class TriggerList(val items: List<PersonalTrigger> = emptyList())

/** Local-only persistence for cards and personal triggers (single source of truth). */
@Singleton
class CardsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val cardsFile = File(context.filesDir, "cards.json")
    private val triggersFile = File(context.filesDir, "triggers.json")

    private val _cards = MutableStateFlow(load(cardsFile) { CardList(emptyList()) }.items)
    val cards: StateFlow<List<Card>> = _cards.asStateFlow()

    private val _triggers = MutableStateFlow(load(triggersFile) { defaultTriggers() }.items)
    val triggers: StateFlow<List<PersonalTrigger>> = _triggers.asStateFlow()

    fun saveCard(card: Card) {
        _cards.value = _cards.value.filterNot { it.id == card.id } + card
        save(cardsFile, CardList(_cards.value))
    }

    fun deleteCard(id: String) {
        _cards.value = _cards.value.filterNot { it.id == id }
        save(cardsFile, CardList(_cards.value))
    }

    fun incrementCardUsage(id: String) {
        _cards.value.find { it.id == id }?.let { saveCard(it.copy(usage = it.usage + 1)) }
    }

    fun saveTrigger(trigger: PersonalTrigger) {
        _triggers.value = _triggers.value.filterNot { it.id == trigger.id } + trigger
        save(triggersFile, TriggerList(_triggers.value))
    }

    fun deleteTrigger(id: String) {
        _triggers.value = _triggers.value.filterNot { it.id == id }
        save(triggersFile, TriggerList(_triggers.value))
    }

    fun incrementTriggerUsage(id: String) {
        _triggers.value.find { it.id == id }?.let { saveTrigger(it.copy(usage = it.usage + 1)) }
    }

    /** Approximate collision check against standalone phrases of the upstream French grammar. */
    fun collisionWarning(keywords: List<String>): String? {
        val collisions = keywords.flatMap { keyword ->
            val normalized = normalizedWords(keyword)
            BUILTIN_FR_PHRASES.filter { builtin ->
                val builtinWords = normalizedWords(builtin)
                normalized.containsAll(builtinWords) || builtinWords.containsAll(normalized)
            }
        }.distinct()
        return collisions.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    private inline fun <reified T> load(file: File, default: () -> T): T {
        if (!file.exists()) return default().also { save(file, it) }
        return try {
            json.decodeFromString<T>(file.readText())
        } catch (_: Exception) {
            default().also { save(file, it) }
        }
    }

    private inline fun <reified T> save(file: File, value: T) {
        runCatching { file.writeText(json.encodeToString(value)) }
    }

    private fun defaultTriggers(): TriggerList = TriggerList(
        listOf(
            PersonalTrigger(
                id = "trigger_lumos",
                keywords = listOf("lumos"),
                target = TriggerTarget.Skill(PersonalAction.FLASHLIGHT),
            ),
            PersonalTrigger(
                id = "trigger_tv",
                keywords = listOf("allume la télé"),
                target = TriggerTarget.App("org.jellyfin.mobile"),
            ),
            PersonalTrigger(
                id = "trigger_qr",
                keywords = listOf("scanne", "code"),
                target = TriggerTarget.Skill(PersonalAction.QR_SCANNER),
            ),
        )
    )
}
