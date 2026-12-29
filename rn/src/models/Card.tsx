import { Laptop, X } from 'lucide-react-native';
import { View } from 'react-native';
import { Models, type Cleanup, type Row } from '../bridge/models';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { Button, Note } from '../settings/parts';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { Bar, fmt } from './Download';
import { Meters } from './Meters';

export const sizeText = (mb: number) => (mb >= 1024 ? `${(mb / 1024).toFixed(2)} GB` : `${mb} MB`);
type Guard = (mb: number, go: () => void) => void;

export function ModelCard({ r, recommended, busy, guard, details }: { r: Row; recommended: boolean; busy: string | null; guard: Guard; details(): void }) {
  const { colors } = useLook();
  return (
    <View testID={`model-card-${r.id}`} collapsable={false} style={{ gap: space.s, padding: space.l, marginHorizontal: space.l, marginBottom: space.m, borderRadius: radius.card, backgroundColor: colors.card }}>
      <Press testID={`model-open-${r.id}`} onPress={details} style={{ alignItems: 'stretch', gap: space.xs }}>
        <View style={{ flexDirection: 'row', gap: space.s }}><T kind="cardTitle" style={{ flex: 1 }}>{r.name}</T><T kind="small" tone="quiet">{r.tones ? S.models_tone_yes : S.models_tone_no}</T></View>
        <T numberOfLines={2}>{r.blurb}</T>
      </Press>
      <Meters r={r} />
      {!r.phoneTested && r.score === null && <View testID={`phone-status-${r.id}`} accessible style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
        <Laptop size={14} color={colors.quiet} /><T kind="small" tone="quiet">{S.models_phone_untested}</T>
      </View>}
      {r.score !== null && <T testID={`score-${r.id}`} kind="small">{r.score}</T>}
      {r.installed && <Button id={`benchmark-${r.id}`} disabled={busy !== null} label={busy === r.id ? S.models_benchmarking : S.models_benchmark} press={() => Models.benchmark(r.id)} />}
      {!r.supported ? <Note>{S.models_unavailable}</Note>
        : r.progress !== null ? <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
          <View style={{ flex: 1 }}><Bar id={`download-progress-${r.id}`} at={r.progress} /></View>
          <T testID={`download-percent-${r.id}`} kind="small" tone="quiet">{r.progress >= 0 ? `${Math.floor(r.progress * 100)} %` : '…'}</T>
          <Press testID={`download-cancel-${r.id}`} accessibilityLabel={S.models_cancel} onPress={() => Models.cancel(r.id)} style={{ borderRadius: radius.full }}><X size={20} color={colors.text} /></Press>
        </View>
          : r.installed ? (r.inUse ? <T testID={`model-inuse-${r.id}`} kind="label" tone="accent">{S.models_in_use}</T> : <Button id={`use-${r.id}`} primary label={S.models_use} press={() => Models.use(r.id)} />)
            : <>
              {r.partial && <Note>{S.models_paused}</Note>}
              {!!r.error && <T kind="small" tone="danger">{fmt(S.models_failed, r.error)}</T>}
              {/* only the model this phone would pick gets the filled button */}
              <Button id={`download-${r.id}`} primary={recommended} label={fmt(S.models_download, sizeText(r.downloadMb))} press={() => guard(r.downloadMb, () => Models.download(r.id))} />
            </>}
    </View>
  );
}

export function CleanupCard({ r, guard }: { r: Cleanup; guard: Guard }) {
  const { colors } = useLook();
  return (
    <View testID={`cleanup-model-${r.id}`} collapsable={false} style={{ gap: space.s, padding: space.l, marginHorizontal: space.l, marginBottom: space.m, borderRadius: radius.card, backgroundColor: colors.card }}>
      <View style={{ flexDirection: 'row', gap: space.s }}><T kind="cardTitle" style={{ flex: 1 }}>{r.name}</T>{r.auto && <T kind="small" tone="accent">{S.cleanup_auto_pick}</T>}</View>
      <T>{r.does}</T>
      <Note>{`${r.license} · ${sizeText(r.downloadMb)} · ${fmt(S.cleanup_needs, `${r.needGb} GB`)}${r.moe ? ` · ${r.moe}` : ''}`}</Note>
      {r.progress !== null ? <><Bar at={r.progress} /><Button id={`cleanup-cancel-${r.id}`} label={S.models_cancel} press={() => Models.cancelCleanup(r.id)} /></>
        : r.installed ? <View style={{ flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: space.s }}>
          {r.chosen ? <T kind="label" tone="accent">{S.cleanup_in_use}</T> : <Button id={`cleanup-use-${r.id}`} primary label={S.cleanup_use} press={() => Models.useCleanup(r.id)} />}
          <Button id={`cleanup-remove-${r.id}`} label={fmt(S.models_remove, r.name)} press={() => Models.removeCleanup(r.id)} />
        </View>
          : <>
            {!!r.error && <T kind="small" tone="danger">{fmt(S.models_failed, r.error)}</T>}
            <Button id={`download-cleanup-${r.id}`} primary label={fmt(S.models_download, sizeText(r.downloadMb))} press={() => guard(r.downloadMb, () => Models.downloadCleanup(r.id))} />
          </>}
    </View>
  );
}
