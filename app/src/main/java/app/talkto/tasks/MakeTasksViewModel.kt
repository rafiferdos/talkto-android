package app.talkto.tasks

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** "Make tasks" from a note or the Refine sheet: reads the text, saves the tasks and says what came out, so the caller can open the Tasks page. */
@HiltViewModel
class MakeTasksViewModel @Inject constructor(private val capture: TaskCapture) : ViewModel() {
    suspend fun make(text: String): TaskCapture.Status = capture.add(text, plain = false, edits = false)   // the words of a note never change the tasks that exist
}
