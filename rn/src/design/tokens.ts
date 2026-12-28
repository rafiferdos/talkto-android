import type { TextStyle } from 'react-native';
export const space = { xs: 4, s: 8, m: 12, l: 16, xl: 20, xxl: 24, huge: 32, vast: 48 } as const;
export const radius = { card: 28, sheet: 32, field: 24, picture: 16, full: 999 } as const;
export const tint = { dark: 0.14, light: 0.1, line: 0.22 } as const;
export const ORB = { home: 88, live: 220 } as const;
// "Bricolage", "Flex" and "Mono" are registered in ReactRuntime.kt from the font files of core:designsystem.
// Styles marked "words" may hold what the user said: their line height is at least 1.5 times the size, or Bangla vowel signs are cut off.
export const type = {
  display: { fontFamily: 'Bricolage', fontVariationSettings: { wght: 800 }, fontSize: 44, lineHeight: 48 },
  title: { fontFamily: 'Bricolage', fontVariationSettings: { wght: 800 }, fontSize: 26, lineHeight: 32 },
  noteTitle: { fontFamily: 'Flex', fontVariationSettings: { wght: 700 }, fontSize: 28, lineHeight: 42 },        // words
  cardTitle: { fontFamily: 'Flex', fontVariationSettings: { wght: 650 }, fontSize: 19, lineHeight: 29 },        // words
  body: { fontFamily: 'Flex', fontVariationSettings: { wght: 400 }, fontSize: 16, lineHeight: 26 },             // words
  label: { fontFamily: 'Flex', fontVariationSettings: { wght: 550 }, fontSize: 14, lineHeight: 21 },            // words
  small: { fontFamily: 'Flex', fontVariationSettings: { wght: 450 }, fontSize: 13, lineHeight: 20 },            // words
  clock: { fontFamily: 'Mono', fontSize: 15, lineHeight: 20 },
} satisfies Record<string, TextStyle>;
