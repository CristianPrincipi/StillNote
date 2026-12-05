package app.stillnote

import android.content.Context
import android.content.Intent
import android.net.Uri

/** What a tap on the widget or a notification asks the app to show. */
sealed interface LaunchRequest {
    data object Today : LaunchRequest
    data object Projects : LaunchRequest

    /** The new-task note, on [project] when there is one. */
    data class NewTask(val project: String? = null) : LaunchRequest

    /** The task in the note, to change it. */
    data class EditTask(val taskId: String) : LaunchRequest

    /** Brings the running app forward, or starts it, with this request. */
    fun intent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .setAction(
            when (this) {
                Today -> TODAY
                Projects -> PROJECTS
                is NewTask -> NEW_TASK
                is EditTask -> EDIT_TASK
            }
        )
        // The task or project goes in the data, which also keeps each PendingIntent apart from the others'.
        .setData(
            when (this) {
                is EditTask -> Uri.Builder().scheme("stillnote").authority("task").appendPath(taskId).build()
                is NewTask -> project?.let { Uri.Builder().scheme("stillnote").authority("project").appendPath(it).build() }
                else -> null
            }
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    companion object {
        private const val TODAY = "app.stillnote.action.TODAY"
        private const val PROJECTS = "app.stillnote.action.PROJECTS"
        private const val NEW_TASK = "app.stillnote.action.NEW_TASK"
        private const val EDIT_TASK = "app.stillnote.action.EDIT_TASK"

        fun from(intent: Intent?): LaunchRequest? = when (intent?.action) {
            TODAY -> Today
            PROJECTS -> Projects
            NEW_TASK -> NewTask(intent.data?.lastPathSegment)
            EDIT_TASK -> intent.data?.lastPathSegment?.let(::EditTask)
            else -> null
        }
    }
}
