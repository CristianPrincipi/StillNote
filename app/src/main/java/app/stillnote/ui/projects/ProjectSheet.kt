package app.stillnote.ui.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.stillnote.data.Project
import app.stillnote.data.ProjectFate
import app.stillnote.ui.components.HandText
import app.stillnote.ui.components.LabelButton
import app.stillnote.ui.components.MonoText
import app.stillnote.ui.components.Shadows
import app.stillnote.ui.components.Tape
import app.stillnote.ui.components.cardHeader
import app.stillnote.ui.components.paperShadow
import app.stillnote.ui.components.ruledPaper
import app.stillnote.ui.theme.OnPaper
import app.stillnote.ui.theme.StillColors

/**
 * The card a project's header opens (DESIGN.md §4.5): its name and counts, and the one thing
 * that can be done with it, archiving or deleting, or why neither can. Outside it, Cancel and
 * Back close it unchanged.
 */
@Composable
fun ProjectSheet(project: Project, onArchive: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(StillColors.scrim)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                .semantics { contentDescription = "Close" },
        )
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .padding(start = 24.dp, top = 200.dp, end = 24.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .rotate(-1f)
                    .paperShadow(shape, Shadows.note)
                    .semantics { paneTitle = project.name },
            ) {
                OnPaper {
                    Column(Modifier.clip(shape).ruledPaper(every = 24.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .cardHeader()
                                .padding(start = 20.dp, top = 26.dp, end = 18.dp, bottom = 9.2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            MonoText("PROJECT", 11f, letterSpacing = 0.16.em)
                            HandText(project.name, 32f, weight = FontWeight.Bold, lineHeight = 1.25f, maxLines = 2)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, top = 14.dp, end = 18.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MonoText(counts(project), 11.5f, color = StillColors.ink2, letterSpacing = 0.04.em)
                            HandText(explanation(project), 18f, color = StillColors.ink3, lineHeight = 24f / 18f)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                when (project.fate) {
                                    ProjectFate.Archive -> LabelButton("Archive project", onArchive)
                                    ProjectFate.Delete -> LabelButton("Delete project", onDelete)
                                    else -> Unit
                                }
                                Spacer(Modifier.weight(1f))
                                LabelButton("Cancel", onDismiss)
                            }
                        }
                    }
                }
                Tape(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-14).dp),
                    color = StillColors.paper.copy(alpha = 0.75f),
                    tilt = 2f,
                )
            }
        }
    }
}

/** "2 open · 5 done · Secondario", with "· paused" for a paused project. */
internal fun counts(project: Project): String = buildString {
    append("${project.open.size} open · ${project.done} done")
    project.group?.let { append(" · $it") }
    if (project.paused) append(" · paused")
}

/** What the sheet says under the counts: what happens to the project, or why nothing can. */
internal fun explanation(project: Project): String = when (project.fate) {
    ProjectFate.Delete -> "It only exists on this phone."
    ProjectFate.HasTasks -> "It has tasks. Move them to another project to delete it."
    ProjectFate.Archive -> archiveWarning(project.open.size, project.open.count { it.date == null })
    ProjectFate.NotInRegistry -> "Add it to the registry in Notion to archive it."
    ProjectFate.NoArchivedOption -> "To archive it, give the registry's status an Archived option in Notion."
    ProjectFate.NoRegistry -> "To archive it, set up a project registry with a status: Settings › Change database or fields."
}

/** Archiving keeps the open tasks in Notion; the undated ones then show nowhere. */
internal fun archiveWarning(open: Int, undated: Int): String {
    if (open == 0) return "It stays in Notion, archived. Set it back to active there to see it again."
    val tasks = if (open == 1) "1 open task stays" else "$open open tasks stay"
    return when (undated) {
        0 -> "$tasks in Notion and still ${if (open == 1) "shows" else "show"} on Today and Calendar."
        1 -> "$tasks in Notion; ${if (open == 1) "it has" else "1 has"} no date and won't show anywhere."
        open -> "$tasks in Notion; they have no date and won't show anywhere."
        else -> "$tasks in Notion; $undated have no date and won't show anywhere."
    }
}
