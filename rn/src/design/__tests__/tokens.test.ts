import { P, S, fmt, plural } from '../../strings';
import { type } from '../tokens';
const words = ['noteTitle', 'cardTitle', 'body', 'label', 'small'] as const;
test.each(words)('%s has room for Bangla vowel signs', (k) => { const s = type[k]; expect(s.lineHeight / s.fontSize).toBeGreaterThanOrEqual(1.5); expect(s).not.toHaveProperty('letterSpacing'); });
test('words from strings.xml', () => { expect(fmt(S.voice_saved_tone, 'Happy')).toBe('Voice note saved. It sounded Happy.'); expect(plural(P.selected_count, 3)).toBe('3 selected'); expect(S.empty_trash_text).toContain("can't"); });
