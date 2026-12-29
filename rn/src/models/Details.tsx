import { useWindowDimensions, View } from 'react-native';
import type { Row } from '../bridge/models';
import { space } from '../design/tokens';
import { Sheet } from '../refine/Sheet';
import { Button, Note } from '../settings/parts';
import { S } from '../strings';
import { T } from '../ui/T';
import { fmt } from './Download';

const one = (n: number) => n.toFixed(1);

export function Details({ r, remove, close }: { r: Row; remove(): void; close(): void }) {
  const { fontScale } = useWindowDimensions();
  const line = (label: string, value: string, id: string) => (
    <View style={{ flexDirection: 'row', gap: space.m }}><T kind="small" tone="quiet" style={{ width: 96 * fontScale }}>{label}</T><T testID={id} style={{ flex: 1 }}>{value}</T></View>
  );
  return (
    <Sheet id={`model-details-${r.id}`} title={r.name} close={close}>
      <T>{r.blurb}</T>
      {line(S.models_d_licence, r.license, 'details-licence')}
      {line(S.models_d_revision, r.revision ?? '—', 'details-revision')}
      {line(S.models_d_size, r.size.text, 'details-size')}
      {line(S.models_d_languages, r.languages, 'details-languages')}
      {line(S.models_d_tone, r.tones ? S.models_tone_yes : S.models_tone_no, 'details-tone')}
      {line(S.models_d_english, r.wer !== null ? `${one(r.wer)} % WER · ${r.pcRtfx !== null ? `${one(r.pcRtfx)}x real time (PC)` : 'speed not measured'}` : r.english ? 'not measured' : 'not for English', 'details-english')}
      {line(S.models_d_bangla, !r.bangla ? 'not for Bangla' : r.bnCer !== null ? `${one(r.bnCer)} % CER · ${r.bnWer !== null ? one(r.bnWer) : '—'} % WER` : 'not measured', 'details-bangla')}
      {!r.phoneTested && <Note>{S.models_phone_untested}</Note>}
      {r.installed && <Button id={`model-delete-${r.id}`} label={fmt(S.models_remove, r.name)} press={remove} />}
    </Sheet>
  );
}
