import { useState } from 'react';
import { View } from 'react-native';
import type { TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { Row, type RowActions } from './Row';

const two = (n: number) => String(n).padStart(2, '0');
const letters = ['M', 'T', 'W', 'T', 'F', 'S', 'S'];
const names = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

/** A month of a project: each day carries how many tasks it holds, and a tap lists them underneath. */
export function Month({ page, on }: { page: TasksPage; on: RowActions }) {
  const { colors } = useLook();
  const [month, setMonth] = useState(() => ({ y: Number(page.today.slice(0, 4)), m: Number(page.today.slice(5, 7)) }));
  const [picked, setPicked] = useState(page.today);
  const counts = new Map(page.month!.map((d) => [d.day, d.tasks]));
  const step = (by: number) => setMonth(({ y, m }) => { const t = y * 12 + (m - 1) + by; return { y: Math.floor(t / 12), m: (t % 12) + 1 }; });
  const blanks = (new Date(Date.UTC(month.y, month.m - 1, 1)).getUTCDay() + 6) % 7;   // Monday first
  const length = new Date(Date.UTC(month.y, month.m, 0)).getUTCDate();
  const cells: (string | null)[] = [...Array(blanks).fill(null), ...Array.from({ length }, (_, i) => `${month.y}-${two(month.m)}-${two(i + 1)}`)];
  while (cells.length % 7) cells.push(null);
  return <View testID="tasks-calendar-month" collapsable={false}>
    <View style={{ flexDirection: 'row', alignItems: 'center', paddingHorizontal: space.m }}>
      <Press testID="calendar-previous" accessibilityLabel="‹" onPress={() => step(-1)}><T kind="title">‹</T></Press>
      <T kind="label" style={{ flex: 1, textAlign: 'center' }}>{`${names[month.m - 1]} ${month.y}`}</T>
      <Press testID="calendar-next" accessibilityLabel="›" onPress={() => step(1)}><T kind="title">›</T></Press>
    </View>
    <View style={{ flexDirection: 'row', paddingHorizontal: space.m }}>{letters.map((l, i) => <T key={i} kind="small" tone="quiet" style={{ flex: 1, textAlign: 'center' }}>{l}</T>)}</View>
    {Array.from({ length: cells.length / 7 }, (_, w) => <View key={w} style={{ flexDirection: 'row', paddingHorizontal: space.m }}>
      {cells.slice(w * 7, w * 7 + 7).map((day, i) => !day ? <View key={i} style={{ flex: 1 }} /> :
        <Press key={day} testID={`calendar-day-${day}`} accessibilityState={{ selected: day === picked }} onPress={() => setPicked(day)} style={{ flex: 1, minWidth: 0, borderRadius: radius.picture, backgroundColor: day === picked ? colors.raised : undefined }}>
          <T kind="small" style={day === page.today ? { fontVariationSettings: { wght: 800 } } : undefined}>{Number(day.slice(8))}</T>
          <T kind="small" tone="quiet">{counts.get(day) ?? ' '}</T>
        </Press>)}
    </View>)}
    {page.blocks.find((b) => b.key === `day-${picked}`)?.rows.map((r) => <Row key={r.id} task={r} flash={false} on={on} />)}
  </View>;
}
