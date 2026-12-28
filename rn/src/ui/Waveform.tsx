import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { Home } from '../bridge/home';
import { useLook } from '../design/look';
import { S } from '../strings';
import { T } from './T';

type Clip = { bars: number[]; seconds: number } | null;
const clips = new Map<string, Clip>();
/** A recording's shape and length, read once from the file. */
export function Waveform({ path }: { path: string }) {
  const { colors } = useLook(); const [, read] = useState(0); const clip = clips.get(path);
  useEffect(() => {
    if (clips.has(path)) return;
    let gone = false;
    Home.clip(path).then((c) => { if (clips.size >= 300) clips.delete(clips.keys().next().value!); clips.set(path, c); if (!gone) read((n) => n + 1); });
    return () => { gone = true; };
  }, [path]);
  if (!clip) return <T kind="small" tone="quiet">{S.card_has_audio}</T>;
  return <View accessible accessibilityLabel={S.card_has_audio} style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 2, height: 16 }}>{clip.bars.map((v, i) => <View key={i} style={{ width: 2, borderRadius: 1, height: Math.max(2, 16 * v), backgroundColor: colors.quiet }} />)}</View>
    <T kind="small" tone="quiet">{`${Math.floor(clip.seconds / 60)}:${String(clip.seconds % 60).padStart(2, '0')}`}</T>
  </View>;
}
