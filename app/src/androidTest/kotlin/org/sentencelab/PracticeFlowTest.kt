package org.sentencelab

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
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
        ui.activity.assets.open("packs/core-a2-v1.json").bufferedReader().use { PackCodec.read(it.readText()) }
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
        ui.onNodeWithText("Retry").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("token-${item.answers.first()}"), 15_000)
        ui.onNodeWithTag("feedback").assertDoesNotExist()
        item.answers.forEach { place(it) }
        ui.waitUntilAtLeastOneExists(hasText("Correct!"), 15_000)
    }

    @Test
    fun quickStartOpensAnOfflineExerciseAndHidesPrimaryNavigation() {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-practice"), 15_000)
        val action = if (ui.onAllNodesWithTag("quickStart").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithTag("quickStart")
        } else ui.onNodeWithText("Quick start")
        action.performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("bank"), 15_000)
        ui.onNodeWithTag("nav-practice").assertDoesNotExist()
        ui.onNodeWithText("Submit session").assertDoesNotExist()
    }

    @Test
    fun localizedResourcesIncludeAllThreeLanguages() {
        val context = ui.activity
        val names = mapOf("en" to "Progress", "ru" to "Прогресс", "kk" to "Ілгерілеу")
        names.forEach { (tag, title) ->
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(tag))
            val resources = context.createConfigurationContext(config).resources
            assertEquals(title, resources.getString(R.string.nav_progress))
            val count = resources.getQuantityString(R.plurals.days_count, 3, 3)
            check(count.contains("3"))
        }
    }

    private fun openExercise() {
        ui.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-library"), 15_000)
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
}
