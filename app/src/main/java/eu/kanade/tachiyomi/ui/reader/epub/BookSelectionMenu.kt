package eu.kanade.tachiyomi.ui.reader.epub

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import eu.kanade.tachiyomi.util.system.toast
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/**
 * The menu over selected text in a book. It replaces the web view's own, so the system's text actions are added back.
 */
class BookSelectionMenu(
    private val context: Context,
    private val onPick: (Action) -> Unit,
) : ActionMode.Callback {

    sealed interface Action {
        data object Highlight : Action
        data object Note : Action
        data object Copy : Action
        data object Search : Action

        /** Hands the text to another app with [intent]. */
        data class External(val intent: Intent, val extra: String) : Action
    }

    private val actions = mutableListOf<Action>()

    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        actions.clear()
        add(menu, context.stringResource(MR.strings.book_highlight), Action.Highlight)
        add(menu, context.stringResource(MR.strings.book_note), Action.Note)
        add(menu, context.getString(android.R.string.copy), Action.Copy)
        add(menu, context.stringResource(MR.strings.book_search), Action.Search)
        addSystemActions(menu)
        return true
    }

    private fun addSystemActions(menu: Menu) {
        val packageManager = context.packageManager
        // Older versions reach dictionaries and translators through the text processors below
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(
                Intent.ACTION_DEFINE to MR.strings.book_define,
                Intent.ACTION_TRANSLATE to MR.strings.book_translate,
            ).forEach { (name, title) ->
                val intent = Intent(name)
                if (intent.resolveActivity(packageManager) != null) {
                    add(menu, context.stringResource(title), Action.External(intent, Intent.EXTRA_TEXT))
                }
            }
        }
        val textProcessors = Intent(Intent.ACTION_PROCESS_TEXT).setType(TEXT_TYPE)
        packageManager.queryIntentActivities(textProcessors, 0).forEach { app ->
            val intent = Intent(textProcessors)
                .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            add(menu, app.loadLabel(packageManager), Action.External(intent, Intent.EXTRA_PROCESS_TEXT))
        }
    }

    private fun add(menu: Menu, title: CharSequence, action: Action) {
        menu.add(Menu.NONE, actions.size, actions.size, title)
        actions += action
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val action = actions.getOrNull(item.itemId) ?: return false
        onPick(action)
        return true
    }

    override fun onDestroyActionMode(mode: ActionMode) {
        actions.clear()
    }

    fun send(action: Action.External, text: String) {
        try {
            context.startActivity(Intent(action.intent).putExtra(action.extra, text))
        } catch (e: ActivityNotFoundException) {
            context.toast(e.message)
        }
    }

    private companion object {
        const val TEXT_TYPE = "text/plain"
    }
}
