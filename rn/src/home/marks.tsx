import { useEffect, useState, type ReactNode } from 'react';
import { Text } from 'react-native';
import type { Mark } from '../bridge/home';
import { useLook } from '../design/look';
import { useReduced } from '../design/motion';

/** A text with the searched words marked. A new search sweeps its marks in from the left, once. */
export function Marked({ text, marks }: { text: string; marks: Mark[] | undefined }) {
  const { colors } = useLook(); const reduced = useReduced(); const [swept, setSwept] = useState(reduced ? 1 : 0);
  const key = marks?.map((m) => m[1] - m[0]).join() ?? '';
  useEffect(() => {
    if (!key || reduced) return void setSwept(1);
    let frame = 0; const start = Date.now();
    const step = () => { const p = Math.min(1, (Date.now() - start) / 220); setSwept(p); if (p < 1) frame = requestAnimationFrame(step); };
    step();
    return () => cancelAnimationFrame(frame);
  }, [key, reduced]);
  if (!marks?.length) return text;
  const out: ReactNode[] = []; let at = 0;
  for (const [from, to] of marks) {
    const upTo = from + Math.round((to - from) * swept);
    out.push(text.slice(at, from), <Text key={from} style={{ backgroundColor: colors.accent + '4D' }}>{text.slice(from, upTo)}</Text>);
    at = upTo;
  }
  out.push(text.slice(at));
  return out;
}
