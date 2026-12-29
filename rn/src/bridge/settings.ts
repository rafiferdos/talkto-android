import { requireNativeModule, type NativeModule } from 'expo';

export type Values = {
  toneSensitivity: string; toneShow: boolean; language: string; orbPalette: string; bubbleSizeDp: number; bubbleTap: string; bubbleMode: string; typeIntoField: boolean;
  cleanupOn: boolean; cleanupStyle: string; cleanupCustom: string; cleanupModel: string; cleanupGpu: boolean; cleanupSource: string; cleanupUrl: string; cleanupServerModel: string;
  taskCalendar: boolean; allDayMinute: number; snoozeShort: number; snoozeLong: number;
  meetingBetter: string; meetingKeepFreeMb: number; meetingLanguage: string; meetingSummaryLanguage: string; meetingDetect: boolean; meetingCalendar: boolean; meetingPhoneCalls: boolean; meetingKeepAudio: string;
  micDeviceId: number; autoTitle: boolean; micBoost: boolean; imeColour: boolean; liveTextSp: number;
};
/** Every line that is worked out from the settings or from the phone is made in Kotlin. */
export type Settings = {
  values: Values;
  summaries: Record<string, string>;
  theme: { mode: 'System' | 'Light' | 'Dark'; theme: string; accent: string; dynamicColor: boolean; amoled: boolean };
  toneTheme: string; orbStyle: string; orb: { speed: number; glow: number };
  dynamicAvailable: boolean;
  speechBackend: string; autoProfile: string; gpuStatus: string | null; languageNote: string | null;
  microphones: { id: number; label: string }[];
  bubbleOn: boolean; overlayAllowed: boolean; keyboardOn: boolean; accessibilityOn: boolean; batteryExempt: boolean; exactAlarms: boolean; version: string;
  cleanup: { modelLine: string; hasKey: boolean; gpuBlocked: boolean };
  meeting: {
    when: string; waiting: { working: boolean; why: string } | null;
    missing: { name: string; job: string; size: string }[]; missingSize: string; progress: number | null; error: string | null;
    betterMissing: string | null; betterTooBig: string | null; keepFree: { mb: number; label: string }[];
    blocked: { pkg: string; name: string }[]; calendar: boolean; callsHeard: boolean; hearsCalls: boolean;
  };
  exportFolder: string | null;
};
type Tile = { ground: string; line: string; quiet: string; text: string };
export type Choices = {
  themes: { id: string; label: string; accent: string; dark: Tile; light: Tile }[];
  accents: { id: string; label: string; seed: string }[];
  palettes: { id: string; name: string; color: string }[];
  orbStyles: { id: string; name: string }[];
  cleanupStyles: { id: string; name: string; short: string; custom: boolean }[];
  betterModels: { id: string; name: string }[];
  snoozeShort: number[]; snoozeLong: number[]; bubbleMin: number; bubbleMax: number;
};

declare class SettingsNative extends NativeModule<{ settings(s: Settings): void }> {
  choices(): Choices;
  set<K extends keyof Values>(name: K, value: Values[K]): void;
  theme(t: Partial<Settings['theme']>): void;
  toneTheme(id: string): void; orbStyle(id: string): void; orb(speed: number, glow: number): void;
  meetingWhen(name: string): void; unblock(pkg: string): void;
  speechBackend(v: string): void; autoProfile(v: string): void; cleanupGpu(on: boolean): void; serverKey(text: string): void;
  testCleanup(): Promise<string>;
  bubble(on: boolean): Promise<void>;
  exportFolder(): Promise<void>; exportNotes(): Promise<string | null>; exportDictations(): Promise<string | null>;
  runMeetings(): Promise<void>; meteredMb(): number; downloadMeetingModels(): void; cancelMeetingDownload(): void;
}

export const SettingsBridge = requireNativeModule<SettingsNative>('TalktoSettings');
