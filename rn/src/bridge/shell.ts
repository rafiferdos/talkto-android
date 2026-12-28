import { NativeModule, requireNativeModule, requireNativeView } from 'expo';
import type { ViewProps } from 'react-native';
export type Rgb = [number, number, number];
export type Tone = { emoji: string; bg: string; fg: string; orb: Rgb };
export type Colors = Record<'background' | 'text' | 'quiet' | 'card' | 'raised' | 'top' | 'line' | 'outline' | 'accent' | 'onAccent' | 'accentSoft' | 'onAccentSoft' | 'inverse' | 'onInverse' | 'inverseAccent' | 'chosen' | 'danger' | 'onDanger', string>;
export type Look = { dark: boolean; colors: Colors; tones: Record<string, Tone>; orb: { style: string; speed: number; glow: number; palette: [Rgb, Rgb, Rgb] } };
export type Launch = { kind: 'start' | 'live' } | { kind: 'note' | 'task' | 'meeting'; id: number };
declare class ShellNative extends NativeModule<{ launch(): void; look(l: Look): void }> { takeLaunch(): Launch | null; look(): Look; readonly onboarded: boolean; stage(on: boolean): Promise<void>; fullyDrawn(): Promise<void> }
export const Shell = requireNativeModule<ShellNative>('TalktoShell');
/** The orb in Compose, for the looks without a shader and phones without Vulkan. Takes no touches. */
export const NativeOrb = requireNativeView<ViewProps & { mode: 'idle' | 'listening' | 'thinking'; tone: string | null }>('TalktoShell', 'OrbView');
/** The old Compose pages, started on one route of nav/AppNav.kt. Goes away in phase 3. */
export const OldPages = requireNativeView<ViewProps & { route: string; front?: boolean; onLeave(): void; onElsewhere(e: { nativeEvent: { route: string } }): void }>('TalktoShell', 'OldPagesView');
