import { View } from 'react-native';
import type { JobRow, Part } from '../bridge/models';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { Sheet } from '../refine/Sheet';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { fmt, size } from './Download';
import { jobNames } from './Set';

/** Why one would take this model from the short list. */
const reasons: Record<string, string> = {
  'parakeet-v2': S.pick_parakeet, 'canary-180m': S.pick_canary, 'kitten-asr-small-enhanced': S.pick_kitten, 'whisper-turbo': S.pick_turbo,
  'indic-bn': S.pick_indic, 'fastconformer-bn': S.pick_fastconformer, 'cleanup:gemma4:e2b': S.pick_e2b, 'cleanup:gemma4:e4b': S.pick_e4b, 'cleanup:qwen3:0.6b': S.pick_qwen,
};

/** The short list for one job: a tap on a model that is here uses it, the line of another says what it downloads. */
export function JobSheet({ j, pick, close }: { j: JobRow; pick(p: Part): void; close(): void }) {
  const { colors } = useLook();
  return (
    <Sheet id="job-sheet" title={jobNames[j.job]} close={close}>
      {j.options.map((p) => {
        const on = p.id === j.now?.id;
        return (
          <Press key={p.id} testID={`job-pick-${p.id}`} accessibilityRole="radio" accessibilityState={{ selected: on, checked: on }} onPress={() => pick(p)} style={{ flexDirection: 'row', gap: space.m, minHeight: 72, justifyContent: 'flex-start' }}>
            <View style={{ width: 20, height: 20, borderRadius: radius.full, borderWidth: 2, borderColor: on ? colors.accent : colors.outline, alignItems: 'center', justifyContent: 'center' }}>{on && <View style={{ width: 10, height: 10, borderRadius: radius.full, backgroundColor: colors.accent }} />}</View>
            <View style={{ flex: 1 }}><T kind="cardTitle">{p.name}</T>{!!reasons[p.id] && <T kind="small" tone="quiet">{reasons[p.id]}</T>}</View>
            <T kind="small" tone={p.installed ? 'quiet' : 'accent'}>{p.installed ? S.set_here : fmt(S.meeting_download, size(p.mb))}</T>
          </Press>
        );
      })}
    </Sheet>
  );
}
