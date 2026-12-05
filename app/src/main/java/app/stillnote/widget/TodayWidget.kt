package app.stillnote.widget

import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import app.stillnote.StillNoteApp
import kotlinx.coroutines.flow.Flow

/** Today's open tasks on a post-it on the home screen (DESIGN.md §4.7). */
class TodayWidget : NoteWidget() {
    override suspend fun notes(app: StillNoteApp, id: GlanceId): Flow<WidgetNote> = app.widgetNotes()
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}
