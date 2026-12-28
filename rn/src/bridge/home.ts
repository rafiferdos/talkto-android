import { NativeModule, requireNativeModule } from 'expo';
export type Mark = [number, number];
export type Chips = { lists: boolean; images: boolean; voice: boolean; tone: string | null; colour: string | null };
export type ChipKind = keyof Chips;
export type Facets = { voice: number; lists: number; images: number; tones: [string, number][]; colours: [string, number][] };
export type Row = {
  id: number; title: string; text: string; time: string; pinned: boolean; tone: string | null; color: string;
  /** The tones in spoken order, with how many words each covers. */
  mood: { tone: string | null; words: number }[] | null;
  items: { open: string[]; more: number; done: number } | null;
  /** Where the searched words stand, as [start, end). */
  marks: { title: Mark[]; text: Mark[]; items: Mark[][] | null }; labels: string[]; image: string | null; audio: string | null;
};
export type HomePage = { search: string; chips: Chips; facets: Facets; section: 'Notes' | 'Archive' | 'Trash'; label: string | null; narrowed: boolean; loaded: boolean; compact: boolean; labels: string[]; selected: number[]; tasksToday: number; sections: { key: string; title: string; rows: Row[] }[] };
export type Snack = { id: number; kind: 'Archived' | 'Unarchived' | 'Trashed' | 'Restored' | 'Deleted' | 'Copied' | 'Duplicated' | 'TrashEmptied'; count: number; undo: boolean };
export type Act = 'none' | 'all' | 'pin' | 'archive' | 'trash' | 'restore' | 'forever' | 'copy' | 'duplicate' | 'emptyTrash';
declare class HomeNative extends NativeModule<{ state(p: HomePage): void; snack(s: Snack): void }> {
  open(): Promise<void>; search(text: string): Promise<void>; chip(kind: ChipKind, value: string | null): Promise<void>; endSearch(): Promise<void>; section(s: HomePage['section']): Promise<void>; label(name: string): Promise<void>; compact(): Promise<void>;
  select(id: number): Promise<void>; one(id: number, what: 'pin' | 'archive' | 'trash'): Promise<void>; act(what: Act): Promise<void>; colour(name: string): Promise<void>; undo(id: number): Promise<void>; clip(path: string): Promise<{ bars: number[]; seconds: number } | null>;
}
export const Home = requireNativeModule<HomeNative>('TalktoHome');
