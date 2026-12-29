import * as Haptics from 'expo-haptics';
import type { ComponentRef, Ref } from 'react';
import { Pressable, type PressableProps, type StyleProp, type View, type ViewStyle } from 'react-native';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { go, press, useReduced } from '../design/motion';

export const buzz = (k: 'light' | 'medium') => void Haptics.impactAsync(k === 'light' ? Haptics.ImpactFeedbackStyle.Light : Haptics.ImpactFeedbackStyle.Medium);
const Pressed = Animated.createAnimatedComponent(Pressable);
/** A button that gives under the finger, at least 48 dp. */
export function Press({ haptic, style, onPress, onPressIn, onPressOut, ...rest }: Omit<PressableProps, 'style'> & { ref?: Ref<ComponentRef<typeof View>>; haptic?: 'light' | 'medium'; style?: StyleProp<ViewStyle> }) {
  const s = useSharedValue(1); const reduced = useReduced(); const give = useAnimatedStyle(() => ({ transform: [{ scale: s.value }] }));
  return <Pressed accessibilityRole="button" {...rest} style={[{ minWidth: 48, minHeight: 48, alignItems: 'center', justifyContent: 'center', overflow: 'hidden' }, style, give]}
    onPressIn={(e) => { s.value = go(0.94, press, reduced); onPressIn?.(e); }} onPressOut={(e) => { s.value = go(1, press, reduced); onPressOut?.(e); }}
    onPress={(e) => { if (haptic) buzz(haptic); onPress?.(e); }} />;
}
