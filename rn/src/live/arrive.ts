import type { ComponentRef } from 'react';
import type { View } from 'react-native';
type Box = ComponentRef<typeof View>;

/** Where a new note's card will be: each card on Home says where it is, and Home says how to bring one into view. */
type Spot = { view: Box; color: string };
export const cards = new Map<number, Spot>();
export let reveal: ((id: number) => void) | null = null;
export const onReveal = (f: ((id: number) => void) | null) => { reveal = f; };

export type Place = { x: number; y: number; w: number; h: number; r: number; color: string };
const later = (ms: number) => new Promise((r) => setTimeout(r, ms));
/** Waits, at most 600 ms, until Home shows the note, and says where its card is. Null when there is no place for it. */
export async function placeOf(id: number, height: number): Promise<Place | null> {
  for (const end = Date.now() + 600; Date.now() < end; await later(50)) {
    const spot = cards.get(id);
    const at = spot && await new Promise<Place | null>((r) => { spot.view.measureInWindow((x, y, w, h) => r(w > 0 && y > 0 && y < height - 96 ? { x, y, w, h, r: 28, color: spot.color } : null)); setTimeout(() => r(null), 100); });
    if (at) return at;
    reveal?.(id);   // below the screen (pinned notes stand above it), or not in the list yet
  }
  return null;
}
