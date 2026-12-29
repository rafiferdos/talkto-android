import type { Part } from '../bridge/refine';
import { useLook } from '../design/look';
import { T } from '../ui/T';

/** Words that stay as they are, new words on a raised fill with an underline, removed words struck through. No accent colour. */
export function Diff({ parts }: { parts: Part[] }) {
  const { colors } = useLook();
  return <T testID="refine-diff">{parts.map((p, i) => p.kind === 'Same' ? p.text : <T key={i} style={p.kind === 'Insert'
    ? { backgroundColor: colors.top, color: colors.text, textDecorationLine: 'underline' }
    : { color: colors.quiet, textDecorationLine: 'line-through' }}>{p.text}</T>)}</T>;
}
