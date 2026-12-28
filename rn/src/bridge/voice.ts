import { NativeModule, requireNativeModule } from 'expo';
export type VoiceState =
  | { kind: 'idle' | 'transcribing' | 'noModel' }
  | { kind: 'recording'; seconds: number; paused: boolean }
  | { kind: 'done'; noteId: number; dictationId: number; tone: string | null; appended: boolean; forTasks: boolean }
  | { kind: 'failed'; why: 'Meeting' | 'Busy' | 'TooShort' | 'Silent' | 'Empty' | 'Microphone' | 'Engine' | 'Language'; audio: string | null; noteId: number | null; dictationId: number };
export type Live = { text: string; partial: string; sentences: number; tone: string | null };
type Events = { state(s: VoiceState & { forTasks?: boolean }): void; live(l: Live): void; level(l: { v: number }): void };
declare class VoiceNative extends NativeModule<Events> {
  current(): VoiceState & { forTasks?: boolean };
  /** False when it cannot start; the reason then comes as a state. */
  start(appendTo: number | null): boolean; stop(): void; pause(): void; resume(): void; discard(): void; acknowledge(): void;
  /** A finger is on the orb: gets the model ready. */
  warm(): void;
  models(): { id: string; name: string }[]; retry(audio: string, model: string, noteId: number | null, dictationId: number): Promise<void>;
  orbShader(id: string): string | null;
}
export const Voice = requireNativeModule<VoiceNative>('TalktoVoice');
