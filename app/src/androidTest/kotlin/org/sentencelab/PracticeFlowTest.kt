package org.sentencelab

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.domain.PackCodec

@RunWith(AndroidJUnit4::class)
class PracticeFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private val item by lazy {
        ui.activity.assets.open("packs/toefl-a2-v2.json").bufferedReader().use { PackCodec.read(it.readText()) }
            .writing.tasks.first().items.first()
    }

    @Test
    fun finalBlankGradesAutomaticallyAfterActivityRecreationAndOpensProgress() {
        openExercise()
        item.answers.dropLast(1).forEach { place(it) }
        ui.onNodeWithTag("feedback").assertDoesNotExist()
        ui.activityRule.scenario.recreate()
        ui.waitUntilAtLeastOneExists(hasTestTag("token-${item.answers.last()}"), 15_000)
        item.answers.dropLast(1).forEach { ui.onNodeWithTag("token-$it").assertDoesNotExist() }
        place(item.answers.last())
        ui.waitUntilAtLeastOneExists(hasText("Correct!"), 15_000)
        ui.onNodeWithText("Correct!").assertExists()
        ui.onNodeWithText(item.explanation).assertExists()
        ui.onNodeWithText(item.sentencelab.detail).assertDoesNotExist()
        ui.onNodeWithTag("learnMore").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasText(item.sentencelab.detail), 15_000)
        ui.onNodeWithTag("next").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasText("Session results"), 15_000)
        ui.onNodeWithText("View progress").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-progress"), 15_000)
        ui.onNodeWithTag("nav-progress").assertIsSelected()
    }

    @Test
    fun incorrectAttemptCanBeRetriedAndCorrected() {
        openExercise()
        val wrongOrder = item.answers.toMutableList().apply {
            val first = this[0]
            this[0] = this[1]
            this[1] = first
        }
        wrongOrder.forEach { place(it) }
        ui.waitUntilAtLeastOneExists(hasText("Incorrect"), 15_000)
        ui.onNodeWithText(item.sentence).assertExists()
        ui.onNodeWithText("Try again").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("token-${item.answers.first()}"), 15_000)
        ui.onNodeWithTag("feedback").assertDoesNotExist()
        item.answers.forEach { place(it) }
        ui.waitUntilAtLeastOneExists(hasText("Correct!"), 15_000)
    }

    @Test
    fun quickStartOpensAnOfflineExerciseAndHidesPrimaryNavigation() {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-home"), startupTimeout)
        ui.onNodeWithTag("nav-home").performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("quickStart"), startupTimeout)
        ui.onNodeWithTag("quickStart").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("bank"), 15_000)
        ui.onNodeWithTag("aiReview").assertDoesNotExist()
        ui.onNodeWithTag("nav-practice").assertDoesNotExist()
        ui.onNodeWithText("Submit session").assertDoesNotExist()
    }

    @Test
    fun englishResourcesAreUsedWithOtherLocaleConfigurations() {
        val context = ui.activity
        assertEquals("en", context.resources.configuration.locales[0].language)
        listOf("ru", "kk", "ar").forEach { tag ->
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(tag))
            val resources = context.createConfigurationContext(config).resources
            assertEquals("Progress", resources.getString(R.string.nav_progress))
            assertEquals("Try again", resources.getString(R.string.retry))
        }
    }

    @Test
    fun examWithholdsFeedbackUntilSubmission() {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-practice"), startupTimeout)
        ui.onNodeWithTag("nav-practice").performClick()
        ui.onNodeWithText("Exam mode").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("clock"), 20_000)
        val slots = SemanticsMatcher("blank tile") { it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("slot-") }
        val tokens = SemanticsMatcher("bank tile") { it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("token-") }
        ui.waitUntilAtLeastOneExists(slots, 15_000)
        val blanks = ui.onAllNodes(slots).fetchSemanticsNodes().size
        repeat(blanks) { ui.onAllNodes(tokens).onFirst().performScrollTo().performClick() }
        ui.onNodeWithTag("feedback").assertDoesNotExist()
        ui.onNodeWithTag("learnMore").assertDoesNotExist()
        ui.onNodeWithTag("aiReview").assertDoesNotExist()
        ui.onNodeWithText(ui.activity.getString(R.string.bank_help)).assertDoesNotExist()
        ui.onNodeWithText("Submit session").performClick()
        ui.onAllNodesWithText("Submit session").onLast().performClick()
        ui.waitUntilAtLeastOneExists(hasText("Session results"), 20_000)
        ui.waitUntilAtLeastOneExists(hasTestTag("feedback"), 20_000)
    }

    private fun openExercise() {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-library"), startupTimeout)
        ui.onNodeWithTag("nav-library").performClick()
        ui.waitUntilAtLeastOneExists(hasText("Search prompts or tags"), 15_000)
        ui.onNodeWithText("Search prompts or tags").performTextInput(item.prompt)
        ui.waitUntilAtLeastOneExists(hasText(item.prompt, substring = false), 15_000)
        ui.onAllNodesWithText(item.prompt, substring = false).onLast().performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("bank"), 15_000)
    }

    private fun place(token: Int) {
        val id = "token-$token"
        ui.waitUntilAtLeastOneExists(hasTestTag(id), 15_000)
        ui.onNodeWithTag(id).performScrollTo().performClick()
    }

    private companion object {
        const val startupTimeout = 45_000L
    }
}
