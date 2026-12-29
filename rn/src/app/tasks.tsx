import { DatePickerDialog, Host } from '@expo/ui/jetpack-compose';
import { FlashList } from '@shopify/flash-list';
import { router, useLocalSearchParams } from 'expo-router';
import { ArrowLeft, ChevronDown, ChevronUp } from 'lucide-react-native';
import { useEffect, useMemo, useRef, useState, type ReactElement } from 'react';
import { Keyboard, LayoutAnimation, ScrollView, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { askVoice } from '../ask';
import { Tasks, type Block, type TasksPage, type Which as Question } from '../bridge/tasks';
import { Voice, type VoiceState } from '../bridge/voice';
import { useLook } from '../design/look';
import { move, useReduced } from '../design/motion';
import { radius, space } from '../design/tokens';
import { OrbSpot } from '../orb/OrbLayer';
import { S } from '../strings';
import { Board, Draggable } from '../tasks/Board';
import { Filters, Search } from '../tasks/Filters';
import { Goals } from '../tasks/Goals';
import { Month } from '../tasks/Month';
import { Permission } from '../tasks/Permission';
import { ProjectHead, Projects } from '../tasks/Projects';
import { QuickAdd } from '../tasks/QuickAdd';
import { RecordingStage } from '../tasks/Recording';
import { Row, type RowActions } from '../tasks/Row';
import { TaskSheet, whenChoices, type SheetDone } from '../tasks/Sheet';
import { Heading, Link, More, Order } from '../tasks/Views';
import { Week } from '../tasks/Week';
import { Strip, Which, type Message } from '../tasks/Which';
import { Choices } from '../ui/Ask';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

type Item = { key: string; type: string; draw(): ReactElement };
const chips = [
  ['all', 'all', S.tasks_view_all], ['today', 'today', S.tasks_section_today], ['upcoming', 'upcoming', S.tasks_section_upcoming], ['projects', 'projects', S.tasks_view_projects],
  ['filters', 'filters', S.tasks_view_filters], ['search:', 'search', S.tasks_view_search], ['completed', 'completed', S.tasks_view_completed], ['productivity', 'productivity', S.tasks_view_productivity],
] as const;
/** The chip that is filled for a view: a project belongs to Projects, a label or a filter to Filters. */
const chipOf = (view: string) => view.startsWith('project:') ? 'projects' : /^(label|filter):/.test(view) ? 'filters' : view.split(':')[0]!;

export default function TasksScreen() {
  const { colors } = useLook(); const insets = useSafeAreaInsets(); const reduced = useReduced();
  const params = useLocalSearchParams<{ open?: string }>();
  const [page, setPage] = useState<TasksPage | null>(null);
  const [voice, setVoice] = useState<VoiceState & { forTasks?: boolean }>(() => Voice.current());
  const [message, setMessage] = useState<Message | null>(null);
  const [question, setQuestion] = useState<Question | null>(null);
  const [lit, setLit] = useState<number[]>([]);
  const [field, setField] = useState(''); const [fieldRev, setFieldRev] = useState(0);
  const [showDone, setShowDone] = useState(false);
  const [editing, setEditing] = useState<number | null>(null);
  const [when, setWhen] = useState<number | null>(null); const [picking, setPicking] = useState<number | null>(null);
  const [explain, setExplain] = useState(false);
  const [keyboard, setKeyboard] = useState(0);
  const list = useRef<any>(null); const shown = useRef(''); const calm = useRef(reduced); calm.current = reduced;

  useEffect(() => {
    const a = Tasks.addListener('tasks', (p) => {
      // rows that leave or move fold the others up
      const now = p.blocks.flatMap((b) => b.rows.map((r) => `${r.id}${r.done}`)).join();
      if (shown.current && now !== shown.current && !calm.current) { list.current?.prepareForLayoutAnimationRender(); LayoutAnimation.configureNext({ duration: 260, update: { type: 'spring', springDamping: move.damping / (2 * Math.sqrt(move.stiffness)) }, create: { type: 'easeInEaseOut', property: 'opacity' }, delete: { type: 'easeIn', property: 'opacity', duration: 160 } }); }
      shown.current = now; setPage(p);
    });
    const b = Voice.addListener('state', setVoice);
    const c = Keyboard.addListener('keyboardDidShow', (e) => setKeyboard(e.endCoordinates.height)), d = Keyboard.addListener('keyboardDidHide', () => setKeyboard(0));
    setVoice(Voice.current()); Tasks.open();
    return () => { a.remove(); b.remove(); c.remove(); d.remove(); };
  }, []);

  // a reminder's tap opens that task's sheet once: saving or closing it must not bring it back
  useEffect(() => { const id = Number(params.open); if (id > 0) { setEditing(id); router.setParams({ open: undefined }); } }, [params.open]);

  const status = page?.status; const seen = useRef(0);
  // the two reminder permissions are explained once, when the first reminder is made
  const ask = () => { setExplain(true); Tasks.explained(); };
  useEffect(() => {
    if (!status || status.kind === 'idle' || status.kind === 'finding' || status.serial === seen.current) return;
    seen.current = status.serial;
    if (status.kind === 'added') { setMessage({ text: status.text, tag: 'tasks-review', ms: 6000, change: status.change }); setLit(status.ids); }
    else if (status.kind === 'changed') {
      if (status.text) setMessage({ text: status.text, tag: status.answer ? 'tasks-answer' : 'tasks-review', ms: status.answer ? 8000 : 6000, change: status.change });
      setLit(status.ids); setQuestion(status.which);
    } else if (status.text) setMessage({ text: status.text, tag: status.kind === 'said' ? 'tasks-answer' : 'tasks-review', ms: status.kind === 'said' ? 8000 : 4000, change: null });
    void Tasks.dismiss();
    if ((status.kind === 'added' || status.kind === 'changed') && status.reminder && !page!.permissionExplained && page!.permissionMissing) ask();
  }, [status]);
  useEffect(() => { if (!lit.length) return; const t = setTimeout(() => setLit([]), 1600); return () => clearTimeout(t); }, [lit]);
  useEffect(() => { if (!message) return; const t = setTimeout(() => setMessage(null), message.ms); return () => clearTimeout(t); }, [message]);

  const undoable = (text: string, change: number) => { if (change >= 0) setMessage({ text, tag: 'tasks-snack', ms: 5000, change }); };
  const actions = useRef<RowActions>({
    tick: (id, done) => void Tasks.tick(id, done).then((c) => { if (done) undoable(S.tasks_completed, c); }),
    remove: (id) => void Tasks.remove(id).then((c) => undoable(S.tasks_deleted, c)),
    open: (id) => setEditing(id), when: (id) => setWhen(id),
  }).current;
  const later = (id: number, to: string) => void Tasks.reschedule(id, to).then((c) => undoable(S.tasks_rescheduled, c));
  const sheetDone: SheetDone = { askReminders: ask, deleted: (c) => undoable(S.tasks_deleted, c) };

  const recording = voice.kind === 'recording' && voice.forTasks ? voice : null;
  const finding = status?.kind === 'finding' || (voice.kind === 'transcribing' && !!voice.forTasks);
  const speak = async () => { if (await askVoice()) { Keyboard.dismiss(); Tasks.speak(); } };
  const add = () => { const t = field.trim(); if (!t) return; void Tasks.add(t); setField(''); setFieldRev((n) => n + 1); };

  const items = useMemo(() => {
    if (!page) return [];
    const out: Item[] = [];
    const node = (key: string, draw: () => ReactElement, type = key) => out.push({ key, type, draw });
    const rows = (b: Block) => b.rows.forEach((r) => node(`${b.key}-${r.id}`, () => <Row task={r} flash={lit.includes(r.id)} on={actions} />, 'row'));
    const head = (tag: string, title: string, count: number, inverse = false, press?: () => void, open?: boolean) => node(tag, () => (
      <Press testID={tag} disabled={!press} onPress={press} style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, paddingHorizontal: space.xl, marginTop: space.l }}>
        <T kind="title">{title}</T>
        <View style={inverse ? { paddingHorizontal: space.s, borderRadius: radius.full, backgroundColor: colors.inverse } : undefined}><T kind="small" tone={inverse ? 'onInverse' : 'quiet'}>{count}</T></View>
        <View style={{ flex: 1 }} />
        {press && (open ? <ChevronUp size={20} color={colors.quiet} /> : <ChevronDown size={20} color={colors.quiet} />)}
      </Press>
    ), 'head');
    if (page.view === 'all') {
      if (!page.blocks.length) node('empty', () => <NothingYet tryIt={(t) => { setField(t); setFieldRev((n) => n + 1); }} />);
      let upcoming = false;
      for (const b of page.blocks) {
        if (b.key.startsWith('day-')) {
          if (!upcoming) head('tasks-section-upcoming', S.tasks_section_upcoming, page.blocks.reduce((n, x) => n + (x.key.startsWith('day-') ? x.count : 0), 0));
          upcoming = true;
          node(b.key, () => <T kind="small" tone="quiet" style={{ paddingHorizontal: space.xl, paddingVertical: space.s }}>{b.title}</T>, 'day');
          rows(b);
        } else if (b.key === 'done') { head('tasks-section-done', b.title, b.count, false, () => setShowDone((v) => !v), showDone); if (showDone) rows(b); }
        else { head(`tasks-section-${b.key}`, b.title, b.count, b.key === 'overdue'); rows(b); }
      }
      return out;
    }
    const project = page.view.startsWith('project:') ? page.projects.find((p) => p.id === Number(page.view.slice(8))) : undefined;
    const blocks = () => {
      if (page.view !== 'completed') node('order', () => <Order sort={page.sort} group={page.group} />);
      if (page.blocks.every((b) => !b.rows.length && b.sectionId == null)) node('page-empty', () => <T testID="page-empty" tone="quiet" style={{ padding: space.xl }}>{S.tasks_page_empty}</T>);
      for (const b of page.blocks) {
        const tag = b.sectionId != null ? `section-${b.sectionId}` : `tasks-block-${b.key}`;
        if (b.title) node(tag, () => (
          <View testID={tag} collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, paddingLeft: space.xl, marginTop: space.m, minHeight: 48 }}>
            <T kind="title">{b.title}</T>
            <T kind="small" tone="quiet">{b.rows.length}</T>
            <View style={{ flex: 1 }} />
            {b.canReschedule && <Link id="tasks-reschedule-all" name={S.tasks_reschedule_all} accent press={() => void Tasks.org('RescheduleOverdue', [])} />}
            {b.sectionId != null && project && <More id={`section-menu-${b.sectionId}`} title={b.title} items={[[S.task_delete, () => void Tasks.org('DeleteSection', [b.title, project.name])]]} />}
          </View>
        ), 'head');
        for (const r of b.rows) node(`${b.key}-${r.id}`, () => {
          const row = <Row task={r} flash={lit.includes(r.id)} on={actions} />;
          if (!page.manual || r.done) return row;
          // one step is a row's height: across a section heading it moves there
          return <Draggable id={`task-grip-${r.id}`} label={`Reorder ${r.title}`} along="y" drop={(by) => { const n = Math.round(by / 58); if (n) void Tasks.move(r.id, n); }}>
            {(grip) => <View style={{ flexDirection: 'row', alignItems: 'center' }}
              accessibilityActions={[{ name: 'up', label: S.tasks_move_up }, { name: 'down', label: S.tasks_move_down }]} onAccessibilityAction={(e) => void Tasks.move(r.id, e.nativeEvent.actionName === 'up' ? -1 : 1)}>
              <View style={{ flex: 1 }}>{row}</View>{grip}
            </View>}
          </Draggable>;
        }, 'row');
      }
    };
    if (page.view === 'projects') node('projects', () => <Projects page={page} />);
    else if (page.view === 'filters') node('filters', () => <Filters page={page} />);
    else if (page.view === 'productivity') node('productivity', () => <Goals goals={page.goals!} />);
    else if (page.view.startsWith('search:')) { const q = page.view.slice(7); node('search', () => <Search query={q} />); if (q.trim()) blocks(); }
    else if (page.view === 'upcoming') { node('week', () => <Week page={page} />); blocks(); }
    else if (project) {
      node('project-head', () => <ProjectHead p={project} />);
      if (project.layout === 'board') node('board', () => <Board page={page} on={actions} />);
      else if (project.layout === 'calendar') node('month', () => <Month page={page} on={actions} />);
      else blocks();
    } else {
      blocks();
      if (page.view === 'completed' && page.activity?.length) {
        node('activity-head', () => <Heading>{S.tasks_activity}</Heading>);
        for (const a of page.activity) node(`activity-${a.id}`, () => <T testID={`activity-${a.id}`} kind="small" tone="quiet" style={{ paddingHorizontal: space.xl, paddingVertical: space.xs }}>{`${a.at}  ${a.kind}  ${a.title}`}</T>, 'activity');
      }
    }
    return out;
  }, [page, lit, showDone, colors]);

  return (
    <View testID="tasks-screen" collapsable={false} style={{ flex: 1, backgroundColor: colors.background, paddingTop: insets.top, marginBottom: keyboard }}>
      <FlashList ref={list} data={items} keyExtractor={(i) => i.key} getItemType={(i) => i.type} renderItem={({ item }) => item.draw()} keyboardShouldPersistTaps="handled"
        contentContainerStyle={{ paddingBottom: space.huge }}
        ListHeaderComponent={<View>
          <Press testID="tasks-back" accessibilityLabel={S.navigate_back} onPress={() => router.back()} style={{ alignSelf: 'flex-start', borderRadius: radius.full, margin: space.xs }}><ArrowLeft size={22} color={colors.text} /></Press>
          <View style={{ paddingHorizontal: space.xl }}>
            <T kind="display">{S.tasks_title}</T>
            <T testID="tasks-summary" kind="small" tone="quiet">{page?.summary ?? ' '}</T>
          </View>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ paddingHorizontal: space.m, paddingVertical: space.s, gap: 2 }}>
            {chips.map(([view, tag, name]) => {
              const on = !!page && chipOf(page.view) === tag;
              return <Press key={tag} testID={`tasks-view-${tag}`} accessibilityState={{ selected: on }} onPress={() => Tasks.go(view)} style={{ paddingHorizontal: space.l, borderRadius: radius.full, backgroundColor: on ? colors.raised : undefined }}><T kind="label" tone={on ? 'text' : 'quiet'}>{name}</T></Press>;
            })}
          </ScrollView>
        </View>} />
      <View style={{ paddingHorizontal: space.m, paddingTop: space.s, paddingBottom: keyboard ? space.s : insets.bottom + space.s, gap: space.s }}>
        {question && <Which question={question} gone={() => setQuestion(null)} />}
        {message && <Strip message={message} gone={() => setMessage(null)} />}
        {finding && <View testID="tasks-finding" collapsable={false} style={{ padding: space.l, borderRadius: radius.picture, backgroundColor: colors.raised }}><T kind="small" tone="quiet">{`${S.tasks_finding}…`}</T></View>}
        <View style={{ flexDirection: 'row', alignItems: 'flex-end', gap: space.s }}>
          <QuickAdd key={fieldRev} text={field} change={setField} add={add} />
          {!recording ? <OrbSpot testID="tasks-mic" size={56} label={S.tasks_mic} onPress={speak} /> : <View style={{ width: 56, height: 56 }} />}
        </View>
      </View>
      {recording && <RecordingStage state={recording} />}
      {editing != null && page && <TaskSheet key={editing} id={editing} page={page} close={() => setEditing(null)} done={sheetDone} />}
      {explain && page && <Permission exact={page.exactAlarms} close={() => setExplain(false)} />}
      {when != null && page && <Choices title={S.task_edit_due} close={() => setWhen(null)}
        choices={[...whenChoices(page.today).map(([to, name]) => ({ id: `when-${to}`, name, run: () => later(when, to) })), { id: 'when-pick', name: S.task_due_pick, run: () => setPicking(when) }]} />}
      {picking != null && page && <Host matchContents>
        <DatePickerDialog initialDate={page.today} confirmButtonLabel={S.task_ok} dismissButtonLabel={S.task_cancel} onDismissRequest={() => setPicking(null)}
          onDateSelected={(at) => { later(picking, at.toISOString().slice(0, 10)); setPicking(null); }} />
      </Host>}
    </View>
  );
}

/** No tasks: how to make one, and three things that can be said. A tap puts one in the field. */
function NothingYet({ tryIt }: { tryIt(text: string): void }) {
  const { colors } = useLook();
  return <View testID="tasks-empty" collapsable={false} style={{ paddingHorizontal: space.xl, paddingVertical: space.xxl, gap: space.s }}>
    <T kind="title">{S.tasks_empty_title}</T>
    <T tone="quiet">{S.tasks_empty}</T>
    {[S.tasks_example_1, S.tasks_example_2, S.tasks_example_3].map((said) => <Press key={said} testID={`tasks-example-${said.slice(0, 6)}`} onPress={() => tryIt(said)} style={{ alignItems: 'flex-start', borderTopWidth: 1, borderColor: colors.line, paddingVertical: space.s }}><T>{`“${said}”`}</T></Press>)}
  </View>;
}
