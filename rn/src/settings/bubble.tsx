import { View } from 'react-native';
import { SettingsBridge, type Settings } from '../bridge/settings';
import { NativeOrb, Shell } from '../bridge/shell';
import { T } from '../ui/T';
import { Button, choices, Chips, fill, Find, Group, Label, Note, Range, S, set, Toggle } from './parts';

export default function Bubble({ s }: { s: Settings }) {
  const v = s.values; const { bubbleMin, bubbleMax } = choices();
  return (
    <>
      <Find k="settings_bubble">
        <Group title={S.settings_bubble}>
          <T>{S.bubble_body}</T>
          <Toggle id="bubble-switch" label={S.bubble_switch} on={s.bubbleOn} set={(x) => void SettingsBridge.bubble(x)} />
          <Label>{S.bubble_mode_title}</Label>
          <Chips value={v.bubbleMode} set={(x) => set('bubbleMode', x)} options={[['always', S.bubble_mode_always, 'bubble-mode-always'], ['typing', S.bubble_mode_typing, 'bubble-mode-typing']]} />
          <Label>{S.bubble_tap_title}</Label>
          <Chips value={v.bubbleTap} set={(x) => set('bubbleTap', x)} options={[['dictate', S.bubble_tap_dictate, 'bubble-tap-dictate'], ['note', S.bubble_tap_note, 'bubble-tap-note']]} />
          <Find k="bubble_type_into_field"><Toggle id="bubble-type-into" label={S.bubble_type_into_field} note={S.bubble_type_into_field_note} on={v.typeIntoField} set={(x) => set('typeIntoField', x)} /></Find>
          {s.accessibilityOn ? <T kind="small" tone="accent">{S.bubble_watch_on}</T> : (v.bubbleMode === 'typing' || v.typeIntoField) && <>
            <Note>{S.bubble_watch_off}</Note>
            <Button id="bubble-watch-open" label={S.bubble_watch_open} press={() => Shell.system('accessibility')} />
          </>}
          <Note>{S.bubble_notification_hide_note}</Note>
          <Button id="bubble-notification" label={S.bubble_notification_hide} press={() => Shell.system('bubbleChannel')} />
          <Find k="bubble_size">
            <Range id="bubble-size" name={S.bubble_size} value={v.bubbleSizeDp} min={bubbleMin} max={bubbleMax} step={1} end={(x) => set('bubbleSizeDp', x)} label={(dp) => <>
              <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><Label>{S.bubble_size}</Label><Label>{fill(S.bubble_size_value, dp)}</Label></View>
              <View style={{ height: bubbleMax, alignItems: 'center', justifyContent: 'center' }}>
                <View testID="bubble-size-preview" collapsable={false}><NativeOrb style={{ width: dp, height: dp }} mode="idle" tone={null} /></View>
              </View>
            </>} />
            <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><Note>{S.bubble_size_tiny}</Note><Note>{S.bubble_size_large}</Note></View>
          </Find>
        </Group>
      </Find>
      <Find k="settings_keepalive">
        <Group title={S.settings_keepalive}>
          <T>{S.keepalive_body}</T>
          <Button id="keepalive-allow" primary disabled={s.batteryExempt} label={s.batteryExempt ? S.keepalive_done : S.keepalive_allow} press={() => Shell.system('battery')} />
          <Button id="keepalive-info" label={S.keepalive_app_info} press={() => Shell.system('appInfo')} />
          <Note>{S.keepalive_steps}</Note>
        </Group>
      </Find>
    </>
  );
}
