package org.sentencelab

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import kotlinx.serialization.Serializable
import org.sentencelab.domain.Mode
import org.sentencelab.domain.PracticeOptions
import org.sentencelab.ui.*

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val model: LabViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val english = Configuration(newBase.resources.configuration).apply {
            setLocales(LocaleList(Locale.US))
        }
        super.attachBaseContext(newBase.createConfigurationContext(english))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.preferences.unlockPractice) {
                if (state.preferences.unlockPractice && org.sentencelab.unlock.UnlockPermissions.ready(this@MainActivity)) {
                    model.resumeUnlockPractice()
                }
            }
            val dark = when (state.preferences.theme) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            SentenceTheme(state.preferences) { LabNavigation(state, model) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val uri = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        }
        if (uri != null && uri.scheme == "content") model.importFile(uri, shared = true)
        else intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let { model.importText(it, shared = true) }
    }
}

@Serializable
private enum class Route : NavKey { HOME, PRACTICE, LIBRARY, PROGRESS, SETTINGS, SESSION }

private data class Destination(val route: Route, val label: Int, val icon: Mark)

private val destinations = listOf(
    Destination(Route.HOME, R.string.nav_home, Mark.HOME),
    Destination(Route.PRACTICE, R.string.nav_practice, Mark.PRACTICE),
    Destination(Route.LIBRARY, R.string.nav_library, Mark.LIBRARY),
    Destination(Route.PROGRESS, R.string.nav_progress, Mark.PROGRESS),
    Destination(Route.SETTINGS, R.string.nav_settings, Mark.SETTINGS),
)

@Composable
private fun LabNavigation(state: LabState, model: LabViewModel) {
    val stack = rememberNavBackStack(Route.HOME)
    val route = stack.lastOrNull() as? Route ?: Route.HOME
    val rail = currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(600)
    val catalogReady = state.ready && state.catalog.isNotEmpty()
    val navigate: (Route) -> Unit = { next ->
        if (next == Route.SESSION) {
            if (stack.lastOrNull() != next) stack.add(next)
        } else {
            stack.clear()
            stack.add(Route.HOME)
            if (next != Route.HOME) stack.add(next)
        }
    }
    val back = { if (stack.size > 1) stack.removeAt(stack.lastIndex); Unit }
    val resume = { navigate(Route.SESSION) }
    val start: (PracticeOptions, String?, String?) -> Unit = { options, pack, item ->
        model.start(options, pack, item, resume)
    }
    LifecycleStartEffect(route) {
        if (route == Route.SESSION) model.visibility(true)
        onStopOrDispose { if (route == Route.SESSION) model.visibility(false) }
    }
    LaunchedEffect(state.sharedDocument) {
        if (state.sharedDocument) {
            navigate(Route.LIBRARY)
            model.clearShared()
        }
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (!rail && route != Route.SESSION && catalogReady) {
                NavigationBar {
                    destinations.forEach { destination ->
                        NavigationBarItem(
                            selected = destination.route == route,
                            onClick = { navigate(destination.route) },
                            icon = { LabIcon(destination.icon) },
                            label = { Text(stringResource(destination.label), maxLines = 2) },
                            modifier = Modifier.testTag("nav-${destination.route.name.lowercase()}"),
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (!catalogReady) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.loadFailed) Button(onClick = model::initialize) { Text(stringResource(R.string.retry)) }
                else CircularProgressIndicator()
            }
        } else Row(Modifier.fillMaxSize().padding(padding)) {
            if (rail && route != Route.SESSION) {
                NavigationRail(windowInsets = WindowInsets(0, 0, 0, 0)) {
                    destinations.forEach { destination ->
                        NavigationRailItem(
                            selected = destination.route == route,
                            onClick = { navigate(destination.route) },
                            icon = { LabIcon(destination.icon) },
                            label = { Text(stringResource(destination.label)) },
                            modifier = Modifier.testTag("nav-${destination.route.name.lowercase()}"),
                        )
                    }
                }
            }
            NavDisplay(
                backStack = stack,
                modifier = Modifier.weight(1f),
                onBack = back,
                entryProvider = entryProvider {
                    entry<Route> { key ->
                        when (key) {
                            Route.HOME -> HomeScreen(state, resume, { start(it, null, null) }, { navigate(Route.PROGRESS) }, { model.openTutor() })
                            Route.PRACTICE -> ModeScreen(state, { start(it, null, null) }, resume)
                            Route.LIBRARY -> LibraryScreen(state, model, start)
                            Route.PROGRESS -> ProgressScreen(state) { start(PracticeOptions(mode = Mode.REVIEW), null, null) }
                            Route.SETTINGS -> SettingsScreen(state, model)
                            Route.SESSION -> PracticeScreen(state, model, back) { navigate(Route.PROGRESS) }
                        }
                    }
                },
            )
        }
    }
    TutorDialog(state, model)
    ChatGptWelcome(state, model)
    state.notice?.let { notice ->
        val label = if (notice.count != null) stringResource(notice.title, notice.count) else stringResource(notice.title)
        AlertDialog(
            onDismissRequest = { model.notice(null) },
            title = { Text(label) },
            text = if (notice.details.isBlank()) null else {
                { Text(notice.details, Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) }
            },
            confirmButton = { TextButton(onClick = { model.notice(null) }) { Text(stringResource(R.string.ok)) } },
        )
    }
}
