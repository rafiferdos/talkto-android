import { EllipsisVertical, GripVertical, Plus } from 'lucide-react-native';
import { useState, type ReactNode } from 'react';
import { TextInput, View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { Refine, type Style } from '../bridge/refine';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { buzz, Press } from '../ui/Press';
import { T } from '../ui/T';

const ROW = 56, MAX = 20;

function Field({ id, value, set, label, max, lines = false, width }: { id: string; value: string; set(t: string): void; label: string; max: number; lines?: boolean; width?: number }) {
  const { colors } = useLook();
  return (
    <View style={width ? { width } : { flex: lines ? undefined : 1 }}>
      <T kind="small" tone="quiet">{label}</T>
      <TextInput testID={id} defaultValue={value} onChangeText={set} maxLength={max} multiline={lines} accessibilityLabel={label}
        style={[fonts.body, { color: colors.text, borderWidth: 1, borderColor: colors.line, borderRadius: radius.picture, paddingHorizontal: space.m, paddingVertical: space.s, minHeight: lines ? 80 : 48, textAlignVertical: lines ? 'top' : 'center' }]} />
    </View>
  );
}

/** Name, emoji and instruction of one style. Save needs a name and an instruction. */
function Editor({ style, done }: { style: Style | null; done(saved: Style[] | null): void }) {
  const { colors } = useLook();
  const [emoji, setEmoji] = useState(style?.emoji ?? '✨'); const [name, setName] = useState(style?.name ?? ''); const [prompt, setPrompt] = useState(style?.prompt ?? '');
  const ok = !!name.trim() && !!prompt.trim();
  return (
    <View style={{ gap: space.s, paddingVertical: space.m }}>
      <View style={{ flexDirection: 'row', gap: space.s }}>
        <Field id="refine-style-emoji" value={emoji} set={setEmoji} label={S.refine_style_emoji} max={8} width={84} />
        <Field id="refine-style-name" value={name} set={setName} label={S.refine_style_name} max={24} />
      </View>
      <Field id="refine-style-prompt" value={prompt} set={setPrompt} label={S.refine_style_prompt} max={600} lines />
      <View style={{ flexDirection: 'row', gap: space.s }}>
        <Press testID="refine-style-save" disabled={!ok} accessibilityState={{ disabled: !ok }} onPress={() => done(Refine.saveStyle(style?.id ?? null, name, emoji, prompt))} style={{ paddingHorizontal: space.xl, borderRadius: radius.full, backgroundColor: colors.accent, opacity: ok ? 1 : 0.38 }}><T kind="label" style={{ color: colors.onAccent }}>{S.refine_style_save}</T></Press>
        <Press testID="refine-style-cancel" onPress={() => done(null)} style={{ paddingHorizontal: space.l, borderRadius: radius.full }}><T kind="label">{S.refine_style_cancel}</T></Press>
      </View>
    </View>
  );
}

function Row({ s, on, run, move, more, open }: { s: Style; on: boolean; run(): void; move(by: number): void; more(): void; open: ReactNode }) {
  const { colors } = useLook();
  const dy = useSharedValue(0), held = useSharedValue(0);
  const drag = Gesture.Pan().activateAfterLongPress(300)
    .onStart(() => { held.value = 1; scheduleOnRN(buzz, 'light'); }).onUpdate((e) => { dy.value = e.translationY; })
    .onEnd((e) => { scheduleOnRN(move, Math.round(e.translationY / ROW)); }).onFinalize(() => { held.value = 0; dy.value = 0; });
  const lifted = useAnimatedStyle(() => ({ transform: [{ translateY: dy.value }], zIndex: held.value, backgroundColor: held.value ? colors.top : 'transparent' }), [colors]);
  return (
    <Animated.View style={[{ borderTopWidth: 1, borderColor: colors.line }, lifted]}>
      <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: ROW }}>
        <GestureDetector gesture={drag}><View testID={`refine-style-handle-${s.id}`} collapsable={false} accessibilityLabel={S.refine_style_drag} style={{ width: 40, height: ROW, alignItems: 'center', justifyContent: 'center' }}><GripVertical size={18} color={colors.quiet} /></View></GestureDetector>
        <Press testID={`refine-style-${s.id}`} disabled={!on} accessibilityState={{ disabled: !on }} onPress={run}
          accessibilityActions={[{ name: 'up', label: S.refine_style_move_up }, { name: 'down', label: S.refine_style_move_down }]} onAccessibilityAction={(e) => move(e.nativeEvent.actionName === 'up' ? -1 : 1)}
          style={{ flex: 1, flexDirection: 'row', justifyContent: 'flex-start', gap: space.s, opacity: on ? 1 : 0.38 }}>
          <T kind="title" style={{ width: 36 }}>{s.emoji}</T>
          <View style={{ flex: 1 }}><T kind="cardTitle" numberOfLines={1}>{s.name}</T><T kind="small" tone="quiet" numberOfLines={1}>{s.prompt}</T></View>
        </Press>
        <Press testID={`refine-style-menu-${s.id}`} accessibilityLabel={S.refine_style_more} onPress={more} style={{ borderRadius: radius.full }}><EllipsisVertical size={20} color={colors.quiet} /></Press>
      </View>
      {open}
    </Animated.View>
  );
}

/** The person's own instructions: run, add, edit, delete, drag into another order. */
export function Styles({ on, run }: { on: boolean; run(s: Style): void }) {
  const { colors } = useLook();
  const [styles, setStyles] = useState(() => Refine.styles());
  const [editing, setEditing] = useState<string | null>(null);   // a style id, or 'new'
  const [menu, setMenu] = useState<string | null>(null);
  const done = (saved: Style[] | null) => { if (saved) setStyles(saved); setEditing(null); };
  const item = (id: string, label: string, press: () => void) => <Press testID={id} onPress={press} style={{ paddingHorizontal: space.l, borderRadius: radius.full }}><T kind="label">{label}</T></Press>;
  return (
    <View>
      {styles.map((s) => editing === s.id ? <Editor key={s.id} style={s} done={done} /> : (
        <Row key={s.id} s={s} on={on} run={() => run(s)} more={() => setMenu(menu === s.id ? null : s.id)} move={(by) => { if (by) setStyles(Refine.moveStyle(s.id, by)); }}
          open={menu === s.id && <View style={{ flexDirection: 'row', justifyContent: 'flex-end' }}>
            {item(`refine-style-edit-${s.id}`, S.refine_style_edit, () => { setMenu(null); setEditing(s.id); })}
            {item(`refine-style-delete-${s.id}`, S.refine_style_delete, () => { setMenu(null); setStyles(Refine.deleteStyle(s.id)); })}
          </View>} />
      ))}
      <View style={{ borderTopWidth: 1, borderColor: colors.line }}>
        {editing === 'new' ? <Editor style={null} done={done} /> : styles.length < MAX && (
          <Press testID="refine-style-add" disabled={!on} accessibilityState={{ disabled: !on }} onPress={() => setEditing('new')} style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, minHeight: ROW, paddingHorizontal: space.m, opacity: on ? 1 : 0.38 }}>
            <Plus size={18} color={colors.quiet} /><T kind="cardTitle">{S.refine_style_add}</T>
          </Press>
        )}
      </View>
    </View>
  );
}
