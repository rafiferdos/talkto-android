import { useState } from 'react';
import { TextInput, View } from 'react-native';
import { Tasks, type TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { NameAsk } from '../ui/Ask';
import { ColorAsk, Heading, Link, Named } from './Views';

const run = (name: string, ...args: (string | boolean | null)[]) => void Tasks.org(name, args.map((a) => (a == null ? null : String(a))));
const quick = ['today', 'overdue', '7 days', 'no date', 'p1', 'recurring'];

/** The filters and the labels. */
export function Filters({ page }: { page: TasksPage }) {
  const { colors } = useLook();
  const [query, setQuery] = useState(''); const [adding, setAdding] = useState(false); const [color, setColor] = useState<string | null>(null);
  return <View>
    <Heading>{S.tasks_view_filters}</Heading>
    <TextInput testID="filter-field" value={query} onChangeText={setQuery} placeholder={S.tasks_filter_hint} placeholderTextColor={colors.quiet}
      style={[fonts.body, { color: colors.text, marginHorizontal: space.xl, borderWidth: 1, borderColor: colors.line, borderRadius: radius.full, paddingHorizontal: space.l, paddingVertical: space.s }]} />
    <View style={{ flexDirection: 'row' }}>
      <Link id="filter-run" name={S.tasks_filter_run} accent press={() => query.trim() && Tasks.go(`filter:${query.trim()}`)} />
      <Link id="filter-save" name={S.task_save} press={() => query.trim() && run('SaveFilter', query.trim(), query.trim())} />
    </View>
    {page.filters.map((f) => <Named key={f.name} id={`filter-saved-${f.name}`} name={f.name} color="grey" count={f.count} menu={[[S.task_delete, () => run('DeleteFilter', f.name)]]} press={() => Tasks.go(`filter:${f.query}`)} />)}
    {quick.map((q) => <Link key={q} id={`filter-${q}`} name={q} press={() => Tasks.go(`filter:${q}`)} />)}
    <Heading>{S.task_edit_labels}</Heading>
    {page.labels.map((l) => <Named key={l.id} id={`label-${l.id}`} name={`@${l.name}`} color={l.color} count={l.count} star={l.favorite} press={() => Tasks.go(`label:${l.name}`)}
      menu={[[l.favorite ? S.tasks_unfavorite : S.tasks_favorite, () => run('Favorite', l.name, !l.favorite, true)], [S.tasks_colour, () => setColor(l.name)], [S.task_delete, () => run('DeleteLabel', l.name)]]} />)}
    <Link id="label-add" name={S.tasks_add_label} accent press={() => setAdding(true)} />
    {adding && <NameAsk title={S.tasks_add_label} no={() => setAdding(false)} done={(n) => run('CreateLabel', n)} />}
    {color && <ColorAsk close={() => setColor(null)} pick={(c) => run('Color', color, c, true)} />}
  </View>;
}

/** Its field owns its words: fed back from the page the cursor would jump. */
export function Search({ query }: { query: string }) {
  const { colors } = useLook();
  const [text, setText] = useState(query);
  return <TextInput testID="tasks-search" value={text} onChangeText={(t) => { setText(t); Tasks.go(`search:${t}`); }} placeholder={S.tasks_view_search} placeholderTextColor={colors.quiet}
    style={[fonts.body, { color: colors.text, marginHorizontal: space.xl, marginVertical: space.s, borderWidth: 1, borderColor: colors.line, borderRadius: radius.full, paddingHorizontal: space.l, paddingVertical: space.s }]} />;
}
