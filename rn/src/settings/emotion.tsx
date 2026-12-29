import { Text } from 'react-native';
import { SettingsBridge, type Settings } from '../bridge/settings';
import { useLook } from '../design/look';
import { type as fonts } from '../design/tokens';
import { T } from '../ui/T';
import { Chips, Find, Group, Label, Note, S, set, Toggle } from './parts';

export default function Emotion({ s }: { s: Settings }) {
  const { colors, tones } = useLook();
  const sample: [string, string | null][] = [[S.emotion_sample_1, null], [S.emotion_sample_2, 'Excitement'], [S.emotion_sample_3, null], [S.emotion_sample_4, 'Sad']];
  return (
    <Find k="settings_emotion">
      <Group title={S.settings_emotion}>
        <T>{S.emotion_body}</T>
        <Toggle id="emotion-show" label={S.emotion_show} on={s.values.toneShow} set={(v) => set('toneShow', v)} />
        {s.values.toneShow && <>
          <Label>{S.emotion_sensitivity}</Label>
          <Chips value={s.values.toneSensitivity} set={(v) => set('toneSensitivity', v)} options={[['strict', S.emotion_strict, 'emotion-strict'], ['balanced', S.emotion_balanced, 'emotion-balanced'], ['everything', S.emotion_everything, 'emotion-everything']]} />
          <Note>{S.emotion_sensitivity_note}</Note>
          <Label>{S.emotion_colours}</Label>
          <Chips value={s.toneTheme} set={(v) => SettingsBridge.toneTheme(v)} options={[['highlighter', S.emotion_highlighter, 'tone-theme-highlighter'], ['deep', S.emotion_deep, 'tone-theme-deep'], ['chalk', S.emotion_chalk, 'tone-theme-chalk']]} />
          <Text testID="emotion-preview" style={[fonts.cardTitle, { color: colors.text, lineHeight: 34 }]}>
            {sample.map(([words, tone]) => {
              const t = tone ? tones[tone] : null;
              return t ? <Text key={words} style={{ backgroundColor: t.bg, color: t.fg }}>{`${t.emoji} ${words}`}</Text> : ` ${words} `;
            })}
          </Text>
        </>}
      </Group>
    </Find>
  );
}
