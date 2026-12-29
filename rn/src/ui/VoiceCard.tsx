import { usePathname } from 'expo-router';
import { Square } from 'lucide-react-native';
import { useEffect, useState } from 'react';
import { ActivityIndicator, ScrollView, View } from 'react-native';
import Animated, { FadeInDown, FadeOut, makeMutable, useAnimatedStyle } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { NativeOrb } from '../bridge/shell';
import { Voice, type VoiceState } from '../bridge/voice';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { open, routes } from '../nav';
import { fmt, S } from '../strings';
import { Press } from './Press';
import { T } from './T';

/** How far above the bottom the card stands: a page with a dock says its height. */
export const lift = makeMutable(0);

const reasons = { Meeting: 'voice_error_meeting', Busy: 'voice_error_busy', TooShort: 'voice_error_short', Silent: 'voice_error_silent', Empty: 'voice_error_empty', Microphone: 'voice_error_mic', Engine: 'voice_error_engine', Language: 'voice_error_language' } as const;

/** What a recording is doing, over every new page: the card while it listens, then what became of it. The old pages (and the editor) show their own. */
export function VoiceCard() {
  const [state, setState] = useState<VoiceState & { forTasks?: boolean }>({ kind: 'idle' });
  useEffect(() => { const s = Voice.addListener('state', setState); setState(Voice.current()); return () => s.remove(); }, []);
  const path = usePathname(); const insets = useSafeAreaInsets();
  const place = useAnimatedStyle(() => ({ bottom: Math.max(lift.value, insets.bottom) + space.m }));
  if (path === '/old' || path === '/note' || path === '/live' || state.kind === 'idle' || (state.kind !== 'failed' && state.forTasks)) return null;
  return <Animated.View style={[{ position: 'absolute', left: space.l, right: space.l }, place]} entering={FadeInDown} exiting={FadeOut}>
    {state.kind === 'recording' || state.kind === 'transcribing' ? <Busy state={state} /> : <Message key={state.kind === 'failed' ? `${state.why} ${state.dictationId}` : state.kind} state={state} />}
  </Animated.View>;
}

function Busy({ state }: { state: VoiceState }) {
  const { colors } = useLook(); const recording = state.kind === 'recording' ? state : null;
  return <Press testID="voice-card" accessibilityLabel={S.live_return} onPress={() => open(routes.live)}
    style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.l, padding: space.l, borderRadius: radius.card, backgroundColor: colors.card, borderWidth: 1, borderColor: colors.line }}>
    {recording ? <View pointerEvents="none" style={{ width: 56, height: 56 }}><NativeOrb style={{ width: 56, height: 56 }} mode={recording.paused ? 'idle' : 'listening'} tone={null} /></View> : <ActivityIndicator size="large" color={colors.accent} />}
    <View style={{ flex: 1 }}>
      <T kind="cardTitle">{!recording ? S.voice_transcribing : recording.paused ? S.live_paused : S.voice_listening}</T>
      {recording && <T tone="quiet" style={[{ fontVariant: ['tabular-nums'] }, recording.seconds >= 570 && { color: '#B36B00' }]}>{`${Math.floor(recording.seconds / 60)}:${String(recording.seconds % 60).padStart(2, '0')}`}</T>}
    </View>
    {recording && <Press testID="voice-stop" accessibilityLabel={S.voice_stop} onPress={() => Voice.stop()} style={{ borderRadius: radius.full, backgroundColor: colors.accent }}><Square size={20} color={colors.onAccent} /></Press>}
  </Press>;
}

function Message({ state }: { state: VoiceState }) {
  const { colors } = useLook(); const [models, setModels] = useState<{ id: string; name: string }[] | null>(null);
  const failed = state.kind === 'failed' ? state : null;
  const retryable = !!failed?.audio && (failed.why === 'Engine' || failed.why === 'Empty');
  const stays = retryable && (failed!.why === 'Engine' || !!models);
  useEffect(() => { if (stays) return; const t = setTimeout(() => Voice.acknowledge(), 6000); return () => clearTimeout(t); }, [stays]);
  const text = state.kind === 'done' ? (state.tone ? fmt(S.voice_saved_tone, state.tone) : S.voice_saved) : failed ? S[reasons[failed.why]] : S.voice_no_model;
  const toModels = () => { Voice.acknowledge(); open(routes.models); };
  const [action, run] = state.kind === 'done' ? [S.voice_open, () => { Voice.acknowledge(); open(routes.note(state.noteId)); }]
    : retryable ? [S.voice_try_model, () => setModels(Voice.models())]
    : !failed || failed.why === 'Language' ? [S.voice_no_model_action, toModels]
    : [S.voice_dismiss, () => Voice.acknowledge()];
  return <View testID="voice-message" collapsable={false} accessibilityLiveRegion="polite" style={{ borderRadius: radius.picture, backgroundColor: colors.inverse, paddingLeft: space.l }}>
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
      <Press accessibilityLabel={`${text} ${S.voice_dismiss}`} onPress={() => Voice.acknowledge()} style={{ flex: 1, alignItems: 'flex-start', paddingVertical: space.s }}><T tone="onInverse">{text}</T></Press>
      <Press testID="voice-action" style={{ paddingHorizontal: space.l }} onPress={run}><T kind="label" style={{ color: colors.inverseAccent }}>{action}</T></Press>
    </View>
    {models && <ScrollView testID="retry-list" style={{ maxHeight: 240 }}>
      {models.map((m) => <Press key={m.id} testID={`retry-${m.id}`} style={{ alignItems: 'flex-start' }} onPress={() => { setModels(null); Voice.retry(failed!.audio!, m.id, failed!.noteId, failed!.dictationId); }}><T tone="onInverse">{m.name}</T></Press>)}
      {!models.length && <T tone="onInverse" style={{ paddingVertical: space.s }}>{S.voice_no_model}</T>}
    </ScrollView>}
  </View>;
}
