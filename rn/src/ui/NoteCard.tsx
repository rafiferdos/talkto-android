import { Archive, ArchiveRestore, Check, Pin, Square, SquareCheck, Trash2 } from 'lucide-react-native';
import { memo, useCallback, useRef, type ComponentRef } from 'react';
import { Image, useWindowDimensions, View } from 'react-native';
import Swipeable, { SwipeDirection, type SwipeableMethods } from 'react-native-gesture-handler/ReanimatedSwipeable';
import Animated, { useAnimatedReaction, useAnimatedStyle, type SharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { Home, type HomePage, type Row } from '../bridge/home';
import { mix, useLook } from '../design/look';
import { radius, space, tint } from '../design/tokens';
import { cardFill } from '../design/tint';
import { cards } from '../live/arrive';
import { Marked } from '../home/marks';
import { fmt, P, plural, S } from '../strings';
import { HeroCard } from './Hero';
import { buzz } from './Press';
import { T } from './T';
import { Waveform } from './Waveform';

/** `#RRGGBB` of the light variant of each note colour (core:model NoteColors): the bar of a note that has a colour and no tone. */
export const BARS: Record<string, string> = { Red: '#F28B82', Orange: '#FBBC04', Yellow: '#FFF475', Green: '#CCFF90', Teal: '#A7FFEB', Blue: '#CBF0F8', DarkBlue: '#AECBFA', Purple: '#D7AEFB', Pink: '#FDCFE8', Brown: '#E6C9A8', Gray: '#E8EAED' };

export type Props = { row: Row; section: HomePage['section']; selected: boolean; selecting: boolean; compact: boolean; onDelete(id: number): void };

/** What a swipe does: to the right, then to the left, then further left. */
type Act = { name: string; icon: typeof Pin; danger?: boolean; run(id: number, del: Props['onDelete']): void };
const one = (what: 'pin' | 'archive' | 'trash', name: string, icon: typeof Pin, danger?: boolean): Act => ({ name, icon, danger, run: (id) => void Home.one(id, what) });
const restore: Act = { name: S.action_restore, icon: ArchiveRestore, run: (id) => { Home.select(id); Home.act('restore'); } };
const forever: Act = { name: S.action_delete_forever, icon: Trash2, danger: true, run: (id, del) => del(id) };
function actions(section: Props['section'], pinned: boolean): [Act, Act, Act] {
  if (section === 'Trash') return [restore, forever, forever];
  const trash = one('trash', S.action_trash, Trash2, true);
  if (section === 'Archive') return [one('archive', S.action_unarchive, ArchiveRestore), trash, trash];
  return [one('pin', pinned ? S.action_unpin : S.action_pin, Pin), one('archive', S.action_archive, Archive), trash];
}

/** The ground under a card that is being swiped: its colour and icon say what letting go will do. */
function Under({ side, near, far, drag, onChoice }: { side: 'right' | 'left'; near: Act; far: Act; drag: SharedValue<number>; onChoice(a: Act): void }) {
  const { colors } = useLook(); const { width } = useWindowDimensions(); const card = width - space.l * 2;
  useAnimatedReaction(() => -drag.value > card * 0.6, (further, before) => { if (further !== before) scheduleOnRN(onChoice, further ? far : near); });
  const first = useAnimatedStyle(() => ({ opacity: -drag.value > card * 0.6 ? 0 : 1 })), second = useAnimatedStyle(() => ({ opacity: -drag.value > card * 0.6 ? 1 : 0 }));
  const layer = (a: Act, style?: object) => <Animated.View style={[{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, borderRadius: radius.card, paddingHorizontal: space.xxl, justifyContent: 'center', alignItems: side === 'left' ? 'flex-end' : 'flex-start', backgroundColor: a.danger ? colors.danger : colors.accentSoft }, style]}>
    <a.icon size={24} color={a.danger ? colors.onDanger : colors.onAccentSoft} />
  </Animated.View>;
  return <View style={{ width: card }}>{side === 'right' ? layer(near) : <>{layer(near, first)}{layer(far, second)}</>}</View>;
}

export const NoteCard = memo(function NoteCard({ row, section, selected, selecting, compact, onDelete }: Props) {
  const look = useLook(); const { colors, tones } = look; const fill = cardFill(row.mood, look);
  const seen = useCallback((view: ComponentRef<typeof View>) => { const spot = { view, color: fill.color }; cards.set(row.id, spot); return () => { if (cards.get(row.id) === spot) cards.delete(row.id); }; }, [row.id, fill.color]);
  const swipe = useRef<SwipeableMethods>(null); const [right, left, far] = actions(section, row.pinned); const choice = useRef(left); const done = useRef(false);
  const choose = (a: Act) => { if (done.current || choice.current === a) return; choice.current = a; buzz('light'); };
  const tone = row.tone ? tones[row.tone] : undefined; const toned = row.mood != null;
  const bar = !toned && row.color !== 'Default' ? BARS[row.color] : undefined;
  return (
    <Swipeable ref={swipe} enabled={!selecting} rightThreshold={72} leftThreshold={72} overshootLeft={false} overshootRight={false} containerStyle={{ marginHorizontal: space.l, marginBottom: space.s, borderRadius: radius.card }}
      renderLeftActions={(_, drag) => <Under side="right" near={right} far={right} drag={drag} onChoice={() => {}} />}
      renderRightActions={(_, drag) => <Under side="left" near={left} far={far} drag={drag} onChoice={choose} />}
      onSwipeableWillOpen={(d) => { done.current = true; const a = d === SwipeDirection.RIGHT ? right : choice.current; buzz('light'); a.run(row.id, onDelete); swipe.current?.close(); }}
      onSwipeableClose={() => { done.current = false; choice.current = left; }}>
      <HeroCard seen={seen} testID={`note-${row.id}`} href={`/note/${row.id}?tint=${encodeURIComponent(fill.gradient && tone ? mix(colors.card, tone.bg, look.dark ? tint.dark : tint.light) : fill.color)}`} color={fill.color}
        onPress={selecting ? () => Home.select(row.id) : undefined} onLongPress={() => { buzz('medium'); Home.select(row.id); }}
        accessibilityState={{ selected }} accessibilityActions={[right, left, far].map((a) => ({ name: a.name, label: a.name }))} onAccessibilityAction={(e) => [right, left, far].find((a) => a.name === e.nativeEvent.actionName)?.run(row.id, onDelete)}
        style={{ borderRadius: radius.card, overflow: 'hidden', padding: space.xl, backgroundColor: selected ? colors.chosen : fill.color, experimental_backgroundImage: selected ? undefined : fill.gradient, flexDirection: 'row', gap: space.m }}>
        {bar && <View style={{ position: 'absolute', left: 0, top: 0, bottom: 0, width: 5, backgroundColor: bar }} />}
        <View style={{ flex: 1, gap: space.xs }}>
          <View testID={toned ? 'mood-strip' : undefined} collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
            <T kind="small" tone="quiet">{row.time}</T>
            {row.tone != null && <T kind="small" tone="quiet">{tone ? `${tone.emoji} ${row.tone}` : row.tone}</T>}
            {row.pinned && <Pin size={14} color={colors.accent} accessibilityLabel={S.card_pinned} />}
            {selected && <Check size={16} color={colors.accent} />}
          </View>
          {row.title !== '' && <T kind="cardTitle" numberOfLines={2}><Marked text={row.title} marks={row.marks.title} /></T>}
          {(!compact || row.title === '') && (row.items ? <View style={{ gap: 2 }}>
            {row.items.open.slice(0, compact ? 2 : 4).map((text, i) => <View key={i} style={{ flexDirection: 'row', gap: space.s }}><Square size={16} color={colors.quiet} style={{ marginTop: 4 }} /><T numberOfLines={2} style={{ flex: 1 }}><Marked text={text} marks={row.marks.items?.[i]} /></T></View>)}
            {row.items.more > 0 && <T kind="small" tone="quiet">{fmt(S.card_more_items, row.items.more)}</T>}
            {row.items.done > 0 && <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}><SquareCheck size={16} color={colors.quiet} /><T kind="small" tone="quiet">{plural(P.card_completed, row.items.done)}</T></View>}
          </View> : row.text !== '' && <T tone={row.title === '' ? 'text' : 'quiet'} numberOfLines={compact ? 1 : 3}><Marked text={row.text} marks={row.marks.text} /></T>)}
          {!compact && row.labels.length > 0 && <T kind="small" tone="quiet" numberOfLines={1}>{row.labels.map((l) => `#${l}`).join('  ')}</T>}
          {row.audio != null && !compact && <Waveform path={row.audio} />}
        </View>
        {!compact && row.image != null && <Image source={{ uri: row.image }} style={{ width: 64, height: 64, borderRadius: radius.picture }} />}
      </HeroCard>
    </Swipeable>
  );
});
