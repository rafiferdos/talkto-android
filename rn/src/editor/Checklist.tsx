import { Check, GripVertical, Plus, X } from 'lucide-react-native';
import { useEffect, useRef, type ComponentRef } from 'react';
import { TextInput, View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, { LinearTransition, useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { editor, type Item, type Note } from '../bridge/editor';
import { useLook } from '../design/look';
import { go, move, useReduced } from '../design/motion';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { buzz, Press } from '../ui/Press';
import { T } from '../ui/T';
import { useOwnText } from './own';

// Android says Enter a second time, on the key's way up, to the row that has just taken the focus
let added = 0;

function Line({ k, item, focus, readOnly, height, onDrop }: { k: string; item: Item; focus: boolean; readOnly: boolean; height(h: number): void; onDrop?(dy: number): void }) {
  const { colors } = useLook(); const reduced = useReduced();
  const field = useRef<ComponentRef<typeof TextInput>>(null);
  const [text, setText] = useOwnText(item.text, (t) => void editor.item(k, 'text', item.key, t));
  useEffect(() => { if (focus) { field.current?.focus(); void editor.item(k, 'focused', item.key); } }, [focus]);
  const dy = useSharedValue(0), held = useSharedValue(0);
  const drag = Gesture.Pan().enabled(!readOnly && !!onDrop)
    .onStart(() => { held.value = 1; scheduleOnRN(buzz, 'light'); }).onUpdate((e) => { dy.value = e.translationY; })
    .onEnd((e) => { scheduleOnRN(onDrop!, e.translationY); }).onFinalize(() => { held.value = 0; dy.value = go(0, move, reduced); });
  const lifted = useAnimatedStyle(() => ({ transform: [{ translateY: dy.value }], zIndex: held.value, backgroundColor: held.value ? colors.raised : 'transparent' }), [colors]);
  return (
    <Animated.View layout={LinearTransition.springify().mass(1).stiffness(380).damping(36)} style={lifted} onLayout={(e) => height(e.nativeEvent.layout.height)}>
      <View testID={`item-${item.key}`} collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', paddingHorizontal: space.xs, borderRadius: radius.picture }}>
        {onDrop ? <GestureDetector gesture={drag}><View testID={`grip-${item.key}`} collapsable={false} style={{ width: 32, height: 48, alignItems: 'center', justifyContent: 'center' }}><GripVertical size={18} color={colors.quiet} /></View></GestureDetector> : <View style={{ width: 32 }} />}
        <Press testID={`check-${item.key}`} accessibilityRole="checkbox" accessibilityLabel={S.editor_check_item} accessibilityState={{ checked: item.checked }} disabled={readOnly} haptic="light" onPress={() => void editor.item(k, 'toggle', item.key)}>
          <View style={{ width: 22, height: 22, borderRadius: 7, borderWidth: 2, borderColor: item.checked ? colors.accent : colors.quiet, backgroundColor: item.checked ? colors.accent : undefined, alignItems: 'center', justifyContent: 'center' }}>{item.checked && <Check size={14} color={colors.onAccent} strokeWidth={3} />}</View>
        </Press>
        <TextInput ref={field} testID={`item-field-${item.key}`} value={text} onChangeText={setText} editable={!readOnly} multiline submitBehavior="submit" returnKeyType="next" placeholder={S.editor_item_hint} placeholderTextColor={colors.quiet}
          onSubmitEditing={() => { if (Date.now() - added < 300) return; added = Date.now(); void editor.item(k, 'after', item.key); }} onKeyPress={(e) => { if (e.nativeEvent.key === 'Backspace' && text === '') void editor.item(k, 'remove', item.key); }}
          style={[fonts.body, { flex: 1, padding: 0, paddingVertical: space.s, color: item.checked ? colors.quiet : colors.text, textDecorationLine: item.checked ? 'line-through' : 'none' }]} />
        <Press testID={`remove-${item.key}`} accessibilityLabel={S.editor_remove_item} disabled={readOnly} onPress={() => void editor.item(k, 'remove', item.key)}><X size={18} color={colors.quiet} /></Press>
      </View>
    </Animated.View>
  );
}

/** The open items, a line to add one, then what is done. A grip drags an open item to another place. */
export function Checklist({ k, note }: { k: string; note: Note }) {
  const { colors } = useLook();
  const heights = useRef(new Map<number, number>()).current;
  const open = note.items.filter((i) => !i.checked), done = note.items.filter((i) => i.checked);
  const drop = (from: number) => (dy: number) => {
    // the new place is the number of rows the dragged one's middle has passed
    const h = open.map((i) => heights.get(i.key) ?? 48);
    const middle = h.slice(0, from).reduce((a, b) => a + b, 0) + h[from]! / 2 + dy;
    let to = 0, top = 0;
    for (let i = 0; i < h.length; i++) { if (i === from) continue; if (middle > top + h[i]! / 2) to++; top += h[i]!; }
    if (to !== from) void editor.item(k, 'move', open[from]!.key, String(to));
  };
  const line = (item: Item, at: number) => <Line key={item.key} k={k} item={item} focus={note.focus === item.key} readOnly={note.recording} height={(h) => heights.set(item.key, h)} onDrop={item.checked ? undefined : drop(at)} />;
  return (
    <View style={{ paddingTop: space.s }}>
      {open.map(line)}
      <Press testID="editor-add-item" disabled={note.recording} onPress={() => void editor.item(k, 'after', -1)} style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, paddingHorizontal: space.huge }}>
        <Plus size={18} color={colors.quiet} /><T tone="quiet">{S.editor_add_item}</T>
      </Press>
      {done.length > 0 && <Animated.View layout={LinearTransition.duration(160)}><T kind="label" tone="quiet" style={{ paddingHorizontal: space.xl, paddingVertical: space.s }}>{`${S.editor_show_completed} (${done.length})`}</T></Animated.View>}
      {done.map(line)}
    </View>
  );
}
