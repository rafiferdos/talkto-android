import { ArrowUp, AudioWaveform, Languages, List, ListTodo, MessageSquare, Mic, Scissors, Sparkles, SpellCheck, Square, TextQuote } from 'lucide-react-native';
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, TextInput, ToastAndroid, View } from 'react-native';
import { askVoice } from '../ask';
import { editor, type Note } from '../bridge/editor';
import { Refine, type Part } from '../bridge/refine';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { open, routes } from '../nav';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { Diff } from './Diff';
import { Sheet } from './Sheet';
import { Styles } from './Styles';

type Stage = { at: 'idle' | 'working' } | { at: 'failed'; why: string } | { at: 'preview'; text?: string; title?: string; parts: Part[] };

const ACTIONS = [
  ['polish', 'Polish', Sparkles], ['shorter', 'Shorter', Scissors], ['organize', 'Organize', List], ['grammar', 'Grammar', SpellCheck],
  ['message', 'Message', MessageSquare], ['summarize', 'Summarize', TextQuote], ['translate', 'Translate', Languages], ['tasks', 'Tasks', ListTodo],
] as const;

/**
 * Tell the AI what to change (typed or spoken), pick an action or a style of your own, see the words that change, then apply. Nothing is saved before that.
 */
export function RefineSheet({ k, note, close, hear }: { k: string; note: Note; close(): void; hear(): void }) {
  const { colors } = useLook();
  const [stage, setStage] = useState<Stage>({ at: 'idle' });
  const [prompt, setPrompt] = useState(''); const [listening, setListening] = useState(false);
  const [applied, setApplied] = useState(0);
  const ready = Refine.ready(); const busy = stage.at === 'working'; const on = ready && !busy;
  const rewrite = note.kind === 'Text';
  const text = rewrite ? note.body : note.items.map((i) => i.text).join('\n');
  const last = useRef<(() => Promise<Stage>) | null>(null);
  const gone = useRef(false);
  useEffect(() => () => { gone.current = true; void Refine.cancelListening(); }, []);
  useEffect(() => { if (!applied) return; const t = setTimeout(() => setApplied(0), 10000); return () => clearTimeout(t); }, [applied]);

  const launch = (job: () => Promise<Stage>) => {
    last.current = job; setStage({ at: 'working' });
    job().catch((e): Stage => ({ at: 'failed', why: String(e?.message ?? '') })).then((s) => { if (!gone.current) setStage(s); });
  };
  const change = (run: () => ReturnType<typeof Refine.run>) => launch(async () => { const r = await run(); return r.error ? { at: 'failed', why: r.error } : { at: 'preview', text: r.text, parts: r.parts }; });
  const mic = async () => {
    if (listening) {
      setListening(false);
      const h = await Refine.heard();
      if (h.error !== null) setStage({ at: 'failed', why: h.error }); else setPrompt((p) => `${p} ${h.text}`.trim());
    } else if (await askVoice() && await Refine.listen()) setListening(true);
    else setStage({ at: 'failed', why: S.refine_mic_needed });
  };
  const tasks = async () => {
    close();
    if (await Refine.makeTasks(text)) open(routes.tasks()); else ToastAndroid.show(S.editor_make_tasks_none, ToastAndroid.SHORT);
  };

  const row = (id: string, label: string, sub: string | null, Icon: typeof Mic, enabled: boolean, press: () => void) =>
    <Press key={id} testID={id} disabled={!enabled} accessibilityState={{ disabled: !enabled }} onPress={press}
      style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.l, minHeight: 56, paddingVertical: space.s, borderTopWidth: 1, borderColor: colors.line, opacity: enabled ? 1 : 0.38 }}>
      <Icon size={22} color={colors.quiet} />
      <View style={{ flex: 1 }}><T kind="cardTitle">{label}</T>{sub && <T kind="small" tone="quiet">{sub}</T>}</View>
    </Press>;
  const button = (id: string, label: string, press: () => void, filled = false) =>
    <Press testID={id} onPress={press} style={{ paddingHorizontal: space.xl, borderRadius: radius.full, backgroundColor: filled ? colors.accent : undefined }}><T kind="label" style={filled ? { color: colors.onAccent } : undefined}>{label}</T></Press>;

  const snack = applied > 0 && <View testID="refine-applied" collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', margin: space.l, paddingLeft: space.l, borderRadius: radius.picture, backgroundColor: colors.inverse }}>
    <T tone="onInverse" style={{ flex: 1 }}>{S.refine_applied}</T>
    <Press testID="refine-undo" onPress={() => { void editor.undoRefine(k); setApplied(0); }} style={{ paddingHorizontal: space.l }}><T kind="label" style={{ color: colors.inverseAccent }}>{S.refine_undo}</T></Press>
  </View>;

  return (
    <Sheet id="refine-sheet" title={S.refine_sheet_title} close={close} foot={snack}>
      {stage.at === 'preview' ? <View testID="refine-preview" collapsable={false} style={{ gap: space.m }}>
        <T kind="label" tone="quiet">{S.refine_result}</T>
        {stage.title !== undefined ? <T testID="refine-result">{stage.title}</T> : <>
          <Diff parts={stage.parts} />
          {stage.parts.every((p) => p.kind === 'Same') && <T kind="small" tone="quiet">{S.refine_no_change}</T>}
          <T kind="small" tone="quiet">{S.refine_warning}</T>
        </>}
        <View style={{ flexDirection: 'row', gap: space.s }}>
          {button('refine-apply', S.refine_apply, () => { void editor.apply(k, stage.text ?? null, stage.title ?? null); setApplied((n) => n + 1); setStage({ at: 'idle' }); }, true)}
          {button('refine-retry', S.refine_retry, () => { if (last.current) launch(last.current); })}
          {button('refine-discard', S.refine_discard, () => setStage({ at: 'idle' }))}
        </View>
      </View> : <>
        {rewrite && <View style={{ flexDirection: 'row', alignItems: 'center', paddingLeft: space.l, borderRadius: radius.full, borderWidth: 1, borderColor: colors.line }}>
          <TextInput testID="refine-prompt" value={prompt} onChangeText={setPrompt} placeholder={listening ? S.refine_listening : S.refine_prompt_hint} placeholderTextColor={colors.quiet} style={[fonts.body, { flex: 1, color: colors.text, padding: 0 }]} />
          <Press testID="refine-mic" accessibilityLabel={listening ? S.refine_mic_stop : S.refine_mic} disabled={busy} onPress={() => void mic()}>{listening ? <Square size={20} color={colors.accent} /> : <Mic size={20} color={colors.quiet} />}</Press>
          <Press testID="refine-run" accessibilityLabel={S.refine_run} disabled={!on || !prompt.trim() || listening} accessibilityState={{ disabled: !on || !prompt.trim() || listening }} onPress={() => change(() => Refine.custom(prompt, text))} style={{ opacity: on && prompt.trim() && !listening ? 1 : 0.38 }}><ArrowUp size={20} color={colors.text} /></Press>
        </View>}
        {!ready && <Press testID="refine-not-ready" onPress={() => { close(); open(routes.settings()); }} style={{ alignItems: 'flex-start' }}><T kind="label" tone="quiet">{S.refine_not_ready}</T></Press>}
        {rewrite && <>
          <View><T kind="cardTitle" style={{ paddingVertical: space.s }}>{S.refine_actions}</T>
            {ACTIONS.map(([id, action, Icon]) => row(`refine-action-${id}`, S[`refine_action_${id}`], S[`refine_action_${id}_note`], Icon, on, () => { if (action === 'Tasks') void tasks(); else change(() => Refine.run(action, text)); }))}
          </View>
          <View><T kind="cardTitle" style={{ paddingVertical: space.s }}>{S.refine_styles}</T><Styles on={on} run={(s) => change(() => Refine.custom(s.prompt, text))} /></View>
        </>}
        <View>
          {row('refine-title', S.refine_title_go, null, Sparkles, on && !!text.trim(), () => launch(async () => { const t = await Refine.title(text); return t.trim() ? { at: 'preview', title: t, parts: [] } : { at: 'failed', why: '' }; }))}
          {note.audio && rewrite && row('refine-hear', S.refine_hear_link, null, AudioWaveform, !busy, () => { close(); hear(); })}
        </View>
      </>}
      {stage.at === 'working' && <View testID="refine-working" collapsable={false} style={{ flexDirection: 'row', gap: space.m }}><ActivityIndicator color={colors.accent} /><T kind="label" tone="quiet">{S.refine_working}</T></View>}
      {stage.at === 'failed' && <T testID="refine-error" tone="danger">{stage.why || S.refine_failed}</T>}
    </Sheet>
  );
}
