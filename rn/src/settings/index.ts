import { CircleDot, Info, Keyboard, ListTodo, Mic, NotebookPen, Palette, Shield, Smile, Sparkles } from 'lucide-react-native';
import { S } from '../strings';

/** The ten pages, in the order of the list. */
export const cats = [
  ['appearance', S.settings_appearance, Palette], ['voice', S.settings_cat_voice, Mic], ['emotion', S.settings_emotion, Smile], ['cleanup', S.settings_cleanup, Sparkles],
  ['bubble', S.settings_cat_bubble, CircleDot], ['keyboard', S.settings_cat_keyboard, Keyboard], ['notetaker', S.meetings_title, NotebookPen], ['tasks', S.settings_cat_tasks, ListTodo],
  ['privacy', S.settings_cat_privacy, Shield], ['about', S.settings_cat_about, Info],
] as const;
export type Cat = (typeof cats)[number][0];
export const catTitle = (id: string) => cats.find((c) => c[0] === id)?.[1] ?? '';

/** What the search finds: each setting's name and the page it is on. A new setting goes here too. */
const entries: [keyof typeof S, Cat][] = [
  ['settings_mode', 'appearance'], ['settings_theme', 'appearance'], ['settings_colour', 'appearance'], ['settings_dynamic', 'appearance'], ['settings_amoled', 'appearance'], ['settings_animation', 'appearance'],
  ['settings_language', 'voice'], ['settings_speed_title', 'voice'], ['settings_backend', 'voice'], ['settings_mic', 'voice'], ['settings_auto_title', 'voice'],
  ['settings_emotion', 'emotion'], ['settings_cleanup', 'cleanup'],
  ['settings_bubble', 'bubble'], ['bubble_size', 'bubble'], ['bubble_type_into_field', 'bubble'], ['settings_keepalive', 'bubble'],
  ['settings_keyboard', 'keyboard'], ['keyboard_colour', 'keyboard'],
  ['tasks_settings_allday', 'tasks'], ['tasks_settings_snooze_short', 'tasks'], ['tasks_settings_snooze_long', 'tasks'], ['tasks_settings_alarms', 'tasks'],
  ['meeting_set_language', 'notetaker'], ['meeting_set_summary_language', 'notetaker'], ['meeting_set_when', 'notetaker'], ['meeting_set_better', 'notetaker'], ['meeting_set_keep_free', 'notetaker'],
  ['meeting_set_detect', 'notetaker'], ['meeting_set_calendar', 'notetaker'], ['meeting_set_calls', 'notetaker'], ['meeting_set_audio', 'notetaker'],
  ['settings_export', 'privacy'], ['settings_privacy', 'privacy'],
];
export function search(query: string) {
  const q = query.trim().toLowerCase();
  return entries.map(([key, cat]) => ({ key, cat, name: String(S[key]) })).filter((e) => e.name.toLowerCase().includes(q) || catTitle(e.cat).toLowerCase().includes(q));
}
