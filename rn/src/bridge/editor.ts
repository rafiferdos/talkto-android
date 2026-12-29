import { requireNativeModule, requireNativeView, type NativeModule } from 'expo';
import type { Ref } from 'react';
import type { StyleProp, ViewStyle } from 'react-native';

export type Format = 'undo' | 'redo' | 'bold' | 'italic' | 'underline' | 'strike' | 'size' | 'colour' | 'highlight' | 'heading' | 'code' | 'bullets' | 'numbers' | 'link' | 'clear';
export type FormatState = { selected: boolean; undo: boolean; redo: boolean; bold: boolean; italic: boolean; underline: boolean; strike: boolean; heading: 0 | 1 | 2 | 3; code: boolean; bullets: boolean; numbers: boolean; link: string | null; size: number | null; color: string | null; highlight: string | null };
export type Item = { key: number; text: string; checked: boolean };
export type Note = {
  loaded: boolean; id: number; kind: 'Text' | 'List'; title: string; html: string | null; body: string; rev: number; enrich: string | null;
  items: Item[]; focus: number | null; color: string; labels: string[]; allLabels: string[]; images: { path: string; uri: string }[];
  pinned: boolean; archived: boolean; audio: string | null; model: { id: string; name: string; tones: boolean } | null; language: string | null; accent: string | null; recording: boolean; modelUndo: boolean;
};
export type Palette = { colours: [name: string, hex: string][]; text: string[]; highlight: string[] };

declare class EditorNative extends NativeModule<{ note(e: { key: string; note: Note }): void }> {
  open(id: number, kind: 'Text' | 'List', label: string): Promise<string>;
  title(key: string, t: string): Promise<void>;
  words(key: string, body: string, html: string): Promise<void>;
  item(key: string, what: 'text' | 'toggle' | 'after' | 'remove' | 'focused' | 'move', row: number, text?: string): Promise<void>;
  set(key: string, what: 'colour' | 'label' | 'pin' | 'archive' | 'kind' | 'removeImage', value?: string): Promise<void>;
  apply(key: string, text: string | null, title: string | null): Promise<void>;
  undoRefine(key: string): Promise<void>;
  applyModel(key: string, model: string, text: string, enrich: string): Promise<void>;
  undoModel(key: string): Promise<void>;
  addImage(key: string): Promise<void>;
  copy(key: string, lens: boolean): Promise<void>;
  flush(key: string): Promise<{ trashedEmpty: boolean }>;
  trash(key: string): Promise<void>;
  close(key: string): Promise<void>;
  palette(): Palette;
}

export const editor = requireNativeModule<EditorNative>('TalktoEditor');

// The first state of a page can be said before `open` has answered with its key, so the last one of every key is kept.
const latest = new Map<string, Note>();
editor.addListener('note', (e) => latest.set(e.key, e.note));
export const lastNote = (key: string) => latest.get(key);
export const forget = (key: string) => latest.delete(key);

export type NoteBodyRef = { format(what: Format, value: string | null): Promise<void>; focusEnd(): Promise<void> };
type Event<T> = (e: { nativeEvent: T }) => void;
export const NoteBody = requireNativeView<{
  ref?: Ref<NoteBodyRef>; html: string | null; body: string; rev: number; enrich: string | null; lens: boolean; readOnly: boolean; hint: string; clear: number;
  onWords: Event<{ body: string; html: string }>; onFormat: Event<FormatState>; onScroll: Event<{ y: number }>; onHasLens: Event<{ on: boolean }>; style?: StyleProp<ViewStyle>;
}>('TalktoEditor', 'NoteBodyView');
