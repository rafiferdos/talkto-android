import { Archive, ArchiveRestore, ArrowLeft, Copy, EllipsisVertical, ListChecks, ListTodo, Pin, PinOff, Trash2, Type } from 'lucide-react-native';
import { Pressable, View } from 'react-native';
import Animated, { useAnimatedStyle, type SharedValue } from 'react-native-reanimated';
import type { Note } from '../bridge/editor';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

export const BAR = 56;
export type Do = 'back' | 'pin' | 'archive' | 'menu' | 'kind' | 'copy' | 'trash' | 'tasks';

export function Head({ note, y, titleAt, on }: { note: Note; y: SharedValue<number>; titleAt: SharedValue<number>; on(what: Do): void }) {
  const { colors } = useLook();
  // the title comes into the bar as the big one leaves the page
  const small = useAnimatedStyle(() => ({ opacity: Math.min(Math.max((y.value - titleAt.value + 24) / 24, 0), 1) }));
  const icon = (id: string, label: string, Icon: typeof Pin, what: Do, color = colors.text) =>
    <Press testID={id} accessibilityLabel={label} onPress={() => on(what)} style={{ borderRadius: radius.full }}><Icon size={22} color={color} /></Press>;
  return (
    <View style={{ height: BAR, flexDirection: 'row', alignItems: 'center', paddingHorizontal: space.xs }}>
      {icon('editor-back', S.navigate_back, ArrowLeft, 'back')}
      <Animated.View style={[{ flex: 1, paddingHorizontal: space.s }, small]} importantForAccessibility="no-hide-descendants"><T kind="cardTitle" numberOfLines={1}>{note.title}</T></Animated.View>
      {icon('editor-pin', note.pinned ? S.action_unpin : S.action_pin, note.pinned ? PinOff : Pin, 'pin', note.pinned ? colors.accent : colors.text)}
      {icon('editor-archive', note.archived ? S.action_unarchive : S.action_archive, note.archived ? ArchiveRestore : Archive, 'archive')}
      {icon('editor-menu', S.action_more, EllipsisVertical, 'menu')}
    </View>
  );
}

/** The menu of the three dots. It is drawn by the page, over everything, so a tap outside closes it. */
export function Menu({ note, top, on, close }: { note: Note; top: number; on(what: Do): void; close(): void }) {
  const { colors } = useLook();
  const row = (id: string, label: string, Icon: typeof Pin, what: Do) =>
    <Press testID={id} onPress={() => { close(); on(what); }} style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, paddingHorizontal: space.l, alignSelf: 'stretch' }}><Icon size={20} color={colors.quiet} /><T>{label}</T></Press>;
  return (
    <Pressable onPress={close} style={{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0 }}>
      <View style={{ position: 'absolute', top, right: space.s, minWidth: 220, borderRadius: radius.field, backgroundColor: colors.raised, paddingVertical: space.s, elevation: 8 }}>
        {row('editor-to-list', note.kind === 'Text' ? S.editor_to_list : S.editor_to_text, note.kind === 'Text' ? ListChecks : Type, 'kind')}
        {row('editor-copy', S.editor_copy, Copy, 'copy')}
        {row('editor-make-tasks', S.editor_make_tasks, ListTodo, 'tasks')}
        {row('editor-delete', S.action_trash, Trash2, 'trash')}
      </View>
    </Pressable>
  );
}
