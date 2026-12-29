import { requireNativeModule, type NativeModule } from 'expo';

export type Part = { text: string; kind: 'Same' | 'Insert' | 'Delete' };
export type Result = { text: string; error: string | null; parts: Part[] };
export type Style = { id: string; name: string; emoji: string; prompt: string };
export type Model = { id: string; name: string; tones: boolean; mb: number; hears: boolean };
export type Heard = { text: string; enrich: string; error: string | null };

declare class RefineNative extends NativeModule<{}> {
  ready(): boolean;
  run(action: string, text: string): Promise<Result>;
  custom(instruction: string, text: string): Promise<Result>;
  title(text: string): Promise<string>;
  listen(): Promise<boolean>;
  heard(): Promise<{ text: string; error: string | null }>;
  cancelListening(): Promise<void>;
  styles(): Style[];
  saveStyle(id: string | null, name: string, emoji: string, prompt: string): Style[];
  deleteStyle(id: string): Style[];
  moveStyle(id: string, by: number): Style[];
  models(language: string | null): Promise<{ language: string; models: Model[] }>;
  hearAgain(audio: string, model: string, language: string | null): Promise<Heard>;
  makeTasks(text: string): Promise<boolean>;
}
export const Refine = requireNativeModule<RefineNative>('TalktoRefine');

declare class LabelsNative extends NativeModule<{ labels(e: { labels: string[] }): void }> {
  /** False: another label has the name. */
  create(name: string): Promise<boolean>;
  rename(old: string, name: string): Promise<boolean>;
  delete(name: string): Promise<void>;
}
export const Labels = requireNativeModule<LabelsNative>('TalktoLabels');
