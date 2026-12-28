import { useIsFocused } from 'expo-router';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ComponentRef, type ReactNode } from 'react';
import { Pressable, StyleSheet, View, type StyleProp, type ViewStyle } from 'react-native';
import Animated, { useAnimatedStyle, useFrameCallback, useSharedValue, withTiming, type SharedValue } from 'react-native-reanimated';
import { Canvas, Fill, Shader, Skia } from 'react-native-skia';
import { NativeOrb } from '../bridge/shell';
import { Voice } from '../bridge/voice';
import { useLook } from '../design/look';
import { FADE, go, grow, press, useReduced } from '../design/motion';
import { rest, step, uniforms, type OrbMode, type Palette, type Rgb } from './dynamics';

/** The canvas has one size and is scaled, so growing never makes a new surface. */
const FULL = 320;
type Orb = { x: SharedValue<number>; y: SharedValue<number>; size: SharedValue<number>; level: SharedValue<number>; squeeze: SharedValue<number>; pulses: SharedValue<number>; show(id: number, x: number, y: number, size: number, mode: OrbMode, tone: Rgb | null): void; leave(id: number): void };
const Ctx = createContext<Orb | null>(null);
export const useOrb = () => useContext(Ctx)!;

export function OrbProvider({ children }: { children: ReactNode }) {
  const x = useSharedValue(0), y = useSharedValue(0), size = useSharedValue(0), level = useSharedValue(0), squeeze = useSharedValue(1), pulses = useSharedValue(0), seen = useSharedValue(0);
  const reduced = useReduced(); const [mode, setMode] = useState<OrbMode>('idle'); const tone = useSharedValue<Rgb | null>(null); const holder = useRef(0); const placed = useRef(false);
  const orb = useMemo<Orb>(() => ({
    x, y, size, level, squeeze, pulses,
    show(id, cx, cy, s, m, t) {
      if (holder.current < 0 && id > 0) return;   // in flight to a new card: the page it flies over has an orb of its own, which waits
      holder.current = id; tone.value = t; setMode(m);
      if (!placed.current) { placed.current = true; x.value = cx; y.value = cy; size.value = s; } else { x.value = go(cx, grow, reduced); y.value = go(cy, grow, reduced); size.value = go(s, grow, reduced); }
      seen.value = withTiming(1, { duration: FADE });
    },
    leave(id) { if (holder.current === id) requestAnimationFrame(() => { if (holder.current === id) { holder.current = 0; seen.value = withTiming(0, { duration: FADE }); } }); },
  }), [reduced]);
  useEffect(() => { const s = Voice.addListener('level', (l) => { level.value = withTiming(l.v, { duration: 60 }); }); return () => s.remove(); }, []);
  const box = useAnimatedStyle(() => ({ opacity: seen.value, transform: [{ translateX: x.value - FULL / 2 }, { translateY: y.value - FULL / 2 }, { scale: (size.value / FULL) * squeeze.value }] }));
  return (
    <Ctx.Provider value={orb}>
      {children}
      <Animated.View pointerEvents="none" style={[styles.layer, box]}><Drawn mode={mode} level={level} tone={tone} pulses={pulses} still={reduced} /></Animated.View>
    </Ctx.Provider>
  );
}

/** Our shaders are drawn here. The Mirage looks have none, and without Vulkan Skia draws nothing: Compose draws those. */
function Drawn(props: { mode: OrbMode; level: SharedValue<number>; tone: SharedValue<Rgb | null>; pulses: SharedValue<number>; still: boolean }) {
  const { orb, tones } = useLook();
  if (Skia.gpu.isAvailable !== false && Voice.orbShader(orb.style) != null) return <Picture {...props} />;
  const t = props.tone.value;
  return <NativeOrb style={{ width: FULL, height: FULL }} mode={props.mode} tone={t && (Object.keys(tones).find((n) => tones[n]!.orb.join() === t.join()) ?? null)} />;
}

function Picture({ mode, level, tone, pulses, still }: { mode: OrbMode; level: SharedValue<number>; tone: SharedValue<Rgb | null>; pulses: SharedValue<number>; still: boolean }) {
  const { palette, speed, glow, style } = useLook().orb; const colours: Palette = palette;
  const effect = useMemo(() => Skia.RuntimeEffect.Make(Voice.orbShader(style)!)!, [style]);
  const state = useSharedValue(rest()); const pulsed = useSharedValue(pulses.value); const u = useSharedValue(uniforms(rest(), FULL, colours, glow));
  const frame = useFrameCallback((f) => { const s = step(state.value, (f.timeSincePreviousFrame ?? 0) / 1000, mode, level.value, tone.value, speed); if (pulsed.value !== pulses.value) { pulsed.value = pulses.value; s.surge = 1; } state.value = s; u.value = uniforms(s, FULL, colours, glow); }, false);
  useEffect(() => { frame.setActive(!still && mode !== 'idle'); return () => frame.setActive(false); }, [still, mode]);   // at rest it is a still picture and costs nothing
  useEffect(() => { u.value = uniforms(state.value, FULL, colours, glow); }, [palette, glow]);
  return <Canvas style={{ width: FULL, height: FULL }}><Fill><Shader source={effect} uniforms={u} /></Fill></Canvas>;
}

let nextId = 1;
/** Where a page wants the orb. It is also the button: the picture above takes no touches. */
export function OrbSpot({ size, mode = 'idle', tone = null, onPress, testID, label, style }: { size: number; mode?: OrbMode; tone?: Rgb | null; onPress?: () => void; testID?: string; label: string; style?: StyleProp<ViewStyle> }) {
  const orb = useOrb(); const ref = useRef<ComponentRef<typeof View>>(null); const id = useRef(nextId++).current; const focused = useIsFocused(); const reduced = useReduced();
  const place = useCallback(() => ref.current?.measureInWindow((x, y, w, h) => { if (w > 0) orb.show(id, x + w / 2, y + h / 2, size, mode, tone); }), [orb, size, mode, tone]);
  useEffect(() => { if (focused) place(); else orb.leave(id); }, [focused, place]);
  useEffect(() => () => orb.leave(id), []);
  return <Pressable ref={ref} testID={testID} disabled={!onPress} accessibilityRole="button" accessibilityLabel={label} onLayout={() => focused && place()} onPress={onPress} style={[{ width: size, height: size, borderRadius: size / 2 }, style]}
    onPressIn={() => { orb.squeeze.value = go(0.92, press, reduced); }} onPressOut={() => { orb.squeeze.value = go(1, press, reduced); }} />;
}
const styles = StyleSheet.create({ layer: { position: 'absolute', left: 0, top: 0, width: FULL, height: FULL } });
