# Todoist parity

One row per Todoist feature. `done` rows carry the sentence that drives it, what must be true afterwards (read by `TodoistParityTest`
against the board in that test; clock Wed 2026-12-16 10:00 Asia/Dhaka) and the test that covers it. `out of scope` rows are the agreed list;
each is also in `docs/plans/0.8-missing.md`.

Effects: `added=T`, `gone=T`, `done=T`, `open=T`, `T.field=value` (priority is the stored weight: 3 is p1), `T~label`, `project=N`, `no-project=N`,
`section=N`, `label=N`, `filter=N`, `view=key`, `answer~text`, `undo=true`, `pref.name=value`, `comments:T=n`, `subtasks:T=n`, `template=N`.
Several effects are separated by `;`.

| id | Feature | Status | Say | Effect | Test |
|---|---|---|---|---|---|
| quick-add | Add a task, with a date | done | add a task to buy milk tomorrow | added=Buy milk; Buy milk.due=2026-12-17 | TodoistParityTest.every_done_row_does_what_it_says |
| nl-dates | Natural language dates and times | done | add a task to call the bank next friday at 4 pm | added=Call the bank; Call the bank.time=16:00 | TodoistParityTest.every_done_row_does_what_it_says |
| quick-add-marks | #project, @label, priority in one sentence | done | add book flights to project Work label travel priority 1 | Book flights.project=Work; Book flights~travel; Book flights.priority=3 | QuickAddTest.typed_marks_are_read_and_taken_out_of_the_title |
| complete | Complete a task | done | mark call mom as done | done=Call mom | TasksParityRnTest.complete_and_undo |
| reopen | Reopen a completed task | done | reopen pay rent | open=Pay rent | TodoistParityTest.every_done_row_does_what_it_says |
| delete | Delete a task | done | delete the task water the plants | gone=Water the plants | VoiceGrammarTest.a_task_is_deleted_by_voice |
| rename | Edit a task's title | done | rename call mom to call dad | added=Call dad; gone=Call mom | TasksParityRnTest.edit_a_task |
| description | Task description | done | add a note to call mom: ask about the visit | Call mom.detail=Ask about the visit | VoiceGrammarTest.the_new_frames_read_as_edits |
| reschedule | Reschedule | done | move call mom to friday | Call mom.due=2026-12-18 | VoiceGrammarTest.a_task_is_moved_to_a_day_by_voice |
| priority | Priorities p1 to p4 | done | make call mom priority 1 | Call mom.priority=3 | TaskEngineTest.priorities_and_labels |
| subtasks | Sub-tasks | done | add a sub-task to call mom: find the number | subtasks:Call mom=1 | TasksParityRnTest.a_sub_task_and_a_comment |
| comments | Comments, typed or spoken (audio kept) | done | comment on call mom: she is away till five | comments:Call mom=1 | TasksParityRnTest.a_sub_task_and_a_comment |
| labels | Labels | done | label call mom as family | Call mom~family; label=family | TaskEngineTest.priorities_and_labels |
| label-manage | Create, colour, favourite and delete labels | done | create a label called errands | label=errands | VoiceGrammarTest.projects_sections_and_labels |
| deadline | Deadlines | done | set the deadline of call mom to friday | Call mom.deadline=2026-12-18 | RecurrenceTest.deadlines_and_durations |
| duration | Durations | done | call mom takes 30 minutes | Call mom.duration=30 | RecurrenceTest.deadlines_and_durations |
| recurring | Recurring dates, including every! and weekday lists | done | make water the plants repeat every 3 days | Water the plants.repeat=every 3 days | RecurrenceTest.rules_move_to_the_next_day |
| reminders | Reminders, at a time or before | done | remind me 30 minutes before call mom | Call mom.reminders=1 | RecurrenceTest.reminders_before_the_due_time |
| move-project | Move between projects | done | move call mom to project Work | Call mom.project=Work | TaskEngineTest.moving_and_sections |
| sections | Sections | done | create a section called Later in project Work | section=Later | TaskEngineTest.moving_and_sections |
| move-section | Move between sections | done | move send report to section Doing | Send report.section=Doing | TasksParityRnTest.board_move |
| projects | Projects and sub-projects | done | create a project called Garden under Work | project=Garden; view=project | VoiceGrammarTest.projects_sections_and_labels |
| project-archive | Archive and delete projects | done | archive project Work | archived=Work | VoiceGrammarTest.projects_sections_and_labels |
| project-colour | Project colours | done | colour project Work blue | pref.color:Work=blue | VoiceGrammarTest.projects_sections_and_labels |
| favorites | Favourites | done | favourite project Work | pref.favorite:Work=true | VoiceGrammarTest.projects_sections_and_labels |
| board | Board layout | done | show project Work as a board | pref.layout:Work=board | TasksParityRnTest.board_move |
| inbox | Inbox | done | show inbox | view=project:1 | VoiceGrammarTest.navigation |
| today | Today view | done | show today | view=today | TasksParityRnTest.filter_view |
| upcoming | Upcoming view (week strip, calendar events opt-in) | done | show upcoming | view=upcoming | VoiceGrammarTest.navigation |
| whats-due | Ask what is due | done | what's due today | answer~due today | VoiceGrammarTest.navigation |
| overdue | Reschedule all overdue | done | reschedule all overdue to tomorrow | Send report.due=2026-12-17 | TasksParityRnTest.reschedule_overdue |
| filters | Filter queries | done | show filter p1 & today | view=filter:p1 & today | FilterTest.queries |
| saved-filters | Saved filters | done | create a filter called urgent for p1 & today | filter=urgent | VoiceGrammarTest.projects_sections_and_labels |
| search | Search | done | search my tasks for report | view=search:report | FilterTest.queries |
| sort-group | Sort and group | done | sort by priority | pref.sort=priority | VoiceGrammarTest.navigation |
| reorder | Manual order | done | move water the plants to the top | Water the plants.sort=1 | TaskEngineTest.moving_and_sections |
| duplicate | Duplicate | done | duplicate call mom | count=Call mom:2 | TaskEngineTest.duplicate_and_undo |
| undo | Undo | done | undo | undo=true | TasksParityRnTest.complete_and_undo |
| completed | Completed tasks and activity log | done | show completed | view=completed | TaskEngineTest.completing_counts |
| karma | Karma, goals, streaks | done | set my daily goal to 8 tasks | pref.dailyGoal=8 | KarmaTest.points_goals_and_streaks |
| vacation | Vacation mode and days off | done | turn on vacation mode | pref.vacation=true | KarmaTest.points_goals_and_streaks |
| templates | Project templates | done | save Work project as a template | template=Work | TaskEngineTest.templates |
| widget | Home-screen widget (Today) | done | add a task to water the roses today | Water the roses.due=2026-12-16 | TasksWidgetTest.lists_today_and_overdue |
| calendar-layout | Calendar layout for a project | done | show project Work as a calendar | pref.layout:Work=calendar | TasksParityRnTest.calendar_layout |
| attachments | A picture on a comment (picked by tap) | done | comment on call mom: here is the photo | comments:Call mom=1 | TasksParityRnTest.a_picture_on_a_comment |
| sharing | Sharing, assigning and collaborators | out of scope: everything stays on this phone, no accounts | | | |
| sync | Cloud sync | out of scope: no server | | | |
| integrations | Integrations (Gmail, Slack, calendar write) | out of scope: no accounts or network services | | | |
| email-to-task | Email a task in | out of scope: needs a server | | | |
| location-reminders | Location reminders | out of scope: talkto asks for no location | | | |
| workspaces | Workspaces and teams | out of scope: one person, one phone | | | |
