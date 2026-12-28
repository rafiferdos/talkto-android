import { AudioWaveform, Pause, Play } from 'lucide-react-native';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import { player } from '../bridge/player';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

const clock = (ms: number) => `${Math.floor(ms / 60000)}:${String(Math.floor(ms / 1000) % 60).padStart(2, '0')}`;

/** The recording of a voice note. A missing or damaged one shows nothing. */
export function Player({ path }: { path: string }) {
  const { colors } = useLook();
  const [length, setLength] = useState<number | null>(null);
  const [at, setAt] = useState({ ms: 0, playing: false });
  const [speed, setSpeed] = useState(1);
  const [width, setWidth] = useState(1);
  useEffect(() => {
    let alive = true;
    const s = player.addListener('at', setAt);
    player.open(path).then((ms) => { if (alive) setLength(ms); });
    return () => { alive = false; s.remove(); void player.close(); };
  }, [path]);
  if (!length) return null;
  const seek = (x: number) => { const ms = (Math.min(Math.max(x, 0), width) / width) * length; setAt((a) => ({ ...a, ms })); void player.seek(ms); };
  const bar = Gesture.Exclusive(
    Gesture.Pan().runOnJS(true).activeOffsetX([-8, 8]).onUpdate((e) => seek(e.x)),
    Gesture.Tap().runOnJS(true).onEnd((e) => seek(e.x)),
  );
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, padding: space.s, paddingRight: space.m, borderRadius: radius.field, backgroundColor: colors.card }}>
      <Press testID="play" accessibilityLabel={at.playing ? S.player_pause : S.player_play} onPress={() => void player.toggle()} style={{ width: 48, borderRadius: radius.full, backgroundColor: colors.accent }}>
        {at.playing ? <Pause size={20} color={colors.onAccent} /> : <Play size={20} color={colors.onAccent} />}
      </Press>
      <GestureDetector gesture={bar}>
        <View testID="player-bar" collapsable={false} onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={{ flex: 1, height: 48, justifyContent: 'center' }}>
          <View style={{ height: 4, borderRadius: radius.full, backgroundColor: colors.line }}><View style={{ height: 4, width: `${(at.ms / length) * 100}%`, borderRadius: radius.full, backgroundColor: colors.accent }} /></View>
        </View>
      </GestureDetector>
      <T kind="clock" tone="quiet">{clock(at.playing || at.ms > 0 ? at.ms : length)}</T>
      <Press testID="player-speed" onPress={() => player.speed().then(setSpeed)}><T kind="clock" tone="quiet">{`${speed}×`}</T></Press>
    </View>
  );
}

/** The tone over the words, on or off. Its id moves with the state. */
export function Lens({ on, toggle }: { on: boolean; toggle(): void }) {
  const { colors } = useLook();
  return (
    <Press testID={on ? 'editor-view-tones' : 'editor-view-plain'} accessibilityLabel={on ? S.editor_lens_hide : S.editor_lens_show} accessibilityState={{ selected: on }} onPress={toggle}
      style={{ borderRadius: radius.full, backgroundColor: on ? colors.accentSoft : undefined }}>
      <AudioWaveform size={20} color={on ? colors.onAccentSoft : colors.quiet} />
    </Press>
  );
}
