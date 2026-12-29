import { Check } from 'lucide-react-native';
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { editor, type Note } from '../bridge/editor';
import { Refine, type Heard, type Model } from '../bridge/refine';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { Sheet } from '../refine/Sheet';
import { fmt, S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

type Stage = { at: 'pick' } | { at: 'listening' } | { at: 'failed'; why: string } | { at: 'preview'; model: string; heard: Heard };
const LANGUAGES: Record<string, string> = { bn: 'Bangla', en: 'English' };

/** Hear the recording again with another model, look at what it heard, then take it or not. */
export function ModelSheet({ k, note, close }: { k: string; note: Note; close(): void }) {
  const { colors } = useLook();
  const [list, setList] = useState<{ language: string; models: Model[] } | null>(null);
  const [stage, setStage] = useState<Stage>({ at: 'pick' });
  const gone = useRef(false);
  useEffect(() => { void Refine.models(note.language).then(setList); return () => { gone.current = true; }; }, []);
  const hear = async (model: string) => {
    setStage({ at: 'listening' });
    const h = await Refine.hearAgain(note.audio!, model, note.language);
    if (!gone.current) setStage(h.error !== null ? { at: 'failed', why: h.error } : { at: 'preview', model, heard: h });
  };
  const button = (id: string, label: string, press: () => void, filled = false) =>
    <Press testID={id} onPress={press} style={{ paddingHorizontal: space.xl, borderRadius: radius.full, backgroundColor: filled ? colors.accent : undefined }}><T kind="label" style={filled ? { color: colors.onAccent } : undefined}>{label}</T></Press>;
  return (
    <Sheet id="model-sheet" title={S.model_sheet_title} close={close}>
      {stage.at === 'preview' ? <View style={{ gap: space.m }}>
        <T testID="model-preview" numberOfLines={6}>{stage.heard.text}</T>
        <T kind="small" tone="quiet">{S.model_formatting_resets}</T>
        <View style={{ flexDirection: 'row', gap: space.s }}>
          {button('model-apply', S.model_apply, () => { void editor.applyModel(k, stage.model, stage.heard.text, stage.heard.enrich); close(); }, true)}
          {button('model-cancel', S.model_cancel, () => setStage({ at: 'pick' }))}
        </View>
      </View> : stage.at === 'listening' ? <View testID="model-listening" collapsable={false} style={{ flexDirection: 'row', gap: space.m }}><ActivityIndicator color={colors.accent} /><T tone="quiet">{S.model_listening}</T></View>
        : stage.at === 'failed' ? <View style={{ gap: space.m, alignItems: 'flex-start' }}><T testID="model-error" tone="danger">{stage.why || S.model_failed}</T>{button('model-again', S.model_try_another, () => setStage({ at: 'pick' }))}</View>
        : <View>
          {list?.models.length === 0 && <T tone="quiet">{S.model_none}</T>}
          {list?.models.map((m) => {
            const current = m.id === note.model?.id, off = current || !m.hears || note.recording;
            return <Press key={m.id} testID={`model-row-${m.id}`} disabled={off} accessibilityState={{ disabled: off, selected: current }} onPress={() => void hear(m.id)}
              style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, minHeight: 56, borderTopWidth: 1, borderColor: colors.line, opacity: m.hears ? 1 : 0.38 }}>
              <View style={{ flex: 1 }}><T kind="cardTitle">{m.name}</T><T kind="small" tone="quiet">{`${!m.hears ? fmt(S.model_cant_hear, LANGUAGES[list.language] ?? list.language) : m.tones ? S.model_senses_tone : S.model_plain_text} · ${m.mb} MB`}</T></View>
              {current && <View style={{ flexDirection: 'row', gap: space.xs }}><Check size={18} color={colors.accent} /><T kind="small" tone="quiet">{S.model_this_note}</T></View>}
            </Press>;
          })}
        </View>}
    </Sheet>
  );
}

/** "Heard again with …" and its Undo. */
export function HeardAgain({ k, note, bottom }: { k: string; note: Note; bottom: number }) {
  const { colors } = useLook();
  const [shown, setShown] = useState(false);
  useEffect(() => { setShown(note.modelUndo); if (!note.modelUndo) return; const t = setTimeout(() => setShown(false), 10000); return () => clearTimeout(t); }, [note.modelUndo, note.model?.id]);
  if (!shown) return null;
  return (
    <View testID="model-applied" collapsable={false} style={{ position: 'absolute', left: space.l, right: space.l, bottom, flexDirection: 'row', alignItems: 'center', paddingLeft: space.l, borderRadius: radius.picture, backgroundColor: colors.inverse }}>
      <T tone="onInverse" style={{ flex: 1 }}>{fmt(S.model_applied, note.model?.name ?? '')}</T>
      <Press testID="model-undo" onPress={() => void editor.undoModel(k)} style={{ paddingHorizontal: space.l }}><T kind="label" style={{ color: colors.inverseAccent }}>{S.model_undo}</T></Press>
    </View>
  );
}
