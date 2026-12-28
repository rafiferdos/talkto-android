import { Archive, Cpu, History, ListChecks, NotebookText, Pencil, Replace, Rows4, Settings, Tag, Trash2 } from 'lucide-react-native';
import { ScrollView, Switch } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Home, type HomePage } from '../bridge/home';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { open, routes } from '../nav';
import { S } from '../strings';
import { Press } from './Press';
import { T } from './T';

function Entry({ id, icon: Icon, name, selected, on, onPress }: { id: string; icon: typeof Tag; name: string; selected?: boolean; on?: boolean; onPress(): void }) {
  const { colors } = useLook();
  return <Press testID={id} onPress={onPress} accessibilityRole={on === undefined ? 'button' : 'switch'} accessibilityState={on === undefined ? { selected: !!selected } : { checked: on }}
    style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.l, paddingHorizontal: space.l, minHeight: 52, borderRadius: radius.picture, backgroundColor: selected ? colors.accentSoft : undefined }}>
    <Icon size={22} color={selected ? colors.onAccentSoft : colors.quiet} />
    <T kind="label" numberOfLines={1} style={[{ flex: 1, fontSize: 16 }, selected && { color: colors.onAccentSoft }]}>{name}</T>
    {on !== undefined && <Switch value={on} pointerEvents="none" importantForAccessibility="no" trackColor={{ true: colors.accent, false: colors.line }} thumbColor={colors.text} />}
  </Press>;
}
const Caption = ({ children }: { children: string }) => <T kind="label" tone="quiet" style={{ paddingHorizontal: space.m, paddingTop: space.l, paddingBottom: space.xs }}>{children}</T>;

/** The same entries, in the same order and with the same ids as the old drawer. */
export function Drawer({ page, close }: { page: HomePage; close(): void }) {
  const insets = useSafeAreaInsets(); const notes = page.section === 'Notes';
  const to = (route: string) => () => { close(); open(route); };
  const pick = (run: () => Promise<void>) => () => { close(); run(); };
  return (
    <ScrollView testID="drawer" contentContainerStyle={{ paddingTop: insets.top + space.xl, paddingBottom: insets.bottom + space.xl, paddingHorizontal: space.m }}>
      <T kind="title" style={{ paddingHorizontal: space.m }}>talkto</T>
      <Caption>{S.drawer_caption_notes}</Caption>
      <Entry id="drawer-notes" icon={NotebookText} name={S.drawer_notes} selected={notes && !page.label} onPress={pick(() => Home.section('Notes'))} />
      {page.labels.map((l) => <Entry key={l} id={`drawer-label-${l}`} icon={Tag} name={l} selected={notes && page.label === l} onPress={pick(() => Home.label(l))} />)}
      <Entry id="drawer-edit-labels" icon={Pencil} name={S.drawer_edit_labels} onPress={to(routes.labels)} />
      <Entry id="new-list" icon={ListChecks} name={S.new_checklist} onPress={to(routes.newNote('List', page.label))} />
      <Entry id="home-view" icon={Rows4} name={S.view_as_list} on={page.compact} onPress={() => void Home.compact()} />
      <Caption>{S.drawer_caption_voice}</Caption>
      <Entry id="drawer-history" icon={History} name={S.drawer_history} onPress={to(routes.history)} />
      <Entry id="drawer-words" icon={Replace} name={S.drawer_words} onPress={to(routes.words)} />
      <Entry id="drawer-models" icon={Cpu} name={S.drawer_models} onPress={to(routes.models)} />
      <Caption>{S.drawer_caption_keep}</Caption>
      <Entry id="drawer-archive" icon={Archive} name={S.drawer_archive} selected={page.section === 'Archive'} onPress={pick(() => Home.section('Archive'))} />
      <Entry id="drawer-trash" icon={Trash2} name={S.drawer_trash} selected={page.section === 'Trash'} onPress={pick(() => Home.section('Trash'))} />
      <Entry id="drawer-settings" icon={Settings} name={S.drawer_settings} onPress={to(routes.settings())} />
    </ScrollView>
  );
}
