import { router, useFocusEffect } from 'expo-router';
import { Check, ChevronDown, Copy, Pause, Pencil, Play, Trash2, Type } from 'lucide-react-native';
import { useCallback, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, BackHandler, Keyboard, useWindowDimensions, View } from 'react-native';
import Animated, { useAnimatedStyle, useSharedValue, withDelay, withTiming } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Shell } from '../bridge/shell';
import { LiveWords, Voice, Waves, type Live, type ModelNote, type VoiceState } from '../bridge/voice';
import { useLook } from '../design/look';
import { go, grow, useReduced } from '../design/motion';
import { radius, space } from '../design/tokens';
import { placeOf } from '../live/arrive';
import { open, routes } from '../nav';
import { OrbSpot, useOrb } from '../orb/OrbLayer';
import { fmt, S } from '../strings';
import { useGrowFrom, useSink } from '../ui/Hero';
import { buzz, Press } from '../ui/Press';
import { T } from '../ui/T';

// the page is dark in every theme
const NIGHT = '#090A0E', PAPER = '#F2F4F8', FAINT = '#F2F4F8A6', LATE = '#FFB454';
const FLIGHT = -1;   // the orb's holder while it flies to the new card
const chip = (n: ModelNote) => n.demo ? S.voice_model_chip_demo : n.failing ? fmt(S.voice_model_chip_failing, n.used) : n.only != null ? fmt(S.voice_model_chip_only, n.used, n.only)
  : n.wanted == null ? fmt(S.voice_model_chip, n.used) : fmt(S.voice_model_chip_fallback, n.used, n.wanted, n.language === 'bn' ? S.models_language_bn : S.models_language_en);
const bigger = (now: number) => [32, 44, 56, 64].find((s) => s > now + 1) ?? 32;

export default function LivePage() {
  const insets = useSafeAreaInsets(); const { width, height } = useWindowDimensions(); const reduced = useReduced(); const { tones, colors } = useLook();
  const [state, setState] = useState<VoiceState>(() => Voice.current()); const [live, setLive] = useState<Live | null>(null);
  const [editing, setEditing] = useState(false); const [asking, setAsking] = useState(false); const [copied, setCopied] = useState(false); const [hinted, setHinted] = useState(false);
  const [size, setSize] = useState(() => Voice.textSize()); const [keyboard, setKeyboard] = useState(0);
  const orb = useOrb(); const grown = useGrowFrom(); const surface = useSink();
  const ground = useSharedValue(0);
  const recording = state.kind === 'recording' ? state : null; const paused = !!recording?.paused; const transcribing = state.kind === 'transcribing';

  useEffect(() => {
    ground.value = withTiming(1, { duration: 200 });
    const a = Voice.addListener('state', (s) => { if (!gone.current) setState(s); }), b = Voice.addListener('live', setLive);
    const c = Keyboard.addListener('keyboardDidShow', (e) => setKeyboard(e.endCoordinates.height)), d = Keyboard.addListener('keyboardDidHide', () => setKeyboard(0));
    setState(Voice.current()); buzz('medium');
    return () => { a.remove(); b.remove(); c.remove(); d.remove(); };
  }, []);
  useFocusEffect(useCallback(() => { void Shell.stage(true); return () => { void Shell.stage(false); }; }, []));

  const gone = useRef(false);
  const close = useCallback(() => { if (gone.current) return; gone.current = true; if (router.canGoBack()) router.back(); else router.replace('/'); }, []);
  useFocusEffect(useCallback(() => {
    const b = BackHandler.addEventListener('hardwareBackPress', () => { if (asking) setAsking(false); else close(); return true; });
    return () => b.remove();
  }, [asking, close]));

  // Stopped, discarded or resumed from elsewhere: the edit is already in the controller.
  useEffect(() => { if (!paused) setEditing(false); }, [paused]);
  useEffect(() => { if (!editing || hinted) return; const t = setTimeout(() => setHinted(true), 4000); return () => clearTimeout(t); }, [editing]);
  useEffect(() => { if (!copied) return; const t = setTimeout(() => setCopied(false), 1500); return () => clearTimeout(t); }, [copied]);

  /** The end: the note's card is found on Home under this page, the orb flies to it, and the note grows out of it. */
  const arrive = async (noteId: number, appended: boolean) => {
    if (gone.current) return; gone.current = true;
    const note = `/note/${noteId}`;
    buzz('medium'); Voice.acknowledge();
    if (appended) { router.dismissTo('/'); router.push(note as never); return; }   // the editor that was open is stale: a fresh one
    // Home has to come out first: a covered page has its effects torn down, so it knows neither the new note nor where its cards are.
    ground.value = withTiming(0, { duration: 200 }); surface();
    await new Promise((r) => setTimeout(r, reduced ? 0 : 200));
    router.back();
    const at = reduced ? null : await placeOf(noteId, height);
    if (at) { grown(at); orb.show(FLIGHT, at.x + at.w / 2, at.y + at.h / 2, 40, 'thinking', null); await new Promise((r) => setTimeout(r, 300)); }
    else if (!reduced) grown({ x: (width - ORB) / 2, y: height - insets.bottom - ORB - 40, w: ORB, h: ORB, r: ORB / 2, color: colors.card });   // no card to be found: out of the orb itself
    router.push(note as never); orb.leave(FLIGHT);
  };
  useEffect(() => {
    if (state.kind === 'done') void arrive(state.noteId, state.appended);
    else if (state.kind === 'failed' || state.kind === 'noModel' || state.kind === 'idle') close();   // the card on the page behind says why
  }, [state.kind]);

  // A sentence lands: a tick, the orb takes its colour and one ring leaves it.
  const sentences = live?.sentences ?? 0; const heard = useRef(-1); const ring = useSharedValue(1);
  const tone = live?.tone ? tones[live.tone] : undefined;
  useEffect(() => {
    if (heard.current >= 0 && sentences > heard.current) { buzz('light'); orb.pulses.value += 1; if (!reduced) { ring.value = 0; ring.value = withTiming(1, { duration: 700 }); } }
    heard.current = sentences;
  }, [sentences]);

  const ORB = Math.min(220, width - 160);
  const wave = useAnimatedStyle(() => ({ opacity: ground.value }));
  const ringStyle = useAnimatedStyle(() => ({ opacity: 0.6 * (1 - ring.value), transform: [{ scale: 0.8 + 0.6 * ring.value }] }));
  const stop = () => Voice.stop();
  const resume = () => { setEditing(false); Voice.resume(); };
  const edit = async () => { if (await Voice.beginEdit()) setEditing(true); };
  const resize = (s: number) => { setSize(s); Voice.setTextSize(s); };
  const secs = recording?.seconds ?? 0; const empty = !live || !live.text; const pending = recording?.pending ?? 0;
  const icon = (id: string, label: string, Icon: typeof Copy, onPress: () => void, color = PAPER, disabled = false) =>
    <Press testID={id} accessibilityLabel={label} disabled={disabled} onPress={onPress} style={{ borderRadius: radius.full }}><Icon size={22} color={color} /></Press>;
  const round = (id: string, label: string, Icon: typeof Copy, onPress: () => void) =>
    <Press testID={id} accessibilityLabel={label} disabled={!recording} onPress={onPress} style={{ width: 56, height: 56, borderRadius: radius.full, backgroundColor: '#FFFFFF1A', opacity: recording ? 1 : 0.35 }}><Icon size={22} color={PAPER} /></Press>;

  return (
    <View testID="live-page" collapsable={false} style={{ flex: 1 }}>
      <Animated.View style={[{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, backgroundColor: NIGHT }, wave]}>
        <Waves style={{ flex: 1, opacity: editing ? 0.35 : 1 }} />
      </Animated.View>
      <Animated.View style={[{ flex: 1, paddingTop: insets.top, paddingBottom: insets.bottom + keyboard }, wave]}>
        <View style={{ flexDirection: 'row', alignItems: 'center', paddingHorizontal: space.s, paddingVertical: space.xs }}>
          {icon('live-minimize', S.live_minimize, ChevronDown, close)}
          <View style={{ flex: 1, paddingLeft: space.xs }}>
            <T kind="cardTitle" numberOfLines={1} style={{ color: PAPER }}>{!recording ? S.voice_transcribing : editing ? S.live_editing : paused ? S.live_paused : S.live_listening}</T>
            <T kind="clock" style={{ color: secs >= 570 ? LATE : FAINT }}>{`${Math.floor(secs / 60)}:${String(secs % 60).padStart(2, '0')}`}</T>
            {recording?.model && <T testID="voice-model-chip" kind="small" numberOfLines={2} style={{ color: FAINT }}>{chip(recording.model)}</T>}
          </View>
          {paused && !editing && (pending > 0
            ? <View testID="live-pending" accessibilityLabel={S.live_pending} accessible style={{ width: 48, height: 48, alignItems: 'center', justifyContent: 'center' }}><ActivityIndicator size="small" color={PAPER} /></View>
            : icon('live-edit', S.live_edit, Pencil, () => void edit()))}
          {editing && icon('live-edit-done', S.live_edit_done, Check, () => setEditing(false))}
          {icon('live-size', S.live_text_size, Type, () => resize(bigger(size)))}
          {icon('live-copy', S.live_copy, Copy, () => { Voice.copyLive(); setCopied(true); }, copied ? tones.Happy?.bg ?? PAPER : empty ? '#F2F4F859' : PAPER, empty)}
        </View>
        <LiveWords style={{ flex: 1 }} size={size} editing={editing} onSize={(e) => resize(e.nativeEvent.size)} onModels={() => open(routes.models)} />
        {editing && !hinted && <T kind="small" style={{ color: FAINT, paddingHorizontal: space.xxl }}>{S.live_edit_hint}</T>}
        <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: space.l, paddingVertical: space.s }}>
          {round('live-pause', paused ? S.live_resume : S.live_pause, paused ? Play : Pause, paused ? resume : () => Voice.pause())}
          <View style={{ alignItems: 'center' }}>
            {/* with the keyboard up there is no room for a big orb */}
            <View style={{ alignItems: 'center', justifyContent: 'center' }}>
              <Animated.View pointerEvents="none" style={[{ position: 'absolute', width: keyboard ? 72 : ORB, height: keyboard ? 72 : ORB, borderRadius: radius.full, borderWidth: 2, borderColor: tone?.bg ?? PAPER }, ringStyle]} />
              <OrbSpot testID={editing ? 'live-resume' : 'live-done'} size={keyboard ? 72 : ORB} label={editing ? S.live_resume : S.live_done_desc}
                mode={transcribing ? 'thinking' : paused ? 'idle' : 'listening'} tone={tone?.orb ?? null} onPress={recording ? (editing ? resume : stop) : undefined} />
            </View>
            <T kind="label" importantForAccessibility="no" style={{ color: PAPER }}>{editing ? S.live_resume : S.live_done}</T>   {/* the orb says it */}
          </View>
          {round('live-discard', S.live_discard, Trash2, () => setAsking(true))}
        </View>
      </Animated.View>
      {asking && <View style={{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, backgroundColor: '#000000B3', alignItems: 'center', justifyContent: 'center', padding: space.huge }}>
        <View accessibilityViewIsModal style={{ alignSelf: 'stretch', borderRadius: radius.sheet, backgroundColor: '#1B1E27', padding: space.xxl, gap: space.m }}>
          <T kind="title" style={{ color: PAPER }}>{S.live_discard_q}</T>
          <T style={{ color: FAINT }}>{S.live_discard_text}</T>
          <View style={{ flexDirection: 'row', justifyContent: 'flex-end', gap: space.s }}>
            <Press testID="live-discard-cancel" style={{ paddingHorizontal: space.l }} onPress={() => setAsking(false)}><T kind="label" style={{ color: PAPER }}>{S.dialog_cancel}</T></Press>
            <Press testID="live-discard-confirm" style={{ paddingHorizontal: space.l }} onPress={() => { setAsking(false); Voice.discard(); }}><T kind="label" style={{ color: LATE }}>{S.live_discard}</T></Press>
          </View>
        </View>
      </View>}
    </View>
  );
}
