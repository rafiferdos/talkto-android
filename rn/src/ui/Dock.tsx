import { ListTodo, NotebookPen, Plus, Search } from 'lucide-react-native';
import { useEffect, useRef, type ComponentRef, type ReactNode, type Ref } from 'react';
import { useWindowDimensions, View } from 'react-native';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { askVoice } from '../ask';
import { Voice } from '../bridge/voice';
import { useLook } from '../design/look';
import { go, move, useReduced } from '../design/motion';
import { ORB, radius, space } from '../design/tokens';
import { OrbSpot } from '../orb/OrbLayer';
import { P, plural, S } from '../strings';
import { useGrowFrom } from './Hero';
import { Press } from './Press';
import { T } from './T';

function Item({ ref, id, icon: Icon, name, spoken = name, badge = 0, onPress }: { ref?: Ref<ComponentRef<typeof View>>; id: string; icon: typeof Plus; name: string; spoken?: string; badge?: number; onPress(): void }) {
  const { colors } = useLook();
  return <Press ref={ref} testID={id} accessibilityLabel={spoken} onPress={onPress} style={{ flex: 1, minHeight: 56, borderRadius: radius.picture, gap: 2 }}>
    <View>
      <Icon size={22} color={colors.text} />
      {badge > 0 && <View style={{ position: 'absolute', left: 14, top: -6, minWidth: 16, paddingHorizontal: 4, borderRadius: radius.full, backgroundColor: colors.inverse }}><T kind="small" tone="onInverse" maxFontSizeMultiplier={1} style={{ fontSize: 11, lineHeight: 16, textAlign: 'center' }}>{badge > 99 ? '99+' : badge}</T></View>}
    </View>
    <T kind="small" tone="quiet" numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.3}>{name}</T>
  </Press>;
}

/** Half of the bar. Folded, it slides into the orb and takes no touches; only transforms move, so nothing else does. */
function Side({ folded, towards, children }: { folded: boolean; towards: 1 | -1; children: ReactNode }) {
  const p = useSharedValue(0); const reduced = useReduced();
  useEffect(() => { p.value = go(folded ? 1 : 0, move, reduced); }, [folded, reduced]);
  const s = useAnimatedStyle(() => ({ opacity: 1 - p.value, transform: [{ translateX: p.value * towards * 56 }, { scale: 1 - p.value * 0.4 }] }));
  return <Animated.View pointerEvents={folded ? 'none' : 'auto'} importantForAccessibility={folded ? 'no-hide-descendants' : 'auto'} style={[{ flex: 1, flexDirection: 'row' }, s]}>{children}</Animated.View>;
}

/** The bottom of Home: the orb in the middle, two ways on each side. */
export function Dock({ folded, today, shown, onMeetings, onTasks, onNew, onSearch, onHeight }: { folded: boolean; today: number; shown: boolean; onMeetings(): void; onTasks(): void; onNew(): void; onSearch(): void; onHeight(h: number): void }) {
  const { colors } = useLook(); const insets = useSafeAreaInsets(); const { width, height, fontScale } = useWindowDimensions();
  const start = async () => { if (await askVoice()) Voice.start(null); };
  // a new note grows out of its button
  const grown = useGrowFrom(); const write = useRef<ComponentRef<typeof View>>(null);
  const writeNew = () => write.current?.measureInWindow((x, y, w, h) => { grown({ x, y, w, h, r: radius.picture, color: colors.card }); onNew(); });
  return (
    <View testID="home-toolbar" collapsable={false} onLayout={(e) => onHeight(e.nativeEvent.layout.height)} style={{ position: 'absolute', left: 0, right: 0, bottom: 0, paddingTop: space.huge, paddingBottom: insets.bottom + space.s, paddingHorizontal: space.s, flexDirection: 'row', alignItems: 'flex-end', experimental_backgroundImage: folded ? undefined : `linear-gradient(180deg, ${colors.background}00 0%, ${colors.background} 30%)` }}>
      <Side folded={folded} towards={1}>
        <Item id="open-meetings" icon={NotebookPen} name={S.meetings_title} onPress={onMeetings} />
        <Item id="open-tasks" icon={ListTodo} name={S.tasks_title} spoken={today ? plural(P.tasks_open_today, today) : S.tasks_open} badge={today} onPress={onTasks} />
      </Side>
      <View style={{ width: ORB.home + space.l, alignItems: 'center', gap: 2, paddingBottom: 6 }}>
        {shown ? <OrbSpot key={`${width}x${height}x${fontScale}x${insets.bottom}`} testID="new-voice" size={ORB.home} label={S.new_voice} onPress={start} /> : <View style={{ width: ORB.home, height: ORB.home }} />}
        <T kind="small" tone="quiet" numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.3} importantForAccessibility="no">{S.new_voice}</T>
      </View>
      <Side folded={folded} towards={-1}>
        <Item ref={write} id="new-text" icon={Plus} name={S.new_note_text} spoken={S.new_note} onPress={writeNew} />
        <Item id="home-search" icon={Search} name={S.home_search} onPress={onSearch} />
      </Side>
    </View>
  );
}
