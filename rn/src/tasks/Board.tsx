import { GripVertical } from 'lucide-react-native';
import { View } from 'react-native';
import { Gesture, GestureDetector, ScrollView } from 'react-native-gesture-handler';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { Tasks, type Block, type TaskRow, type TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { go, move, useReduced } from '../design/motion';
import { radius, space } from '../design/tokens';
import { fmt, S } from '../strings';
import { buzz } from '../ui/Press';
import { T } from '../ui/T';
import { Row, type RowActions } from './Row';
import { More } from './Views';

const WIDTH = 300;

/** A grip that drags what holds it, lifted while it is held. `drop` gets how far it went. */
export function Draggable({ id, label, along, drop, children }: { id: string; label: string; along: 'x' | 'y'; drop(by: number): void; children: (grip: React.ReactNode) => React.ReactNode }) {
  const { colors } = useLook(); const reduced = useReduced(); const d = useSharedValue(0), held = useSharedValue(0);
  const pan = Gesture.Pan().onStart(() => { held.value = 1; scheduleOnRN(buzz, 'light'); })
    .onUpdate((e) => { d.value = along === 'x' ? e.translationX : e.translationY; })
    .onEnd((e) => { scheduleOnRN(drop, along === 'x' ? e.translationX : e.translationY); })
    .onFinalize(() => { held.value = 0; d.value = go(0, move, reduced); });
  const lifted = useAnimatedStyle(() => ({ transform: along === 'x' ? [{ translateX: d.value }, { scale: 1 + held.value * 0.03 }] : [{ translateY: d.value }, { scale: 1 + held.value * 0.02 }], zIndex: held.value, elevation: held.value * 8 }), [along]);
  const grip = <GestureDetector gesture={pan}>
    <View testID={id} collapsable={false} accessibilityLabel={label} style={{ width: 48, height: 48, alignItems: 'center', justifyContent: 'center' }}><GripVertical size={18} color={colors.quiet} /></View>
  </GestureDetector>;
  return <Animated.View style={lifted}>{children(grip)}</Animated.View>;
}

/** Sections as columns. A card's grip drags it sideways into another; its menu does the same without a gesture. */
export function Board({ page, on }: { page: TasksPage; on: RowActions }) {
  const { colors } = useLook();
  const none: Block = page.blocks.find((b) => b.sectionId == null) ?? { key: 'none', title: '', sectionId: null, count: 0, canReschedule: false, rows: [] };
  const columns = [none, ...page.blocks.filter((b) => b.sectionId != null)];
  const name = (b: Block) => (b.sectionId == null ? S.task_section_none : b.title);
  const to = (task: TaskRow, from: number, at: number) => { const i = Math.min(Math.max(at, 0), columns.length - 1); if (i !== from) void Tasks.toSection(task.id, columns[i]!.sectionId); };
  return <ScrollView horizontal testID="tasks-board" contentContainerStyle={{ paddingHorizontal: space.m, gap: space.m }}>
    {columns.map((b, i) => <View key={b.key} testID={`board-column-${b.sectionId ?? 0}`} collapsable={false} style={{ width: WIDTH, gap: space.s }}>
      <T kind="cardTitle" style={{ padding: space.s }}>{`${name(b)}  ${b.rows.length}`}</T>
      {b.rows.map((r) => <Draggable key={r.id} id={`task-grip-${r.id}`} label={`Drag ${r.title}`} along="x" drop={(by) => to(r, i, i + Math.round(by / WIDTH))}>
        {(grip) => <View style={{ borderRadius: radius.picture, overflow: 'hidden', backgroundColor: colors.background, borderWidth: 1, borderColor: colors.line }}>
          <Row task={r} flash={false} swipe={false} on={on} />
          <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}>
            {grip}
            <More id={`board-move-${r.id}`} title={r.title} items={columns.map((c, j) => [fmt(S.tasks_move_to, name(c)), () => to(r, i, j)])} />
          </View>
        </View>}
      </Draggable>)}
    </View>)}
  </ScrollView>;
}
