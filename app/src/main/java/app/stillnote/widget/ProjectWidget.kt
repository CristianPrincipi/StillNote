package app.stillnote.widget

import android.content.Context
import androidx.core.content.edit
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import app.stillnote.StillNoteApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * One project's open tasks on the same post-it as [TodayWidget], whatever their day. The project
 * is picked in [ProjectWidgetSetupActivity] when the widget is placed, and again when it is held.
 */
class ProjectWidget : NoteWidget() {
    override suspend fun notes(app: StillNoteApp, id: GlanceId): Flow<WidgetNote> {
        val widgetId = GlanceAppWidgetManager(app).getAppWidgetId(id)
        return app.projectWidgetNotes(app.projectWidgets.project(widgetId))
    }
}

class ProjectWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ProjectWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        (context.applicationContext as StillNoteApp).projectWidgets.forget(appWidgetIds)
    }
}

/** Which project each placed [ProjectWidget] shows, by the widget's id. It stays on the phone. */
class ProjectWidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("project_widgets", Context.MODE_PRIVATE)
    private val chosen = MutableStateFlow(
        prefs.all.mapNotNull { (key, value) ->
            val id = key.removePrefix(PREFIX).toIntOrNull() ?: return@mapNotNull null
            (value as? String)?.let { id to it }
        }.toMap()
    )

    /** The project of the widget [widgetId], or null until one is picked. */
    fun project(widgetId: Int): Flow<String?> = chosen.map { it[widgetId] }.distinctUntilChanged()

    fun current(widgetId: Int): String? = chosen.value[widgetId]

    fun set(widgetId: Int, project: String) {
        prefs.edit { putString("$PREFIX$widgetId", project) }
        chosen.update { it + (widgetId to project) }
    }

    fun forget(widgetIds: IntArray) {
        prefs.edit { widgetIds.forEach { remove("$PREFIX$it") } }
        chosen.update { it - widgetIds.toSet() }
    }

    private companion object {
        const val PREFIX = "widget_"
    }
}
