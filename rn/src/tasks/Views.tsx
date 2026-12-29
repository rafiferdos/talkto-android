import { EllipsisVertical, Star } from 'lucide-react-native';
import { useState, type ReactNode } from 'react';
import { View } from 'react-native';
import { Tasks } from '../bridge/tasks';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { Choices, type Choice } from '../ui/Ask';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { COLORS, dot } from './colors';

/** A quiet text button. */
export function Link({ id, name, press, accent }: { id: string; name: string; press(): void; accent?: boolean }) {
  return <Press testID={id} onPress={press} style={{ alignSelf: 'flex-start', paddingHorizontal: space.xl }}><T kind="label" tone={accent ? 'accent' : 'quiet'}>{name}</T></Press>;
}

export function Heading({ children }: { children: ReactNode }) {
  return <T kind="title" style={{ paddingHorizontal: space.xl, paddingTop: space.l, paddingBottom: space.s }}>{children}</T>;
}

export function Chip({ id, name, on, press, disabled }: { id: string; name: string; on: boolean; press(): void; disabled?: boolean }) {
  const { colors } = useLook();
  return <Press testID={id} disabled={disabled} accessibilityState={{ selected: on, disabled }} onPress={press}
    style={{ paddingHorizontal: space.l, borderRadius: radius.full, borderWidth: 1, borderColor: on ? colors.raised : colors.line, backgroundColor: on ? colors.top : undefined, opacity: disabled ? 0.4 : 1 }}>
    <T kind="label" tone={on ? 'text' : 'quiet'}>{name}</T>
  </Press>;
}

/** The three dots of a row. Its entries are `<id>-0`, `<id>-1`. */
export function More({ id, title, items }: { id: string; title: string; items: [string, () => void][] }) {
  const { colors } = useLook(); const [open, setOpen] = useState(false);
  return <>
    <Press testID={id} accessibilityLabel={S.tasks_more} onPress={() => setOpen(true)} style={{ borderRadius: radius.full }}><EllipsisVertical size={20} color={colors.quiet} /></Press>
    {open && <Choices title={title} close={() => setOpen(false)} choices={items.map(([name, run], i): Choice => ({ id: `${id}-${i}`, name, run }))} />}
  </>;
}

/** A ruled row: the colour the person chose, a name, a count and a menu. */
export function Named({ id, name, color, count, depth = 0, star, menu, press }: { id: string; name: string; color: string; count: number; depth?: number; star?: boolean; menu: [string, () => void][]; press(): void }) {
  const { colors } = useLook();
  return <View style={{ flexDirection: 'row', alignItems: 'center', marginLeft: space.xl + depth * space.xl, paddingRight: space.s, borderBottomWidth: 1, borderColor: colors.line }}>
    <Press testID={id} onPress={press} style={{ flex: 1, flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, minHeight: 56 }}>
      <View style={{ width: 10, height: 10, borderRadius: 5, backgroundColor: dot(color, colors.quiet) }} />
      <T style={{ flex: 1 }}>{name}</T>
      {star && <Star size={14} color={colors.quiet} accessibilityLabel={S.tasks_favorite} />}
      <T kind="small" tone="quiet">{count}</T>
    </Press>
    <More id={`${id}-menu`} title={name} items={menu} />
  </View>;
}

export function ColorAsk({ close, pick }: { close(): void; pick(color: string): void }) {
  return <Choices title={S.tasks_colour} close={close} choices={COLORS.map((c) => ({ id: `colour-${c}`, name: c, run: () => pick(c) }))} />;
}

const sorts = ['manual', 'date', 'priority', 'name', 'added'];
const groups = ['none', 'section', 'date', 'priority', 'label', 'project'];
export function Order({ sort, group }: { sort: string | null; group: string | null }) {
  const [open, setOpen] = useState<'sort' | 'group' | null>(null);
  return <View style={{ flexDirection: 'row' }}>
    <Link id="tasks-sort" name={`${S.tasks_sort}: ${sort ?? 'default'}`} press={() => setOpen('sort')} />
    <Link id="tasks-group" name={`${S.tasks_group}: ${group ?? 'default'}`} press={() => setOpen('group')} />
    {open && <Choices title={open === 'sort' ? S.tasks_sort : S.tasks_group} close={() => setOpen(null)}
      choices={(open === 'sort' ? sorts : groups).map((k) => ({ id: `tasks-${open}-${k}`, name: k, run: () => void (open === 'sort' ? Tasks.sort(k) : Tasks.group(k)) }))} />}
  </View>;
}
