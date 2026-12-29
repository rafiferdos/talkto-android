import { useState } from 'react';
import { View } from 'react-native';
import { Tasks, type Project, type TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { space } from '../design/tokens';
import { fmt, S } from '../strings';
import { NameAsk } from '../ui/Ask';
import { T } from '../ui/T';
import { dot } from './colors';
import { ColorAsk, Heading, Link, Named } from './Views';

const INBOX = 1;
const run = (name: string, ...args: (string | boolean | null)[]) => void Tasks.org(name, args.map((a) => (a == null ? null : String(a))));

function ProjectRow({ p }: { p: Project }) {
  const [sub, setSub] = useState(false); const [color, setColor] = useState(false);
  const menu: [string, () => void][] = [
    [p.favorite ? S.tasks_unfavorite : S.tasks_favorite, () => run('Favorite', p.name, !p.favorite, false)],
    [S.tasks_colour, () => setColor(true)],
    [S.tasks_save_template, () => run('SaveTemplate', p.name, p.name)],
    ...(p.id === INBOX ? [] : [
      [S.tasks_add_subproject, () => setSub(true)],
      [S.tasks_archive, () => run('ArchiveProject', p.name, true)],
      [S.task_delete, () => run('DeleteProject', p.name)],
    ] as [string, () => void][]),
  ];
  return <>
    <Named id={`project-${p.id}`} name={p.name} color={p.color} count={p.count} depth={p.depth} star={p.favorite} menu={menu} press={() => Tasks.go(`project:${p.id}`)} />
    {sub && <NameAsk title={S.tasks_add_subproject} no={() => setSub(false)} done={(n) => run('CreateProject', n, p.name)} />}
    {color && <ColorAsk close={() => setColor(false)} pick={(c) => run('Color', p.name, c, false)} />}
  </>;
}

export function Projects({ page }: { page: TasksPage }) {
  const [adding, setAdding] = useState(false); const [template, setTemplate] = useState<string | null>(null);
  const archived = page.projects.filter((p) => p.archived);
  return <View>
    {page.projects.filter((p) => !p.archived).map((p) => <ProjectRow key={p.id} p={p} />)}
    <Link id="project-add" name={S.tasks_add_project} accent press={() => setAdding(true)} />
    {archived.length > 0 && <Heading>{S.tasks_archived}</Heading>}
    {archived.map((p) => <Named key={p.id} id={`project-${p.id}`} name={p.name} color={p.color} count={p.count} menu={[[S.tasks_unarchive, () => run('ArchiveProject', p.name, false)]]} press={() => Tasks.go(`project:${p.id}`)} />)}
    {page.templates.length > 0 && <Heading>{S.tasks_templates}</Heading>}
    {page.templates.map((t) => <Link key={t} id={`template-${t}`} name={fmt(S.tasks_use_template, t)} press={() => setTemplate(t)} />)}
    {adding && <NameAsk title={S.tasks_add_project} no={() => setAdding(false)} done={(n) => run('CreateProject', n, null)} />}
    {template && <NameAsk title={S.tasks_add_project} no={() => setTemplate(null)} done={(n) => run('UseTemplate', template, n)} />}
  </View>;
}

export function ProjectHead({ p }: { p: Project }) {
  const { colors } = useLook(); const [adding, setAdding] = useState(false);
  // list, board, calendar, and round again: the button names where it goes
  const next = p.layout === 'list' ? 'board' : p.layout === 'board' ? 'calendar' : 'list';
  return <View testID="tasks-project-head" collapsable={false}>
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, paddingLeft: space.xl }}>
      <View style={{ width: 10, height: 10, borderRadius: 5, backgroundColor: dot(p.color, colors.quiet) }} />
      <T kind="title" style={{ flex: 1 }}>{p.name}</T>
      <Link id="project-layout" name={next === 'board' ? S.tasks_as_board : next === 'calendar' ? S.tasks_as_calendar : S.tasks_as_list} press={() => run('ProjectLayout', p.name, next)} />
    </View>
    <Link id="section-add" name={S.tasks_add_section} press={() => setAdding(true)} />
    {adding && <NameAsk title={S.tasks_add_section} no={() => setAdding(false)} done={(n) => run('CreateSection', n, p.name)} />}
  </View>;
}
