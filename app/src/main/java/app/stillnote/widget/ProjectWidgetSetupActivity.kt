package app.stillnote.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.graphics.drawable.toDrawable
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.stillnote.StillNoteApp
import app.stillnote.data.Project
import app.stillnote.ui.components.BackLink
import app.stillnote.ui.components.HandText
import app.stillnote.ui.components.MonoText
import app.stillnote.ui.components.PaperPage
import app.stillnote.ui.components.PrimaryPill
import app.stillnote.ui.components.RadioRow
import app.stillnote.ui.components.StepHeader
import app.stillnote.ui.theme.LocalHandFont
import app.stillnote.ui.theme.LocalInk
import app.stillnote.ui.theme.LocalPage
import app.stillnote.ui.theme.Page
import app.stillnote.ui.theme.family
import app.stillnote.ui.theme.page
import kotlinx.coroutines.launch

/**
 * Picks the project a [ProjectWidget] shows: when the widget is placed, and from Android 12 when
 * it is held on the home screen. Leaving without a project doesn't place the widget.
 */
class ProjectWidgetSetupActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        // Until a project is saved, leaving takes the new widget away again.
        setResult(Activity.RESULT_CANCELED, result())

        val app = application as StillNoteApp
        val current = app.projectWidgets.current(widgetId)
        app.tasks.refreshProjects()
        setContent {
            val font by app.settings.handFont.collectAsStateWithLifecycle(initialValue = null)
            val palette by app.settings.palette.collectAsStateWithLifecycle(initialValue = null)
            val projects by app.tasks.observeProjects().collectAsStateWithLifecycle(initialValue = null)
            val features by app.tasks.features.collectAsStateWithLifecycle(initialValue = null)
            val page = palette?.page ?: return@setContent
            Box(Modifier.fillMaxSize().background(page.ground)) {
                CompositionLocalProvider(LocalHandFont provides (font ?: return@Box).family, LocalPage provides page, LocalInk provides page.ink) {
                    ProjectPicker(
                        projects = projects,
                        hasField = features?.projects != false,
                        initial = current,
                        again = current != null,
                        onBack = ::finish,
                        onDone = ::save,
                    )
                }
            }
            LaunchedEffect(page) { showPage(page) }
        }
    }

    private fun save(project: String) {
        val app = application as StillNoteApp
        app.projectWidgets.set(widgetId, project)
        lifecycleScope.launch {
            ProjectWidget().update(app, GlanceAppWidgetManager(app).getGlanceIdBy(widgetId))
            setResult(Activity.RESULT_OK, result())
            finish()
        }
    }

    private fun result() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)

    companion object {
        /** Opens the picker from a widget with no project yet: one placed by the app, or whose choice was lost. */
        fun intent(context: Context, widgetId: Int): Intent = Intent(context, ProjectWidgetSetupActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            // The widget's id in the data keeps each widget's PendingIntent apart from the others'.
            .setData(Uri.Builder().scheme("stillnote").authority("widget").appendPath(widgetId.toString()).build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun showPage(page: Page) {
        val bars = if (page.dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        window.setBackgroundDrawable(page.ground.toArgb().toDrawable())
    }
}

/** Setup's database step, for projects: one RadioRow each, and the pill that places the widget. */
@Composable
private fun ProjectPicker(
    projects: List<Project>?,
    hasField: Boolean,
    initial: String?,
    again: Boolean,
    onBack: () -> Unit,
    onDone: (String) -> Unit,
) {
    var chosen by rememberSaveable { mutableStateOf(initial) }
    val ink = LocalInk.current
    PaperPage {
        StepHeader(
            title = "Pick a project",
            intro = "The widget shows its open tasks, whatever their day. Hold the widget to pick another.",
            label = "HOME-SCREEN WIDGET",
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            projects.orEmpty().forEach { project ->
                RadioRow(
                    selected = project.name == chosen,
                    onPick = { chosen = project.name },
                    minHeight = 54.dp,
                    tilt = -0.5f,
                    dashed = true,
                ) {
                    HandText(project.name, 20f, maxLines = 1)
                    MonoText("${project.open.size} open · ${project.done} done", 11f, Modifier.padding(top = 1.dp), letterSpacing = 0.04.em, maxLines = 1)
                }
            }
            when {
                projects == null || projects.isNotEmpty() -> Unit
                !hasField -> HandText("This database has no project field.", 19f, color = ink.ink3)
                else -> {
                    HandText("No projects yet.", 19f, color = ink.ink3)
                    MonoText("Add one on the Projects page first.", 11f, Modifier.padding(top = 10.dp), lineHeight = 1.5f)
                }
            }
        }
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(start = 18.dp, top = 12.dp, end = 24.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackLink(onBack)
            val picked = chosen?.takeIf { name -> projects.orEmpty().any { it.name == name } }
            PrimaryPill(if (again) "Save" else "Place it", { picked?.let(onDone) }, enabled = picked != null)
        }
    }
}
