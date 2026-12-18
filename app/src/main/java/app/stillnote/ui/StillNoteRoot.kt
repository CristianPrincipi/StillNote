package app.stillnote.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.stillnote.LaunchRequest
import app.stillnote.StillNoteApp
import app.stillnote.data.Palette
import app.stillnote.reminders.notificationsAllowed
import app.stillnote.ui.calendar.CalendarScreen
import app.stillnote.ui.components.BottomNav
import app.stillnote.ui.components.Tab
import app.stillnote.ui.newtask.NewTaskViewModel
import app.stillnote.ui.newtask.NoteSheetOverlay
import app.stillnote.ui.projects.NewProjectSheet
import app.stillnote.ui.projects.ProjectSheet
import app.stillnote.ui.projects.ProjectsScreen
import app.stillnote.ui.projects.ProjectsViewModel
import app.stillnote.ui.settings.SettingsScreen
import app.stillnote.ui.settings.SettingsViewModel
import app.stillnote.ui.setup.SetupFlow
import app.stillnote.ui.setup.SetupViewModel
import app.stillnote.ui.theme.LocalHandFont
import app.stillnote.ui.theme.LocalInk
import app.stillnote.ui.theme.LocalPage
import app.stillnote.ui.theme.family
import app.stillnote.ui.theme.page
import app.stillnote.ui.today.TodayScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * The whole app: the first-run flow until it has been finished once, then three tabs with
 * Tasks as home, Settings as a sub-page, and the new-task note and new-project card on top.
 */
@Composable
fun StillNoteRoot(launchRequest: MutableStateFlow<LaunchRequest?>) {
    val app = LocalContext.current.applicationContext as StillNoteApp
    val settings: SettingsViewModel = viewModel(factory = StillViewModels)
    val setup: SetupViewModel = viewModel(factory = StillViewModels)
    val handFont by settings.handFont.collectAsStateWithLifecycle()
    val palette by settings.palette.collectAsStateWithLifecycle()
    val setupDone by app.settings.setupDone.collectAsStateWithLifecycle(initialValue = null)
    val page = (palette ?: Palette.Canary).page

    Box(Modifier.fillMaxSize().background(page.ground)) {
        // Wait for the saved choices, so the app never flashes the wrong face, page or screen.
        val font = handFont ?: return@Box
        if (palette == null) return@Box
        val firstRun = !(setupDone ?: return@Box) && !app.demo
        CompositionLocalProvider(LocalHandFont provides font.family, LocalPage provides page, LocalInk provides page.ink) {
            if (firstRun) SetupFlow(setup, onDone = {}) else MainScreens(settings, setup, launchRequest)
        }
    }
}

@Composable
private fun MainScreens(settings: SettingsViewModel, setup: SetupViewModel, launchRequest: MutableStateFlow<LaunchRequest?>) {
    val newTask: NewTaskViewModel = viewModel(factory = StillViewModels)
    val projects: ProjectsViewModel = viewModel(factory = StillViewModels)
    val draft by newTask.draft.collectAsStateWithLifecycle()
    val database by settings.database.collectAsStateWithLifecycle()

    // Right after the first task that will remind is saved, Android is asked for permission to
    // notify, once. After that, Settings → Reminders says when notifications are off.
    val context = LocalContext.current
    val askNotifications by newTask.askNotifications.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(askNotifications) {
        if (!askNotifications) return@LaunchedEffect
        newTask.notificationsAsked()
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed(context) && !settings.notificationsAsked.first()) {
            settings.markNotificationsAsked()
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.Tasks) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var connecting by rememberSaveable { mutableStateOf(false) }
    var addMenuOpen by rememberSaveable { mutableStateOf(false) }
    var newProjectOpen by rememberSaveable { mutableStateOf(false) }
    var openProject by rememberSaveable { mutableStateOf<String?>(null) }
    val sheetOpen = draft != null || newProjectOpen || openProject != null

    // A widget's header and "+N more" open Today, or Projects from a project's widget. Its "+" opens
    // the note, on the widget's project if it has one, and a row opens its task in the note to change
    // it, unless a note is already being written.
    val request by launchRequest.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        val asked = request ?: return@LaunchedEffect
        tab = if (asked == LaunchRequest.Projects) Tab.Projects else Tab.Tasks
        settingsOpen = false
        addMenuOpen = false
        newProjectOpen = false
        openProject = null
        when (asked) {
            LaunchRequest.Today, LaunchRequest.Projects -> Unit
            is LaunchRequest.NewTask -> if (newTask.draft.value == null) newTask.open(asked.project)
            is LaunchRequest.EditTask -> newTask.openToEdit(asked.taskId)
        }
        launchRequest.value = null
    }

    BackHandler(enabled = sheetOpen || addMenuOpen || settingsOpen || tab != Tab.Tasks) {
        when {
            draft?.dialog != null -> newTask.closeDialog()
            draft != null -> newTask.dismiss()
            newProjectOpen -> newProjectOpen = false
            openProject != null -> openProject = null
            addMenuOpen -> addMenuOpen = false
            settingsOpen -> settingsOpen = false
            else -> tab = Tab.Tasks
        }
    }

    val behindSheet = if (sheetOpen) Modifier.blur(1.5.dp).clearAndSetSemantics {} else Modifier
    Box(Modifier.fillMaxSize().then(behindSheet)) {
        when {
            // Settings reuses setup's two Notion steps to connect or to change database.
            connecting -> SetupFlow(setup, onDone = {
                connecting = false
                settings.reload()
            })
            settingsOpen -> SettingsScreen(
                viewModel = settings,
                onBack = { settingsOpen = false },
                onConnectNotion = {
                    setup.startFromSettings()
                    connecting = true
                },
            )
            else -> Column {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        Tab.Calendar -> CalendarScreen(viewModel(factory = StillViewModels), onEditTask = { newTask.openToEdit(it) })
                        Tab.Tasks -> TodayScreen(
                            viewModel = viewModel(factory = StillViewModels),
                            onOpenSettings = { settingsOpen = true },
                            onAddTask = newTask::open,
                            onEditTask = { newTask.openToEdit(it) },
                        )
                        Tab.Projects -> ProjectsScreen(
                            viewModel = projects,
                            menuOpen = addMenuOpen,
                            onMenuToggle = { addMenuOpen = !addMenuOpen },
                            onNewTask = { project ->
                                addMenuOpen = false
                                newTask.openForProject(project)
                            },
                            onNewProject = {
                                addMenuOpen = false
                                newProjectOpen = true
                            },
                            onEditTask = { newTask.openToEdit(it) },
                            onOpenProject = { openProject = it.name },
                        )
                    }
                }
                BottomNav(
                    current = tab,
                    onSelect = { tab = it },
                    onDismissDim = if (addMenuOpen && tab == Tab.Projects) ({ addMenuOpen = false }) else null,
                )
            }
        }
    }
    draft?.let { NoteSheetOverlay(it, newTask) }
    if (newProjectOpen) {
        NewProjectSheet(
            synced = database != null,
            onCreate = { name ->
                projects.create(name)
                newProjectOpen = false
            },
            onDismiss = { newProjectOpen = false },
        )
    }
    openProject?.let { name ->
        // The sheet follows the card: once the project is archived or deleted, it closes.
        val shown by projects.state.collectAsStateWithLifecycle()
        val project = shown.projects.firstOrNull { it.name == name }
        if (project == null) {
            if (shown.loaded) LaunchedEffect(Unit) { openProject = null }
        } else {
            ProjectSheet(
                project = project,
                onArchive = {
                    projects.archive(name)
                    openProject = null
                },
                onDelete = {
                    projects.delete(name)
                    openProject = null
                },
                onDismiss = { openProject = null },
            )
        }
    }
}
