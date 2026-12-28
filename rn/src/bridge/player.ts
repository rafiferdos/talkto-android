import { requireNativeModule, type NativeModule } from 'expo';

declare class PlayerNative extends NativeModule<{ at(e: { ms: number; playing: boolean }): void }> {
  open(path: string): Promise<number | null>;
  toggle(): Promise<void>;
  seek(ms: number): Promise<void>;
  speed(): Promise<number>;
  close(): Promise<void>;
}
export const player = requireNativeModule<PlayerNative>('TalktoPlayer');
