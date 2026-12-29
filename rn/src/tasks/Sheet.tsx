import { DatePickerDialog, Host, TimePickerDialog } from '@expo/ui/jetpack-compose';
import { Check, Image as Picture, Mic, Plus, X } from 'lucide-react-native';
import { useEffect, useState, type ReactNode } from 'react';
import { Image, Pressable, Switch, TextInput, View, type TextInputProps } from 'react-native';
import { askVoice } from '../ask';
import { Tasks, type TaskDetail, type TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { Player } from '../editor/Voice';
import { Sheet } from '../refine/Sheet';
import { fmt, S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { Chip } from './Views';

const two = (n: number) => String(n).padStart(2, '0');
/** A day plus so many days, as `yyyy-mm-dd`, with no clock or zone in the way. */
const plus = (day: string, n: number) => new Date(Date.parse(day) + n * 86400000).toISOString().slice(0, 10);
const durations = [15, 30, 45, 60, 90, 120];
const repeats = [['daily', S.task_repeat_daily], ['weekdays', S.task_repeat_weekdays], ['weekly', S.task_repeat_weekly], ['monthly', S.task_repeat_monthly], ['yearly', S.task_repeat_yearly]] as const;

/** A field that owns its words. */
function Field({ id, ...rest }: { id: string } & TextInputProps) {
  const { colors } = useLook();
  return <TextInput testID={id} placeholderTextColor={colors.quiet} {...rest}
    style={[fonts.body, { color: colors.text, borderWidth: 1, borderColor: colors.line, borderRadius: radius.field, paddingHorizontal: space.l, paddingVertical: space.s }, rest.style]} />;
}
const Label = ({ children }: { children: string }) => <T kind="label" tone="quiet">{children}</T>;
const Chips = ({ id, children }: { id?: string; children: ReactNode }) => <View testID={id} collapsable={false} style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>{children}</View>;
function Toggle({ id, value, set, disabled }: { id: string; value: boolean; set(v: boolean): void; disabled?: boolean }) {
  const { colors } = useLook();
  return <Switch testID={id} value={value} disabled={disabled} onValueChange={set} trackColor={{ true: colors.accent, false: colors.line }} thumbColor={colors.text} />;
}
function Small({ id, label, press, children }: { id?: string; label: string; press(): void; children: ReactNode }) {
  return <Press testID={id} accessibilityLabel={label} onPress={press} style={{ borderRadius: radius.full }}>{children}</Press>;
}

export type SheetDone = { askReminders(): void; deleted(change: number): void };

/** Everything about one task. Save writes it all at once (and the alarm follows); comments are added as they are written. */
export function TaskSheet({ id, page, close, done }: { id: number; page: TasksPage; close(): void; done: SheetDone }) {
  const { colors } = useLook();
  const [d, setD] = useState<TaskDetail | null>(null);
  const [newLabel, setNewLabel] = useState(''); const [comment, setComment] = useState(''); const [commentRev, setCommentRev] = useState(0);
  const [repeatText, setRepeatText] = useState('');
  const [pick, setPick] = useState<'date' | 'deadline' | 'time' | null>(null);
  useEffect(() => { void Tasks.detail(id).then((found) => (found ? setD(found) : close())); }, [id]);
  // comments are written as they are made, so they follow the page; everything else is the person's until Save
  useEffect(() => { void Tasks.detail(id).then((f) => f && setD((old) => old && { ...old, comments: f.comments })); }, [page]);
  if (!d) return null;
  const patch = (p: Partial<TaskDetail>) => setD((old) => old && { ...old, ...p });
  const built = (): TaskDetail => ({ ...d, labels: [...new Set([...d.labels, ...(newLabel.trim() ? [newLabel.trim()] : [])])] });
  const save = async () => { const r = await Tasks.save(built()); close(); if (r.askReminders) done.askReminders(); };
  const say = async () => { if (!(await askVoice())) return; await Tasks.save(built()); close(); Tasks.speakComment(id); };
  const addComment = () => { const t = comment.trim(); if (!t) return; void Tasks.comment(id, t); setComment(''); setCommentRev((n) => n + 1); };
  const attach = () => { void Tasks.attach(id, comment.trim()); setComment(''); setCommentRev((n) => n + 1); };
  const sub = (i: number, p: Partial<TaskDetail['subs'][number]>) => patch({ subs: d.subs.map((s, j) => (j === i ? { ...s, ...p } : s)) });

  const project = page.projects.find((p) => p.id === d.projectId);
  const sections = project?.sections ?? [];
  const names = [...new Set([...page.labels.map((l) => l.name), ...d.labels])];
  const day = d.day;
  const foot = <View style={{ flexDirection: 'row', gap: space.m, paddingHorizontal: space.xxl, paddingVertical: space.m }}>
    <Press testID="task-edit-delete" onPress={() => { void Tasks.remove(id).then((c) => done.deleted(c)); close(); }} style={{ flex: 1, borderRadius: radius.full, borderWidth: 1, borderColor: colors.line }}><T kind="label">{S.task_delete}</T></Press>
    <Press testID="task-edit-save" disabled={!d.title.trim()} accessibilityState={{ disabled: !d.title.trim() }} onPress={() => void save()} style={{ flex: 1, borderRadius: radius.full, backgroundColor: colors.accent, opacity: d.title.trim() ? 1 : 0.4 }}><T kind="label" style={{ color: colors.onAccent }}>{S.task_save}</T></Press>
  </View>;

  return (
    <Sheet id="task-edit-sheet" title="" close={close} foot={foot}>
      <Field id="task-edit-title" defaultValue={d.title} onChangeText={(title) => patch({ title })} placeholder={S.task_edit_title} multiline />
      <Field id="task-edit-detail" defaultValue={d.detail} onChangeText={(detail) => patch({ detail })} placeholder={S.task_edit_detail} multiline />

      <Label>{S.task_edit_steps}</Label>
      <View testID="task-edit-steps" collapsable={false} style={{ gap: space.xs }}>
        {d.subs.map((s, i) => <View key={s.id} style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
          <Pressable testID={`task-detail-sub-check-${i}`} accessibilityRole="checkbox" accessibilityState={{ checked: s.done }} accessibilityLabel={s.done ? S.tasks_uncheck : S.tasks_check} onPress={() => sub(i, { done: !s.done })} style={{ width: 48, height: 48, alignItems: 'center', justifyContent: 'center' }}>
            <View style={{ width: 22, height: 22, borderRadius: radius.full, borderWidth: 2, borderColor: colors.quiet, backgroundColor: s.done ? colors.quiet : undefined, alignItems: 'center', justifyContent: 'center' }}>{s.done && <Check size={14} color={colors.background} strokeWidth={3} />}</View>
          </Pressable>
          <Field id={`task-edit-step-${i}`} defaultValue={s.title} onChangeText={(title) => sub(i, { title })} style={{ flex: 1 }} />
          <Small label={S.task_edit_step_remove} press={() => patch({ subs: d.subs.filter((x) => x.id !== s.id) })}><X size={18} color={colors.quiet} /></Small>
        </View>)}
        <Press testID="task-edit-step-add" onPress={() => patch({ subs: [...d.subs, { id: Math.min(0, ...d.subs.map((s) => s.id)) - 1, title: '', done: false }] })} style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.s }}><Plus size={18} color={colors.quiet} /><T kind="label" tone="quiet">{S.task_edit_step_add}</T></Press>
      </View>

      <Label>{S.task_edit_due}</Label>
      <Chips id="task-edit-due">
        <Chip id="task-due-none" name={S.task_due_none} on={!day} press={() => patch({ day: null, time: null, remind: false, repeat: null })} />
        <Chip id="task-due-today" name={S.task_due_today} on={day === page.today} press={() => patch({ day: page.today })} />
        <Chip id="task-due-tomorrow" name={S.task_due_tomorrow} on={day === page.tomorrow} press={() => patch({ day: page.tomorrow })} />
        <Chip id="task-due-pick" name={S.task_due_pick} on={!!day && day !== page.today && day !== page.tomorrow} press={() => setPick('date')} />
      </Chips>
      {day && <>
        <T kind="small" tone="quiet">{`${Tasks.dayLabel(day)}${d.time ? `  ${d.time}` : ''}`}</T>
        <Chips>
          <Chip id="task-time-none" name={S.task_time_none} on={!d.time} press={() => patch({ time: null })} />
          <Chip id="task-time-nine" name={S.task_time_nine} on={d.time === '09:00'} press={() => patch({ time: '09:00' })} />
          <Chip id="task-time-pick" name={S.task_time_pick} on={!!d.time && d.time !== '09:00'} press={() => setPick('time')} />
        </Chips>
      </>}

      <Label>{S.task_edit_deadline}</Label>
      <Chips>
        <Chip id="task-detail-deadline-none" name={S.task_due_none} on={!d.deadline} press={() => patch({ deadline: null })} />
        <Chip id="task-detail-deadline" name={d.deadline ? Tasks.dayLabel(d.deadline) : S.task_due_pick} on={!!d.deadline} press={() => setPick('deadline')} />
      </Chips>

      <Label>{S.task_edit_duration}</Label>
      <Chips>
        <Chip id="task-detail-duration-none" name={S.task_priority_none} on={d.duration == null} press={() => patch({ duration: null })} />
        {[...new Set([...durations, ...(d.duration != null ? [d.duration] : [])])].sort((a, b) => a - b).map((m) => <Chip key={m} id={`task-detail-duration-${m}`} name={`${m} min`} on={d.duration === m} press={() => patch({ duration: m })} />)}
      </Chips>

      <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 48 }}>
        <View style={{ flex: 1 }}>
          <T>{S.task_edit_reminder}</T>
          {!day ? <T kind="small" tone="quiet">{S.task_reminder_needs_date}</T> : d.remind && !page.exactAlarms && <T testID="task-edit-late" kind="small" tone="quiet">{S.task_reminder_late}</T>}
        </View>
        <Toggle id="task-edit-reminder" value={d.remind && !!day} disabled={!day} set={(remind) => patch({ remind })} />
      </View>
      {d.reminders.map((r, i) => <View key={i} style={{ flexDirection: 'row', alignItems: 'center' }}>
        <T kind="small" tone="quiet" style={{ flex: 1 }}>{r.label}</T>
        <Small id={`task-detail-reminder-remove-${i}`} label={S.task_edit_reminder_remove} press={() => patch({ reminders: d.reminders.filter((_, j) => j !== i) })}><X size={18} color={colors.quiet} /></Small>
      </View>)}
      {day && <Chips>{[10, 30, 60, 1440].map((m) => <Press key={m} testID={`task-detail-reminder-add-${m}`} onPress={() => d.reminders.some((r) => r.offset === m) || patch({ reminders: [...d.reminders, { at: null, offset: m, label: fmt(S.task_reminder_before, m) }] })}><T kind="label" tone="accent">{fmt(S.task_reminder_add, m)}</T></Press>)}</Chips>}

      <Label>{S.task_edit_repeat}</Label>
      <Chips id="task-edit-repeat">
        <Chip id="task-repeat-none" name={S.task_repeat_none} on={!d.repeat} disabled={!day} press={() => patch({ repeat: null })} />
        {repeats.map(([k, name]) => <Chip key={k} id={`task-repeat-${k}`} name={name} on={d.repeat === k} disabled={!day} press={() => patch({ repeat: k })} />)}
      </Chips>
      {day && <>
        {/* any other rule is typed as it would be said: "every 2 weeks", "every last friday" */}
        <Field id="task-detail-repeat-text" defaultValue={repeatText} placeholder={S.task_edit_repeat_text} onChangeText={(t) => { setRepeatText(t); const r = Tasks.repeatOf(t); if (r) patch({ repeat: r.repeat, repeatFromDone: r.fromDone }); }} />
        {d.repeat && <>
          <T kind="small" tone="quiet">{d.repeat}</T>
          <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 48 }}>
            <T style={{ flex: 1 }}>{S.task_repeat_from_done}</T>
            <Toggle id="task-detail-from-done" value={d.repeatFromDone} set={(repeatFromDone) => patch({ repeatFromDone })} />
          </View>
        </>}
      </>}

      <Label>{S.task_edit_priority}</Label>
      <Chips id="task-edit-priority">
        <Chip id="task-priority-0" name={S.task_priority_none} on={d.priority === 0} press={() => patch({ priority: 0 })} />
        {/* the id is the stored weight; what is shown is p1 (highest) to p3 */}
        {[3, 2, 1].map((w) => <Chip key={w} id={`task-priority-${w}`} name={`P${4 - w}`} on={d.priority === w} press={() => patch({ priority: w })} />)}
      </Chips>

      <Label>{S.task_edit_project}</Label>
      <Chips>{page.projects.filter((p) => !p.archived || p.id === d.projectId).map((p) => <Chip key={p.id} id={`task-detail-project-${p.id}`} name={p.name} on={d.projectId === p.id} press={() => d.projectId !== p.id && patch({ projectId: p.id, sectionId: null })} />)}</Chips>
      {sections.length > 0 && <Chips>
        <Chip id="task-detail-section-none" name={S.task_section_none} on={!sections.some((s) => s.id === d.sectionId)} press={() => patch({ sectionId: null })} />
        {sections.map((s) => <Chip key={s.id} id={`task-detail-section-${s.id}`} name={s.name} on={d.sectionId === s.id} press={() => patch({ sectionId: s.id })} />)}
      </Chips>}

      <Label>{S.task_edit_labels}</Label>
      <Chips>{names.map((l) => <Chip key={l} id={`task-detail-label-${l}`} name={`@${l}`} on={d.labels.includes(l)} press={() => patch({ labels: d.labels.includes(l) ? d.labels.filter((x) => x !== l) : [...d.labels, l] })} />)}</Chips>
      <Field id="task-detail-label-new" defaultValue={newLabel} onChangeText={setNewLabel} placeholder={S.task_edit_label_new} />

      <Label>{S.task_edit_comments}</Label>
      {d.comments.map((c) => <View key={c.id} testID={`task-detail-comment-${c.id}`} collapsable={false} style={{ gap: space.xs }}>
        <View style={{ flexDirection: 'row', alignItems: 'center' }}>
          <T style={{ flex: 1 }}>{c.text}</T>
          <Small label={S.task_comment_remove} press={() => void Tasks.removeComment(c.id)}><X size={18} color={colors.quiet} /></Small>
        </View>
        {c.audio && <Player path={c.audio} />}
        {c.picture && <Image testID={`task-detail-comment-image-${c.id}`} accessibilityLabel={S.task_comment_image} source={{ uri: c.picture }} resizeMode="contain" style={{ height: 200 }} />}
      </View>)}
      <Field key={commentRev} id="task-detail-comment-field" onChangeText={setComment} placeholder={S.task_comment_new} multiline />
      <View style={{ flexDirection: 'row', justifyContent: 'flex-end' }}>
        <Small id="task-detail-comment-add" label={S.task_comment_add} press={addComment}><Plus size={20} color={colors.text} /></Small>
        <Small id="task-detail-comment-attach" label={S.task_comment_attach} press={attach}><Picture size={20} color={colors.text} /></Small>
        <Small id="task-detail-comment-mic" label={S.task_comment_speak} press={() => void say()}><Mic size={20} color={colors.text} /></Small>
      </View>

      <Press testID="task-detail-duplicate" onPress={() => { void Tasks.duplicate(id); close(); }} style={{ alignSelf: 'flex-start' }}><T kind="label" tone="accent">{S.task_duplicate}</T></Press>

      {pick && <Host matchContents>
        {pick === 'time' ? <TimePickerDialog initialDate={new Date(2026, 0, 1, Number(d.time?.slice(0, 2) ?? 9), Number(d.time?.slice(3) ?? 0)).toISOString()} confirmButtonLabel={S.task_ok} dismissButtonLabel={S.task_cancel}
          onDismissRequest={() => setPick(null)} onDateSelected={(at) => { patch({ time: `${two(at.getHours())}:${two(at.getMinutes())}` }); setPick(null); }} />
          : <DatePickerDialog initialDate={(pick === 'deadline' ? d.deadline : d.day) ?? page.today} confirmButtonLabel={S.task_ok} dismissButtonLabel={S.task_cancel}
            onDismissRequest={() => setPick(null)} onDateSelected={(at) => { const picked = at.toISOString().slice(0, 10); patch(pick === 'deadline' ? { deadline: picked } : { day: picked }); setPick(null); }} />}
      </Host>}
    </Sheet>
  );
}

/** The "when" menu of a swiped row. */
export function whenChoices(today: string) {
  return [['today', S.task_due_today, today], ['tomorrow', S.task_due_tomorrow, plus(today, 1)], ['saturday', S.task_due_weekend, null], ['next monday', S.task_due_next_week, null]] as const;
}
