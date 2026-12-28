import type { Look } from '../bridge/shell';
import type { Row } from '../bridge/home';
import { mix } from './mix';
import { tint } from './tokens';

/** A note card's ground: the card colour with its tones mixed in; several tones run across it in the order they were spoken. */
export function cardFill(mood: Row['mood'], { dark, colors, tones }: Pick<Look, 'dark' | 'colors' | 'tones'>): { color: string; gradient?: string } {
  const named = [...new Set((mood ?? []).map((m) => m.tone).filter((t): t is string => !!t && !!tones[t]))];
  const toned = (t: string | null) => (t && tones[t] ? mix(colors.card, tones[t]!.bg, dark ? tint.dark : tint.light) : colors.card);
  if (named.length === 0) return { color: colors.card };
  if (named.length === 1) return { color: toned(named[0]!) };
  const all = mood!.reduce((n, m) => n + m.words, 0);
  const at = (word: number) => { let seen = 0; for (const m of mood!) if (word < (seen += m.words)) return m.tone; return mood![mood!.length - 1]!.tone; };
  const stops = [0, 1, 2, 3].map((i) => `${toned(at(((i + 0.5) / 4) * all))} ${Math.round((i / 3) * 100)}%`);
  return { color: colors.card, gradient: `linear-gradient(90deg, ${stops.join(', ')})` };
}
