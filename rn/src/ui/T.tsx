import { Text, type TextProps } from 'react-native';
import { useLook } from '../design/look';
import { type } from '../design/tokens';

export type TProps = TextProps & { kind?: keyof typeof type; tone?: 'text' | 'quiet' | 'accent' | 'onInverse' | 'danger' };
/** The only place that puts a font on a Text. The app's own big words stop growing at 130 %; what the user said grows freely. */
export function T({ kind = 'body', tone = 'text', style, ...rest }: TProps) {
  const { colors } = useLook();
  return <Text maxFontSizeMultiplier={kind === 'display' || kind === 'title' ? 1.3 : undefined} {...rest} style={[type[kind], { color: colors[tone] }, style]} />;
}
