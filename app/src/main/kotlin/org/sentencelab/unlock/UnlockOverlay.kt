package org.sentencelab.unlock

import android.content.Context
import android.graphics.PixelFormat
import android.view.KeyEvent
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import org.sentencelab.R
import org.sentencelab.domain.*
import org.sentencelab.storage.LibraryExercise
import org.sentencelab.ui.*

data class UnlockTask(
    val id: String,
    val source: LibraryExercise,
    val puzzle: Puzzle,
    val startedAt: Long,
    val startedElapsed: Long,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
)

/** A dismissible app overlay, never a replacement for the system keyguard or a full-screen intent. */
internal class UnlockOverlay(context: Context, private val skip: () -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner()
    private val view = ComposeView(context)
    private val root = object : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)) {
                if (event.action == KeyEvent.ACTION_UP) skip()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }.apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    private var attached = false

    fun show(content: @Composable () -> Unit) {
        view.setContent(content)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.OPAQUE,
        ).apply { title = "SentenceLab unlock practice" }
        windows.addView(root, params)
        attached = true
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
    }

    fun close() {
        if (attached) {
            attached = false
            runCatching { windows.removeViewImmediate(root) }
        }
        view.disposeComposition()
        owner.lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}

private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performAttach()
        saved.performRestore(null)
        lifecycle.currentState = Lifecycle.State.CREATED
    }
}

@Composable
internal fun UnlockTaskScreen(task: UnlockTask, edit: ((Puzzle) -> Puzzle) -> Unit, skip: () -> Unit, retrySave: () -> Unit) {
    val item = task.source.item
    val result = if (task.puzzle.graded) SentenceEngine.evaluate(item, task.puzzle.slots) else null
    Surface(Modifier.fillMaxSize().testTag("unlockTask")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // Always visible, independent of answer completeness, scrolling, or storage/network work.
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.unlock_practice), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.unlock_one_question), style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = skip, modifier = Modifier.testTag("unlockSkip")) {
                    Text(stringResource(if (result == null) R.string.skip else R.string.unlock_done))
                }
            }
            HorizontalDivider()
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LabCard(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(item.prompt, style = MaterialTheme.typography.titleLarge)
                }
                Text(stringResource(R.string.your_reply), style = MaterialTheme.typography.titleMedium)
                SentenceEditor(item, task.puzzle, result, showHelp = true,
                    tapSlot = { at -> edit { it.tapSlot(at) } },
                    tapToken = { token -> edit { it.place(token) } },
                    dropToken = { token, at -> edit { it.place(token, at) } },
                    swap = { from, to -> edit { it.move(from, to) } })
                if (result == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { edit(Puzzle::undo) }, enabled = task.puzzle.undo.isNotEmpty()) { Text(stringResource(R.string.undo)) }
                        TextButton(onClick = { edit(Puzzle::reset) }, enabled = task.puzzle.filled > 0) { Text(stringResource(R.string.reset)) }
                    }
                    Text(stringResource(R.string.unlock_skip_help), style = MaterialTheme.typography.bodySmall)
                } else {
                    Feedback(item, result)
                    if (task.saving) Text(stringResource(R.string.unlock_saving))
                    if (task.saved) Text(stringResource(R.string.unlock_saved))
                    if (task.saveFailed) {
                        Text(stringResource(R.string.unlock_save_failed), color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = retrySave) { Text(stringResource(R.string.retry)) }
                    }
                }
            }
        }
    }
}
