import { requireNativeModule, type NativeModule } from 'expo';

export type TaskRow = {
  id: number; title: string; detail: string; done: boolean; due: string | null; late: boolean; bell: boolean; repeat: string | null;
  priority: 0 | 1 | 2 | 3; labels: string[]; deadline: string | null; project: { id: number; name: string; color: string } | null;
  subs: { done: number; all: number }; comments: number;
};
export type Block = { key: string; title: string; sectionId: number | null; count: number; canReschedule: boolean; rows: TaskRow[] };
export type Project = {
  id: number; name: string; color: string; depth: number; count: number; favorite: boolean; archived: boolean;
  layout: 'list' | 'board' | 'calendar'; sections: { id: number; name: string }[];
};
export type Which = { phrase: string; options: { id: number; title: string }[]; canAdd: boolean };
/** `serial` is new for each thing that happened; `change` is what Undo takes back. */
export type Status =
  | { kind: 'idle' }
  | { kind: 'finding' }
  | { kind: 'added'; serial: number; ids: number[]; reminder: boolean; change: number | null; text: string }
  | { kind: 'changed'; serial: number; ids: number[]; reminder: boolean; change: number | null; text: string | null; answer: boolean; which: Which | null }
  | { kind: 'nothing'; serial: number; text: string | null }
  | { kind: 'said'; serial: number; text: string | null };

/** Built in Kotlin, so every rule about dates and order stays there. */
export type TasksPage = {
  view: string; title: string; summary: string; manual: boolean; sort: string | null; group: string | null;
  blocks: Block[]; projects: Project[];
  labels: { id: number; name: string; color: string; favorite: boolean; count: number }[];
  filters: { name: string; query: string; count: number }[]; templates: string[];
  week: { day: string; name: string; tasks: number; events: string[] }[] | null;
  month: { day: string; tasks: number }[] | null;
  activity: { id: number; at: string; kind: string; title: string }[] | null;
  goals: { points: number; level: string; today: number; week: number; daily: number; weekly: number; streak: number; weekStreak: number; vacation: boolean; daysOff: number[] } | null;
  today: string; tomorrow: string; calendar: boolean;
  status: Status; exactAlarms: boolean; permissionExplained: boolean; permissionMissing: boolean;
};

export type SubTask = { id: number; title: string; done: boolean };
export type TaskDetail = {
  id: number; title: string; detail: string;
  /** `yyyy-mm-dd` and `HH:mm`; the alert times are put together in Kotlin. */
  day: string | null; time: string | null; deadline: string | null; duration: number | null; remind: boolean;
  reminders: { at: number | null; offset: number | null; label: string }[];
  repeat: string | null; repeatFromDone: boolean; priority: number; projectId: number; sectionId: number | null; labels: string[];
  subs: SubTask[];
  comments: { id: number; text: string; audio: string | null; picture: string | null }[];
};

declare class TasksNative extends NativeModule<{ tasks(page: TasksPage): void }> {
  open(): void; go(view: string): void;
  read(text: string): { tag: string; value: string }[]; marks(text: string): [number, number][];
  add(text: string): Promise<void>; speak(): boolean; speakComment(id: number): boolean;
  /** The change number for Undo; -1 when there was no such task. */
  tick(id: number, done: boolean): Promise<number>; remove(id: number): Promise<number>; revert(change: number): Promise<void>;
  reschedule(id: number, to: string): Promise<number>;
  dismiss(): Promise<void>; choose(id: number): Promise<void>; addAsNew(): Promise<void>;
  move(id: number, by: number): Promise<void>; toSection(id: number, section: number | null): Promise<void>;
  detail(id: number): Promise<TaskDetail | null>; dayLabel(day: string): string; repeatOf(text: string): { repeat: string; fromDone: boolean } | null;
  save(detail: TaskDetail): Promise<{ askReminders: boolean }>;
  comment(id: number, text: string): Promise<void>; attach(id: number, text: string): Promise<void>; removeComment(id: number): Promise<void>;
  duplicate(id: number): Promise<void>;
  org(name: string, args: (string | null)[]): Promise<void>; sort(key: string): Promise<void>; group(key: string): Promise<void>;
  goal(what: 'daily' | 'weekly' | 'vacation' | 'dayOff', n: number): Promise<void>; calendar(on: boolean): void; explained(): void; askExactAlarms(): void;
}
export const Tasks = requireNativeModule<TasksNative>('TalktoTasks');
