import { Plus } from 'lucide-react-native';
import { useMemo } from 'react';
import { ScrollView, TextInput, View } from 'react-native';
import { Tasks } from '../bridge/tasks';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

/** The typed line. What quick add reads out of it lights up as you type and stands under it, so nothing is a surprise. */
export function QuickAdd({ text, change, add }: { text: string; change(t: string): void; add(): void }) {
  const { colors } = useLook();
  const marks = useMemo(() => Tasks.marks(text), [text]);
  const read = useMemo(() => (text.trim() ? Tasks.read(text) : []), [text]);
  const parts: { text: string; lit: boolean }[] = [];
  let at = 0;
  for (const [from, to] of [...marks].sort((a, b) => a[0] - b[0])) {
    if (to <= at) continue;
    const start = Math.max(from, at);
    if (start > at) parts.push({ text: text.slice(at, start), lit: false });
    parts.push({ text: text.slice(start, to), lit: true }); at = to;
  }
  if (at < text.length) parts.push({ text: text.slice(at), lit: false });
  return (
    <View style={{ flex: 1 }}>
      {read.length > 0 && <ScrollView horizontal testID="quickadd-preview" keyboardShouldPersistTaps="handled" contentContainerStyle={{ gap: space.m, paddingHorizontal: space.l, paddingBottom: space.xs }}>
        {read.map((r, i) => <T key={`${r.tag}${i}`} testID={r.tag} kind="small" tone="quiet">{r.value}</T>)}
      </ScrollView>}
      <View style={{ flexDirection: 'row', alignItems: 'center', borderRadius: radius.full, backgroundColor: colors.raised, paddingLeft: space.l }}>
        <TextInput autoCorrect testID="task-new-field" onChangeText={change} onSubmitEditing={add} submitBehavior="submit" returnKeyType="done" placeholder={S.tasks_new_hint} placeholderTextColor={colors.quiet}
          style={[fonts.body, { flex: 1, color: colors.text, paddingVertical: space.s }]}>
          {parts.map((p, i) => <T key={i} style={p.lit ? { backgroundColor: colors.top, fontVariationSettings: { wght: 650 } } : undefined}>{p.text}</T>)}
        </TextInput>
        <Press testID="task-new-add" accessibilityLabel={S.tasks_new_add} onPress={add} style={{ borderRadius: radius.full }}><Plus size={22} color={colors.text} /></Press>
      </View>
    </View>
  );
}
