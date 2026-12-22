package org.stypox.dicio.eval

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.stypox.dicio.cards.ActionRequest
import org.stypox.dicio.cards.Card
import org.stypox.dicio.cards.PersonalAction
import org.stypox.dicio.cards.PersonalTrigger
import org.stypox.dicio.cards.ProcessorConfig
import org.stypox.dicio.cards.Tool
import org.stypox.dicio.cards.ToolSelectionMode
import org.stypox.dicio.cards.TriggerTarget
import org.stypox.dicio.cards.UtteranceProcessor

/** Common post-Vosk battery for cards, personal triggers and tool preselection. */
class FrenchCardsProcessorTest : StringSpec({
    val maison = Card(
        id = "maison",
        keywords = listOf("maison", "chez moi", "domicile"),
        name = "Maison",
        phone = "01 23 45 67 89",
        address = "8 rue Exemple, 69003 Lyon",
        site = "https://maison.example",
    )
    val pizza = Card(
        id = "pizza_simon",
        keywords = listOf("pizza simon", "chez simon", "pizza"),
        name = "Pizza Simon",
        phone = "04 00 00 00 01",
        address = "12 rue des Lilas, 75011 Paris",
        site = "https://pizza.example",
    )
    val mamie = Card(
        id = "mamie",
        keywords = listOf("mamie"),
        name = "Mamie",
        address = "3 chemin du Moulin, 49000 Saint-Aubin",
    )
    val triggers = listOf(
        PersonalTrigger("lumos", listOf("lumos"), TriggerTarget.Skill(PersonalAction.FLASHLIGHT)),
        PersonalTrigger("tv", listOf("allume la télé"), TriggerTarget.App("org.jellyfin.mobile")),
        PersonalTrigger("qr", listOf("scanne", "code"), TriggerTarget.Skill(PersonalAction.QR_SCANNER)),
    )
    val processor = UtteranceProcessor(listOf(maison, pizza, mamie), triggers)

    "the action chooses the field and the keyword chooses the card" {
        val nav = processor.process("emmène moi chez moi")
        nav.action.shouldBeInstanceOf<ActionRequest.Navigate>()
        nav.action.address shouldBe maison.address
        nav.resolvedText shouldBe "emmene moi " + maison.address

        val call = processor.process("appelle la maison")
        call.action.shouldBeInstanceOf<ActionRequest.Dial>()
        call.action.number shouldBe maison.phone
        call.pick shouldBe Tool.CALL
        call.resolvedText shouldBe "appelle la " + maison.phone

        val site = processor.process("ouvre le site de la pizza")
        site.action.shouldBeInstanceOf<ActionRequest.OpenUrl>()
        site.action.url shouldBe pizza.site
    }

    "fuzzy Vosk transcription resolves the right card" {
        val result = processor.process("appelle pizza simone")
        result.action.shouldBeInstanceOf<ActionRequest.Dial>()
        result.action.number shouldBe pizza.phone
    }

    "two matching cards trigger an explicit ambiguity question" {
        val ambiguous = UtteranceProcessor(listOf(maison, pizza, pizza.copy(id = "pizza_other", name = "Autre Pizza")), triggers)
        val result = ambiguous.process("appelle pizza")
        result.ambiguousCards?.size shouldBe 2
        result.action shouldBe null
    }

    "missing field is reported instead of guessing" {
        val result = processor.process("appelle mamie")
        result.missingField shouldNotBe null
        result.action shouldBe null
        result.resolvedText shouldBe "appelle mamie"
    }

    "suppression keyword disables substitution" {
        val result = processor.process("appelle pizza tel quel")
        result.suppressed shouldBe true
        result.action shouldBe null
        result.modelText shouldBe "appelle pizza"
        result.resolvedText shouldBe "appelle pizza"
    }

    "tapping an entity cancels substitution" {
        val result = processor.process(
            "appelle pizza",
            ProcessorConfig(cancelledIds = setOf("pizza_simon")),
        )
        result.action shouldBe null
        result.resolvedText shouldBe "appelle pizza"
    }

    "detected verb takes precedence over a locked icon" {
        val result = processor.process(
            "appelle pizza",
            ProcessorConfig(mode = ToolSelectionMode.BOTH, lockedTool = Tool.MAP),
        )
        result.pick shouldBe Tool.CALL
        result.action.shouldBeInstanceOf<ActionRequest.Dial>()
    }

    "locked icon is used when no verb is detected" {
        val result = processor.process(
            "pizza",
            ProcessorConfig(mode = ToolSelectionMode.MANUAL, lockedTool = Tool.MAP),
        )
        result.action.shouldBeInstanceOf<ActionRequest.Navigate>()
    }

    "longest personal trigger beats a shorter Dicio verb and triggers an app" {
        val result = processor.process("allume la télé")
        result.action.shouldBeInstanceOf<ActionRequest.LaunchApp>()
        result.action.packageName shouldBe "org.jellyfin.mobile"
        result.detected shouldBe emptyList()
    }

    "personal call triggers launch the configured action" {
        processor.process("lumos").action.shouldBeInstanceOf<ActionRequest.DeviceAction>()
            .action shouldBe PersonalAction.FLASHLIGHT
        processor.process("scanne code").action.shouldBeInstanceOf<ActionRequest.DeviceAction>()
            .action shouldBe PersonalAction.QR_SCANNER
    }

    "multiple different tokens in one phrase are refused" {
        val result = processor.process("appelle pizza puis mamie")
        result.multipleTokens shouldBe true
        result.action shouldBe null
    }

    "spoken numbers are converted to digits without corrupting substituted values" {
        val result = processor.process("appelle deux trois")
        result.resolvedText shouldBe "appelle 2 3"
    }
})
