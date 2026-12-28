import { Easing, useReducedMotion, withSpring, withTiming } from 'react-native-reanimated';
// mass is written out on purpose: Reanimated 4 uses 4 when it is missing, and every spring then feels heavy.
export const press = { mass: 1, stiffness: 600, damping: 34 } as const;
export const move = { mass: 1, stiffness: 380, damping: 36 } as const;
export const grow = { mass: 1, stiffness: 240, damping: 28 } as const;
export const FADE = 160;
type Spring = { mass: number; stiffness: number; damping: number; overshootClamping?: boolean };
/** A spring, or a short fade when the phone has animations removed. Call it inside worklets and handlers alike. */
export function go(to: number, spring: Spring, reduced: boolean, done?: (finished?: boolean) => void) {
  'worklet';
  return reduced ? withTiming(to, { duration: 120, easing: Easing.out(Easing.quad) }, done) : withSpring(to, spring, done);
}
export const useReduced = useReducedMotion;
