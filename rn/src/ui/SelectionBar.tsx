import { Archive, ArchiveRestore, EllipsisVertical, Palette, Pin, PinOff, Trash2, Undo2, X } from 'lucide-react-native';
import { Pressable, View } from 'react-native';
import { Home, type HomePage } from '../bridge/home';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { P, plural, S } from '../strings';
import { Press } from './Press';
import { T } from './T';

export type Menu = 'colours' | 'more' | null;
const COLOURS = ['Default', 'Red', 'Orange', 'Yellow', 'Green', 'Teal', 'Blue', 'DarkBlue', 'Purple', 'Pink', 'Brown', 'Gray'] as const;
// core:model NoteColors, light and dark
const FILL: Record<(typeof COLOURS)[number], [string, string]> = { Default: ['#FFFFFF', '#202124'], Red: ['#F28B82', '#5C2B29'], Orange: ['#FBBC04', '#614A19'], Yellow: ['#FFF475', '#635D19'], Green: ['#CCFF90', '#345920'], Teal: ['#A7FFEB', '#16504B'], Blue: ['#CBF0F8', '#2D555E'], DarkBlue: ['#AECBFA', '#1E3A5F'], Purple: ['#D7AEFB', '#42275E'], Pink: ['#FDCFE8', '#5B2245'], Brown: ['#E6C9A8', '#442F19'], Gray: ['#E8EAED', '#3C3F43'] };

function Button({ id, label, icon: Icon, onPress }: { id: string; label: string; icon: typeof X; onPress(): void }) {
  const { colors } = useLook();
  return <Press testID={id} accessibilityLabel={label} onPress={onPress} style={{ borderRadius: radius.full }}><Icon size={22} color={colors.text} /></Press>;
}

/** What Colour and More open: over the whole page, so that a tap beside it closes it. */
export function SelectionMenu({ page, menu, setMenu, top }: { page: HomePage; menu: Menu; setMenu(m: Menu): void; top: number }) {
  const { colors, dark } = useLook(); const n = page.selected.length;
  if (!menu) return null;
  const item = (id: string, name: string, run: () => void) => <Press key={id} testID={id} onPress={() => { setMenu(null); run(); }} style={{ alignItems: 'flex-start', paddingHorizontal: space.l, minWidth: 200 }}><T>{name}</T></Press>;
  return (
    <View style={{ position: 'absolute', top, left: 0, right: 0, bottom: 0, zIndex: 2 }}>
      <Pressable accessibilityLabel={S.dialog_cancel} onPress={() => setMenu(null)} style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0 }} />
      <View style={{ position: 'absolute', top: 0, right: space.s, padding: space.s, borderRadius: radius.field, backgroundColor: colors.top, elevation: 8 }}>
        {menu === 'more' ? <>
          {item('sel-all', S.action_select_all, () => void Home.act('all'))}
          {n === 1 && item('sel-duplicate', S.action_duplicate, () => void Home.act('duplicate'))}
          {n === 1 && item('sel-copy', S.action_copy_text, () => void Home.act('copy'))}
        </> : <View style={{ flexDirection: 'row', flexWrap: 'wrap', width: 224, gap: space.s }}>
          {COLOURS.map((c) => <Press key={c} testID={`colour-${c}`} accessibilityLabel={c} onPress={() => { setMenu(null); Home.colour(c); }}><View style={{ width: 32, height: 32, borderRadius: 16, borderWidth: 1, borderColor: colors.outline, backgroundColor: FILL[c][dark ? 1 : 0] }} /></Press>)}
        </View>}
      </View>
    </View>
  );
}

/** Replaces the head while notes are selected. */
export function SelectionBar({ page, menu, setMenu, onForever }: { page: HomePage; menu: Menu; setMenu(m: Menu): void; onForever(): void }) {
  const n = page.selected.length;
  const chosen = page.sections.flatMap((s) => s.rows).filter((r) => page.selected.includes(r.id)); const allPinned = chosen.length > 0 && chosen.every((r) => r.pinned);
  const trash = page.section === 'Trash', archive = page.section === 'Archive';
  return (
    <View testID="selection-bar" collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', height: 64, paddingHorizontal: space.xs }}>
      <Button id="sel-clear" label={S.action_clear_selection} icon={X} onPress={() => void Home.act('none')} />
      <T kind="cardTitle" numberOfLines={1} style={{ flex: 1, paddingLeft: space.s }}>{plural(P.selected_count, n)}</T>
      {trash ? <>
        <Button id="sel-restore" label={S.action_restore} icon={Undo2} onPress={() => void Home.act('restore')} />
        <Button id="sel-forever" label={S.action_delete_forever} icon={Trash2} onPress={onForever} />
      </> : <>
        {!archive && <Button id="sel-pin" label={allPinned ? S.action_unpin : S.action_pin} icon={allPinned ? PinOff : Pin} onPress={() => void Home.act('pin')} />}
        <Button id="sel-colour" label={S.action_colour} icon={Palette} onPress={() => setMenu(menu === 'colours' ? null : 'colours')} />
        <Button id="sel-archive" label={archive ? S.action_unarchive : S.action_archive} icon={archive ? ArchiveRestore : Archive} onPress={() => void Home.act('archive')} />
        <Button id="sel-trash" label={S.action_trash} icon={Trash2} onPress={() => void Home.act('trash')} />
        <Button id="sel-more" label={S.action_more} icon={EllipsisVertical} onPress={() => setMenu(menu === 'more' ? null : 'more')} />
      </>}
    </View>
  );
}
