import { router, useFocusEffect } from 'expo-router';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, type ComponentRef, type ReactNode } from 'react';
import { BackHandler, Pressable, useWindowDimensions, View, type PressableProps } from 'react-native';
import Animated, { interpolate, useAnimatedStyle, useSharedValue, type SharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { go, grow, useReduced } from '../design/motion';

type Rect = { x: number; y: number; w: number; h: number; r: number; color: string };
type Hero = { from: SharedValue<Rect>; p: SharedValue<number> };
const Ctx = createContext<Hero | null>(null);
const useHero = () => useContext(Ctx)!;
export function HeroProvider({ children }: { children: ReactNode }) {
  const from = useSharedValue<Rect>({ x: 0, y: 0, w: 1, h: 1, r: 28, color: '#171A21' }), p = useSharedValue(0);
  return <Ctx.Provider value={useMemo(() => ({ from, p }), [])}>{children}</Ctx.Provider>;
}
/** The page behind: sinks back while something grows out of it. */
export function HeroStage({ children }: { children: ReactNode }) {
  const { p } = useHero(); const s = useAnimatedStyle(() => ({ transform: [{ scale: interpolate(p.value, [0, 1], [1, 0.94]) }], opacity: interpolate(p.value, [0, 1], [1, 0.45]) }));
  return <Animated.View style={[{ flex: 1 }, s]}>{children}</Animated.View>;
}
/** A card that can become a page. */
export function HeroCard({ href, color, radius = 28, children, ...rest }: PressableProps & { href: string; color: string; radius?: number; children: ReactNode }) {
  const { from } = useHero(); const ref = useRef<ComponentRef<typeof View>>(null);
  return <Pressable ref={ref} {...rest} onPress={() => ref.current?.measureInWindow((x, y, w, h) => { from.value = { x, y, w, h, r: radius, color }; router.push(href as never); })}>{children}</Pressable>;
}
/** The page that grew out of the card. Its route is a transparent modal without an animation of its own. */
export function HeroPage({ color, children }: { color: string; children: (close: () => void) => ReactNode }) {
  const { from, p } = useHero(); const { width, height } = useWindowDimensions(); const reduced = useReduced(); const leaving = useRef(false);
  const close = useCallback(() => { if (leaving.current) return; leaving.current = true; p.value = go(0, grow, reduced, () => { 'worklet'; scheduleOnRN(router.back); }); }, [reduced]);
  useEffect(() => { p.value = 0; p.value = go(1, grow, reduced); return () => { p.value = 0; }; }, []);
  // only while it is in front: a page above this one gets its own Back, or this one closes underneath it and leaves a dead page over Home
  useFocusEffect(useCallback(() => { const b = BackHandler.addEventListener('hardwareBackPress', () => { close(); return true; }); return () => b.remove(); }, [close]));
  const box = useAnimatedStyle(() => { const f = from.value, t = Math.min(Math.max(p.value, 0), 1); return { left: interpolate(t, [0, 1], [f.x, 0]), top: interpolate(t, [0, 1], [f.y, 0]), width: interpolate(t, [0, 1], [f.w, width]), height: interpolate(t, [0, 1], [f.h, height]), borderRadius: interpolate(t, [0, 1], [f.r, 0]) }; });
  const inside = useAnimatedStyle(() => ({ opacity: interpolate(p.value, [0.15, 0.6], [0, 1], 'clamp') }));
  return <Animated.View style={[{ position: 'absolute', overflow: 'hidden', backgroundColor: color }, box]}><Animated.View style={[{ width, height }, inside]}>{children(close)}</Animated.View></Animated.View>;
}
