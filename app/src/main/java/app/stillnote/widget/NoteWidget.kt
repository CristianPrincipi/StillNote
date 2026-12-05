package app.stillnote.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import app.stillnote.LaunchRequest
import app.stillnote.StillNoteApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * A post-it of open tasks on the home screen (DESIGN.md §4.7). The note is one drawn image;
 * invisible tap areas over it complete a task, open one to change it, add one, or open the app.
 */
abstract class NoteWidget : GlanceAppWidget() {
    // Each size the launcher lays the widget out at gets its own drawing. Some launchers then
    // shrink the whole view to fit small cells (OnePlus's lays out 148 dp and shows about 110);
    // the drawing and its tap areas shrink together.
    override val sizeMode: SizeMode = SizeMode.Exact

    /** What the widget [id] shows, kept current. */
    abstract suspend fun notes(app: StillNoteApp, id: GlanceId): Flow<WidgetNote>

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val notes = notes(context.applicationContext as StillNoteApp, id)
        val first = notes.first()
        val painter = WidgetPainter(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val note by notes.collectAsState(first)
            val size = LocalSize.current
            DrawnNote(remember(note, size) { painter.paint(note, size) }, size, widgetId)
        }
    }
}

/** Redraws every widget on the home screen. */
suspend fun updateWidgets(context: Context) {
    TodayWidget().updateAll(context)
    ProjectWidget().updateAll(context)
}

@Composable
private fun DrawnNote(drawing: WidgetDrawing, size: DpSize, widgetId: Int) {
    val context = LocalContext.current
    // Centred in whatever room is left over, at exactly the size it was drawn for.
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(GlanceModifier.size(size.width, size.height)) {
            Image(
                provider = ImageProvider(drawing.bitmap),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            // Glance has no absolute placement, so each area is padded into place on its own layer.
            for (area in drawing.areas) {
                Box(GlanceModifier.fillMaxSize().padding(start = area.left, top = area.top)) {
                    Box(
                        GlanceModifier
                            .size(area.width, area.height)
                            .clickable(area.tap.action(context, widgetId))
                            .semantics { contentDescription = area.label },
                    ) {}
                }
            }
        }
    }
}

private fun WidgetTap.action(context: Context, widgetId: Int): Action = when (this) {
    WidgetTap.OpenToday -> actionStartActivity(LaunchRequest.Today.intent(context))
    WidgetTap.OpenProjects -> actionStartActivity(LaunchRequest.Projects.intent(context))
    WidgetTap.PickProject -> actionStartActivity(ProjectWidgetSetupActivity.intent(context, widgetId))
    is WidgetTap.NewTask -> actionStartActivity(LaunchRequest.NewTask(project).intent(context))
    is WidgetTap.Edit -> actionStartActivity(LaunchRequest.EditTask(taskId).intent(context))
    is WidgetTap.Complete -> actionRunCallback<CompleteTask>(actionParametersOf(CompleteTask.TaskId to taskId))
}

/** Ticks a task off from its row; it leaves the widgets once they are drawn again. */
class CompleteTask : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskId] ?: return
        (context.applicationContext as StillNoteApp).tasks.setDone(id, true)
        // A task can be on a Today widget and on its project's at once.
        updateWidgets(context)
    }

    companion object {
        val TaskId = ActionParameters.Key<String>("task")
    }
}
