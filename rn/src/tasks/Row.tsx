import { Bell, CalendarClock, Check, Repeat, Trash2 } from 'lucide-react-native';
import { memo, useEffect, useRef, useState } from 'react';
import { Pressable, useWindowDimensions, View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, { useAnimatedStyle, useSharedValue, withTiming } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import type { TaskRow } from '../bridge/tasks';
import { useLook } from '../design/look';
import { go, move, useReduced } from '../design/motion';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { buzz } from '../ui/Press';
import { T } from '../ui/T';
import { dot } from './colors';

/** A tick is shown at once and written after this long, so a second tap takes it back. */
const HOLD = 350;
const NEAR = 88;

export type RowActions = { tick(id: number, done: boolean): void; open(id: number): void; remove(id: number): void; when(id: number): void };

/** One task: a check, the title, one quiet line. Right finishes, left asks when, far left deletes. */
export const Row = memo(function Row({ task, flash, on, swipe = true }: { task: TaskRow; flash: boolean; on: RowActions; swipe?: boolean }) {
  const { colors } = useLook(); const reduced = useReduced(); const { width } = useWindowDimensions();
  const [ticking, setTicking] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined); const due = useRef<(() => void) | null>(null);
  const done = ticking ? !task.done : task.done;
  const fill = useSharedValue(task.done ? 1 : 0); const line = useSharedValue(0); const x = useSharedValue(0);
  const origin = useRef('50% 50%');
  useEffect(() => { fill.value = withTiming(done ? 1 : 0, { duration: reduced ? 0 : 180 }); line.value = withTiming(ticking && !task.done ? 1 : 0, { duration: reduced ? 0 : 180 }); }, [done, ticking]);
  useEffect(() => { setTicking(false); x.value = 0; }, [task.id, task.done, task.due]);
  // the page may be left, or the list may take the row away, before the time is up: the tick is still written
  useEffect(() => () => { clearTimeout(timer.current); due.current?.(); due.current = null; }, [task.id]);
  const check = () => {
    clearTimeout(timer.current);
    if (ticking) { due.current = null; setTicking(false); return; }
    buzz('light'); setTicking(true);
    const id = task.id, to = !task.done;
    due.current = () => on.tick(id, to);
    timer.current = setTimeout(() => { due.current?.(); due.current = null; }, HOLD);
  };

  const far = width * 0.55;
  const swiped = (dx: number) => {
    // the same held tick as the check, so a tap and a swipe can never write twice
    if (dx > NEAR && !task.done) { if (!ticking) check(); }
    else if (dx < -far) { buzz('medium'); on.remove(task.id); }
    else if (dx < -NEAR) on.when(task.id);
  };
  const pan = Gesture.Pan().enabled(swipe).activeOffsetX([-16, 16]).failOffsetY([-12, 12])
    .onUpdate((e) => { x.value = task.done ? Math.min(0, e.translationX) : e.translationX; })
    .onEnd((e) => { scheduleOnRN(swiped, e.translationX); })
    .onFinalize(() => { x.value = go(0, move, reduced); });
  const slid = useAnimatedStyle(() => ({ transform: [{ translateX: x.value }] }));
  const right = useAnimatedStyle(() => ({ opacity: x.value > 8 ? 1 : 0 }));
  const later = useAnimatedStyle(() => ({ opacity: x.value < -8 && x.value >= -far ? 1 : 0 }));
  const gone = useAnimatedStyle(() => ({ opacity: x.value < -far ? 1 : 0 }));
  const filled = useAnimatedStyle(() => ({ transform: [{ scale: fill.value }] }));
  const struck = useAnimatedStyle(() => ({ width: `${line.value * 100}%` }));

  const ring = [colors.quiet, colors.quiet, colors.quiet, colors.text][task.priority]!;
  const facts = !!(task.due || task.bell || task.repeat || task.subs.all || task.priority || task.labels.length || task.deadline || task.project);
  const icon = { position: 'absolute', top: 0, bottom: 0, justifyContent: 'center' } as const;
  return (
    <View testID={`task-${task.id}`} collapsable={false}>
      <View style={{ position: 'absolute', left: 0, right: 0, top: 0, bottom: 0, backgroundColor: colors.raised }}>
        <Animated.View style={[icon, { left: space.xxl }, right]}><Check size={22} color={colors.text} /></Animated.View>
        <Animated.View style={[icon, { right: space.xxl }, later]}><CalendarClock size={22} color={colors.text} /></Animated.View>
        <Animated.View style={[icon, { right: space.xxl }, gone]}><Trash2 size={22} color={colors.text} /></Animated.View>
      </View>
      <GestureDetector gesture={pan}>
        <Animated.View style={[{ flexDirection: 'row', alignItems: 'center', minHeight: 56, paddingRight: space.xl, backgroundColor: flash ? colors.raised : colors.background }, slid]}>
          <Pressable testID={`task-check-${task.id}`} accessibilityRole="checkbox" accessibilityState={{ checked: done }} accessibilityLabel={done ? S.tasks_uncheck : S.tasks_check}
            onPressIn={(e) => { origin.current = `${e.nativeEvent.locationX - 15}px ${e.nativeEvent.locationY - 15}px`; }} onPress={check} style={{ width: 56, height: 56, alignItems: 'center', justifyContent: 'center' }}>
            <View style={{ width: 26, height: 26, borderRadius: radius.full, borderWidth: task.priority ? 2.5 : 2, borderColor: ring, overflow: 'hidden', alignItems: 'center', justifyContent: 'center' }}>
              <Animated.View style={[{ position: 'absolute', width: 26, height: 26, borderRadius: radius.full, backgroundColor: colors.quiet, transformOrigin: origin.current }, filled]} />
              {done && <Check size={16} color={colors.background} strokeWidth={3} />}
            </View>
          </Pressable>
          <Pressable testID={`task-open-${task.id}`} accessibilityRole="button" onPress={() => on.open(task.id)} style={{ flex: 1, paddingVertical: space.s }}>
            <View>
              <T numberOfLines={2} tone={done ? 'quiet' : 'text'} style={{ textDecorationLine: task.done && !ticking ? 'line-through' : 'none' }}>{task.title}</T>
              <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: 0, top: fonts.body.lineHeight / 2, height: 1.5, backgroundColor: colors.quiet }, struck]} />
            </View>
            {facts && <View style={{ flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap', columnGap: space.s }}>
              {task.due && <T testID={`task-due-${task.id}`} kind="small" tone="quiet">{task.due}</T>}
              {task.bell && <View testID={`task-bell-${task.id}`} collapsable={false} accessibilityLabel={S.tasks_bell}><Bell size={14} color={colors.quiet} /></View>}
              {task.repeat && <View testID={`task-repeat-${task.id}`} collapsable={false} accessibilityLabel={S.tasks_repeats}><Repeat size={14} color={colors.quiet} /></View>}
              {task.subs.all > 0 && <T kind="small" tone="quiet">{`${task.subs.done}/${task.subs.all}`}</T>}
              {task.priority > 0 && <T kind="small" style={{ fontVariationSettings: { wght: 750 } }} tone="quiet">{`P${4 - task.priority}`}</T>}
              {task.deadline && <T kind="small" tone="quiet">{task.deadline}</T>}
              {task.labels.map((l) => <T key={l} kind="small" tone="quiet" numberOfLines={1}>{`@${l}`}</T>)}
              {task.project && <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.xs }}>
                <View style={{ width: 8, height: 8, borderRadius: 4, backgroundColor: dot(task.project.color, colors.quiet) }} />
                <T kind="small" tone="quiet" numberOfLines={1}>{task.project.name}</T>
              </View>}
            </View>}
          </Pressable>
        </Animated.View>
      </GestureDetector>
      <View style={{ height: 1, marginLeft: 56, backgroundColor: colors.line }} />
    </View>
  );
});
