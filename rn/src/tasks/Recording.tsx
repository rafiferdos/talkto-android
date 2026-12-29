import { Square } from 'lucide-react-native';
import { useEffect, useState } from 'react';
import { ScrollView, View } from 'react-native';
import Animated, { FadeIn } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Voice, type Live, type VoiceState } from '../bridge/voice';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { OrbSpot } from '../orb/OrbLayer';
import { fmt, S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

type Recording = Extract<VoiceState, { kind: 'recording' }>;
const note = (n: NonNullable<Recording['model']>) => n.demo ? S.voice_model_chip_demo : n.failing ? fmt(S.voice_model_chip_failing, n.used) : n.only != null ? fmt(S.voice_model_chip_only, n.used, n.only)
  : n.wanted == null ? fmt(S.voice_model_chip, n.used) : fmt(S.voice_model_chip_fallback, n.used, n.wanted, n.language === 'bn' ? S.models_language_bn : S.models_language_en);

/** The page sinks, the orb grows, the words stand above it and Stop below. */
export function RecordingStage({ state }: { state: Recording }) {
  const { colors } = useLook(); const insets = useSafeAreaInsets();
  const [live, setLive] = useState<Live | null>(null);
  useEffect(() => { const s = Voice.addListener('live', setLive); return () => s.remove(); }, []);
  const words = live ? [live.text, live.partial].filter((w) => w.trim()).join(' ') : '';
  return (
    <Animated.View entering={FadeIn.duration(160)} testID="tasks-recording-scrim" collapsable={false} style={{ position: 'absolute', left: 0, right: 0, top: 0, bottom: 0, paddingTop: insets.top, paddingBottom: insets.bottom + space.xl, backgroundColor: colors.background, alignItems: 'center' }}>
      <ScrollView style={{ alignSelf: 'stretch' }} contentContainerStyle={{ flexGrow: 1, justifyContent: 'flex-end', padding: space.xxl }}>
        <View testID="tasks-live-panel" collapsable={false}><T testID="tasks-live-text" kind="noteTitle" tone={words ? 'text' : 'quiet'}>{words || S.voice_listening}</T></View>
      </ScrollView>
      {state.model && <T testID="voice-model-chip" kind="small" tone="quiet" style={{ paddingHorizontal: space.xl }}>{note(state.model)}</T>}
      <OrbSpot testID="tasks-orb" size={168} mode="listening" label={S.tasks_stop} onPress={() => Voice.stop()} style={{ marginVertical: space.l }} />
      <T kind="clock" tone="quiet">{`${Math.floor(state.seconds / 60)}:${String(state.seconds % 60).padStart(2, '0')}`}</T>
      <Press testID="tasks-stop" accessibilityLabel={S.tasks_stop} onPress={() => Voice.stop()} style={{ flexDirection: 'row', gap: space.s, marginTop: space.m, paddingHorizontal: space.xxl, borderRadius: radius.full, backgroundColor: colors.accent }}>
        <Square size={18} color={colors.onAccent} /><T kind="label" style={{ color: colors.onAccent }}>{S.tasks_stop}</T>
      </Press>
    </Animated.View>
  );
}
