package app.talkto.model

/**
 * A to-do. Times are epoch milliseconds. [dueHasTime] is false for an all-day date. [remindAt] is set only when the person asked for a reminder:
 * a due date alone never makes one. [repeat] is `daily`, `weekdays`, `weekly` or `monthly`.
 */
data class Task(
    val id: Long = 0,
    val title: String,
    val detail: String = "",
    val steps: List<String> = emptyList(),
    val dueAt: Long? = null,
    val dueHasTime: Boolean = false,
    val remindAt: Long? = null,
    val repeat: String? = null,
    val priority: Int = 0,
    val doneAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sourceDictationId: Long? = null,
    val sort: Int = 0,
) {
    val done get() = doneAt != null
}
