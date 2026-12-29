import { Slider, Switch } from 'heroui-native';
import { createContext, useContext, useEffect, useRef, useState, type ComponentRef, type ReactNode, type RefObject } from 'react';
import { TextInput, View, type TextInputProps } from 'react-native';
import Animated, { useAnimatedStyle, useSharedValue, withDelay, withTiming } from 'react-native-reanimated';
import { SettingsBridge, type Choices, type Settings, type Values } from '../bridge/settings';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { Chip } from '../tasks/Views';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

/** Kotlin sends the state when the first page starts listening; a page opened over the list starts from what that one was told. */
let last: Settings | null = null;
export function useSettings() {
  const [s, setS] = useState(() => last);
  useEffect(() => { const l = SettingsBridge.addListener('settings', (v) => setS((last = v))); return () => l.remove(); }, []);
  return s;
}
let looks: Choices | null = null;
/** Themes, colours and looks: they never change while the app runs. */
export const choices = () => (looks ??= SettingsBridge.choices());
export const set = <K extends keyof Values>(name: K, value: Values[K]) => SettingsBridge.set(name, value);
/** `strings.xml` keeps its `%1$s`; one argument is all these pages need. */
export const fill = (text: string, with_: string | number) => text.replace(/%1\$[sd]/, String(with_)).replace('%%', '%');

/** What a search hit looked for (a string's name), and how a part of the page says it is that. */
export const Found = createContext<{ key?: string; show(at: RefObject<ComponentRef<typeof View> | null>): void }>({ show: () => {} });
/** Lights up once and scrolls itself into view when the search asked for it. */
export function Find({ k, children }: { k: string; children: ReactNode }) {
  const { key, show } = useContext(Found); const { colors } = useLook();
  const ref = useRef<ComponentRef<typeof View>>(null); const lit = useSharedValue(0); const mine = key === k;
  useEffect(() => { if (mine) lit.value = withTiming(1, { duration: 200 }, () => { lit.value = withDelay(700, withTiming(0, { duration: 500 })); }); }, [mine]);
  const glow = useAnimatedStyle(() => ({ opacity: lit.value }));
  return (
    <View ref={ref} collapsable={false} onLayout={() => mine && show(ref)}>
      <Animated.View pointerEvents="none" style={[{ position: 'absolute', top: -6, bottom: -6, left: -8, right: -8, borderRadius: radius.picture, backgroundColor: colors.accentSoft }, glow]} />
      {children}
    </View>
  );
}

export function Group({ title, children }: { title: string; children: ReactNode }) {
  const { colors } = useLook();
  return (
    <View style={{ gap: space.s }}>
      <T kind="label" tone="quiet" accessibilityRole="header">{title}</T>
      <View style={{ gap: space.l, padding: space.l, borderRadius: radius.card, backgroundColor: colors.card }}>{children}</View>
    </View>
  );
}
export const Label = ({ children }: { children: ReactNode }) => <T kind="label" tone="quiet">{children}</T>;
export const Note = ({ id, children }: { id?: string; children: ReactNode }) => <T testID={id} kind="small" tone="quiet">{children}</T>;

export function Toggle({ id, label, note, on, set: change, disabled }: { id: string; label: string; note?: string; on: boolean; set(on: boolean): void; disabled?: boolean }) {
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, minHeight: 48 }}>
      <View style={{ flex: 1 }} importantForAccessibility="no-hide-descendants"><T>{label}</T>{!!note && <Note>{note}</Note>}</View>{/* the switch says both */}
      <Switch testID={id} accessibilityLabel={label} accessibilityHint={note} isSelected={on} isDisabled={disabled} onSelectedChange={change} />
    </View>
  );
}

export function Chips<V>({ options, value, set: change }: { options: [V, string, string][]; value: V; set(v: V): void }) {
  return <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>{options.map(([v, name, id]) => <Chip key={id} id={id} name={name} on={v === value} press={() => change(v)} />)}</View>;
}

export function Button({ id, label, press, primary, disabled }: { id: string; label: string; press(): void; primary?: boolean; disabled?: boolean }) {
  const { colors } = useLook();
  return (
    <Press testID={id} disabled={disabled} accessibilityState={{ disabled }} onPress={press}
      style={{ alignSelf: 'flex-start', paddingHorizontal: space.xl, borderRadius: radius.full, borderWidth: 1, borderColor: primary ? colors.accent : colors.outline, backgroundColor: primary ? colors.accent : undefined, opacity: disabled ? 0.4 : 1 }}>
      <T kind="label" style={primary ? { color: colors.onAccent } : undefined}>{label}</T>
    </Press>
  );
}

/** It owns its words: fed back from Kotlin while typing, the cursor would jump. */
export function TextBox({ id, label, value, set: change, ...rest }: { id: string; label: string; value: string; set(t: string): void } & TextInputProps) {
  const { colors } = useLook();
  return (
    <View style={{ gap: space.xs }}>
      <Label>{label}</Label>
      <TextInput testID={id} accessibilityLabel={label} defaultValue={value} onChangeText={change} placeholderTextColor={colors.quiet} autoCapitalize="none" autoCorrect={false} {...rest}
        style={[fonts.body, { color: colors.text, borderWidth: 1, borderColor: colors.line, borderRadius: radius.picture, paddingHorizontal: space.m, paddingVertical: space.s, minHeight: 48, textAlignVertical: rest.multiline ? 'top' : 'center' }]} />
    </View>
  );
}

/** A slider that writes when the finger lifts; `label` follows the finger. */
export function Range({ id, name, value, min, max, step, label, end }: { id: string; name: string; value: number; min: number; max: number; step: number; label(v: number): ReactNode; end(v: number): void }) {
  const [at, setAt] = useState(value);
  useEffect(() => setAt(value), [value]);
  const one = (v: number | number[]) => (Array.isArray(v) ? v[0]! : v);
  return (
    <View style={{ gap: space.s }}>
      {label(at)}
      <View testID={id} collapsable={false}>
        <Slider value={at} minValue={min} maxValue={max} step={step} onChange={(v) => setAt(one(v))} onChangeEnd={(v) => end(one(v))} accessibilityLabel={name}>
          <Slider.Track><Slider.Fill /><Slider.Thumb /></Slider.Track>
        </Slider>
      </View>
    </View>
  );
}
export { S };
