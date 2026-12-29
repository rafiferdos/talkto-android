import { requireNativeModule } from 'expo';
import type { EventSubscription } from 'expo-modules-core';

export type Job = 'english' | 'bangla' | 'writing' | 'helper';
export type Part = { job: Job; id: string; name: string; mb: number; installed: boolean };
export type SetRow = { id: string; inUse: boolean; recommended: boolean; noWriter: boolean; mbLeft: number; parts: Part[]; error: string | null };
export type JobRow = { job: Job; now: Part | null; options: Part[] };
export type Front = { sets: SetRow[]; jobs: JobRow[]; helpers: Part[]; language: string; autoNote: string | null };
export type Meter = { fill: number | null; text: string };
export type Row = {
  id: string; name: string; blurb: string; license: string; languages: string; tones: boolean; english: boolean; bangla: boolean; languageCount: number | null;
  wer: number | null; pcRtfx: number | null; bnCer: number | null; bnWer: number | null; phoneTested: boolean; downloadMb: number;
  installed: boolean; progress: number | null; inUse: boolean; error: string | null; supported: boolean; partial: boolean;
  accuracy: Meter; speed: Meter; size: Meter; revision: string | null; score: string | null;
};
export type Cleanup = { id: string; name: string; does: string; license: string; downloadMb: number; needGb: string; moe: string | null; installed: boolean; progress: number | null; error: string | null; chosen: boolean; auto: boolean };
export type ModelsPage = {
  inUse: Row | null; switchTo: { id: string; name: string }[]; sections: { key: 'best' | 'tone' | 'tiny' | 'small' | 'more'; rows: Row[] }[];
  auto: { profile: string; choosing: string | null } | null; tab: number; language: string; query: string; cleanup: Cleanup[];
  measuring: { id: string; name: string; done: number; total: number } | null; hasInstalled: boolean; recommendedId: string;
};
export type Batch = { name: string; index: number; count: number; at: number; mb: number };

type Events = { front: (f: Front) => void; page: (p: ModelsPage) => void; batch: (e: { batch: Batch | null }) => void };
export const Models = requireNativeModule('TalktoModels') as {
  addListener<E extends keyof Events>(event: E, listener: Events[E]): EventSubscription;
  open(): void; languages(): { key: string; label: string }[]; metered(): boolean;
  tab(t: number): void; language(key: string): void; query(text: string): void;
  useSet(id: string): void; usePart(job: Job, id: string): void; use(id: string): void; download(id: string): void; cancel(id: string): void; cancelAll(): void;
  remove(id: string): void; benchmark(id: string): void; measureAll(): void; useOwnChoice(): void;
  downloadCleanup(id: string): void; useCleanup(id: string): void; cancelCleanup(id: string): void; removeCleanup(id: string): void;
};
