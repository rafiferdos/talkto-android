import { router, useFocusEffect } from 'expo-router';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, type ComponentRef, type ReactNode } from 'react';
import { BackHandler, Pressable, useWindowDimensions, View, type PressableProps } from 'react-native';
import { Gesture } from 'react-native-gesture-handler';
import Animated, { interpolate, interpolateColor, useAnimatedStyle, useSharedValue, type SharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { go, grow, useReduced } from '../design/motion';

type Rect = { x: number; y: number; w: number; h: number; r: number; color: string };
type Hero = { from: SharedValue<Rect>; p: SharedValue<number>; sink: SharedValue<number> };
const Ctx = createContext<Hero | null>(null);
const Leave = createContext<() => void>(() => {});
/** A drag down on the top of a page puts it back into its card: the page follows the finger, and letting go low or fast closes it. It can be caught on the way. */
export function useHeroDrag() {
  const { p } = useHero(); const close = useContext(Leave); const { height } = useWindowDimensions(); const reduced = useReduced(); const start = useSharedValue(1);
  return useMemo(() => Gesture.Pan().activeOffsetY(12).failOffsetX([-24, 24])
    .onStart(() => { start.value = p.value; p.value = start.value; })
    .onUpdate((e) => { p.value = Math.min(1, Math.max(0.4, start.value - (e.translationY / height) * 0.9)); })
    .onEnd((e) => { if ((e.translationY > 140 && e.velocityY > -200) || e.velocityY > 900) scheduleOnRN(close); else p.value = go(1, grow, reduced); }), [close, height, reduced]);
}
const useHero = () => useContext(Ctx)!;
export function HeroProvider({ children }: { children: ReactNode }) {
  const from = useSharedValue<Rect>({ x: 0, y: 0, w: 1, h: 1, r: 28, color: '#171A21' }), p = useSharedValue(0), sink = useSharedValue(0);
  return <Ctx.Provider value={useMemo(() => ({ from, p, sink }), [])}>{children}</Ctx.Provider>;
}
/** The page behind: sinks back while something grows out of it. */
export function HeroStage({ children }: { children: ReactNode }) {
  const { p, sink } = useHero(); const s = useAnimatedStyle(() => { const t = Math.max(p.value, sink.value); return { transform: [{ scale: interpolate(t, [0, 1], [1, 0.94]) }], opacity: interpolate(t, [0, 1], [1, 0.45]) }; });
  return <Animated.View style={[{ flex: 1 }, s]}>{children}</Animated.View>;
}
/** The page behind sinks too while a page without a card stands over it (the recording page). */
export function useSink() {
  const { sink } = useHero(); const reduced = useReduced();
  const surface = useCallback(() => { sink.value = go(0, grow, reduced); }, [reduced]);
  useEffect(() => { sink.value = go(1, grow, reduced); return surface; }, []);
  return surface;
}
/** The next page to grow out of a card grows from here. */
export function useGrowFrom() {
  const { from } = useHero();
  return useCallback((r: Rect) => { from.value = r; }, []);
}
/** A card that can become a page. */
export function HeroCard({ href, color, radius = 28, children, onPress, seen, ...rest }: PressableProps & { href: string; color: string; radius?: number; children: ReactNode; seen?(view: ComponentRef<typeof View>): () => void }) {
  const { from } = useHero(); const ref = useRef<ComponentRef<typeof View>>(null);
  useEffect(() => (ref.current ? seen?.(ref.current) : undefined), [seen]);
  return <Pressable ref={ref} {...rest} onPress={onPress ?? (() => ref.current?.measureInWindow((x, y, w, h) => { from.value = { x, y, w, h, r: radius, color }; router.push(href as never); }))}>{children}</Pressable>;
}
/** The page that grew out of the card. Its route is a transparent modal without an animation of its own. */
export function HeroPage({ color, children }: { color: string; children: (close: () => void) => ReactNode }) {
  const { from, p } = useHero(); const { width, height } = useWindowDimensions(); const reduced = useReduced(); const leaving = useRef(false); const late = useRef<ReturnType<typeof setTimeout>>(undefined);
  const close = useCallback(() => { if (leaving.current) return; leaving.current = true; if (p.value < 0.01) { p.value = 0; router.back(); return; }   // a Back before the card began to grow: nothing to shrink, and a spring from 0 to 0 left the page there
    let gone = false; const pop = () => { if (gone) return; gone = true; try { if (router.canGoBack()) router.back(); } catch { /* the window was closed before the timer ran: there is no page to leave */ } };
    late.current = setTimeout(pop, 1200);
    // clamped: the page is gone the moment it is back at the card. Left to settle, its tail kept the card blank and the orb hidden for half a second more
    p.value = go(0, { ...grow, overshootClamping: true }, reduced, () => { 'worklet'; scheduleOnRN(pop); }); }, [reduced]);
  // Both timers are a safety net: about once in forty runs a fast Back left a page at card size with nothing in it, over Home. The cause was not found.
  useEffect(() => { p.value = 0; p.value = go(1, grow, reduced); const t = setTimeout(() => { if (!leaving.current && p.value < 0.99) p.value = 1; }, 1200); return () => { clearTimeout(t); clearTimeout(late.current); p.value = 0; }; }, []);
  // only while it is in front: a page above this one gets its own Back, or this one closes underneath it and leaves a dead page over Home
  useFocusEffect(useCallback(() => { const b = BackHandler.addEventListener('hardwareBackPress', () => { close(); return true; }); return () => b.remove(); }, [close]));
  const box = useAnimatedStyle(() => { const f = from.value, t = Math.min(Math.max(p.value, 0), 1); return { opacity: interpolate(t, [0, 0.12], [0, 1], 'clamp'), backgroundColor: interpolateColor(t, [0, 0.5], [f.color, color]), left: interpolate(t, [0, 1], [f.x, 0]), top: interpolate(t, [0, 1], [f.y, 0]), width: interpolate(t, [0, 1], [f.w, width]), height: interpolate(t, [0, 1], [f.h, height]), borderRadius: interpolate(t, [0, 1], [f.r, 0]) }; }, [color]);
  const inside = useAnimatedStyle(() => ({ opacity: interpolate(p.value, [0.15, 0.6], [0, 1], 'clamp') }));
  return <Animated.View style={[{ position: 'absolute', overflow: 'hidden' }, box]}><Animated.View style={[{ width, height }, inside]}><Leave.Provider value={close}>{children(close)}</Leave.Provider></Animated.View></Animated.View>;
}
