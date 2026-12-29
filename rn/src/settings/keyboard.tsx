import { View } from 'react-native';
import type { Settings } from '../bridge/settings';
import { Shell } from '../bridge/shell';
import { space } from '../design/tokens';
import { T } from '../ui/T';
import { Button, Find, Group, Note, S, set, Toggle } from './parts';

export default function Keyboard({ s }: { s: Settings }) {
  return (
    <Find k="settings_keyboard">
      <Group title={S.settings_keyboard}>
        <T>{S.keyboard_body}</T>
        <Find k="keyboard_colour"><Toggle id="keyboard-colour" label={S.keyboard_colour} on={s.values.imeColour} set={(v) => set('imeColour', v)} /></Find>
        <Note>{S.keyboard_colour_note}</Note>
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
          <Button id="keyboard-enable" label={S.keyboard_enable} primary press={() => Shell.system('keyboards')} />
          <Button id="keyboard-choose" label={S.keyboard_choose} press={() => Shell.system('chooseKeyboard')} />
        </View>
      </Group>
    </Find>
  );
}
