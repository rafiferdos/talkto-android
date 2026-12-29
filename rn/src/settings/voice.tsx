import { SettingsBridge, type Settings } from '../bridge/settings';
import { open, routes } from '../nav';
import { T } from '../ui/T';
import { Button, Chips, Find, Group, Note, S, set, Toggle } from './parts';

export default function Voice({ s }: { s: Settings }) {
  const v = s.values;
  return (
    <>
      <Find k="settings_language">
        <Group title={S.settings_language}>
          <Chips value={v.language} set={(x) => set('language', x)} options={[['en', S.language_english, 'language-en'], ['bn', S.language_bangla, 'language-bn'], ['auto', S.language_auto, 'language-auto']]} />
          {!!s.languageNote && <>
            <T testID="language-note" kind="small" tone="danger">{s.languageNote}</T>
            <Button id="language-choose" label={S.language_choose_model} press={() => open(routes.models)} />
          </>}
        </Group>
      </Find>
      <Find k="settings_speed_title">
        <Group title={S.settings_speed_title}>
          <T>{S.settings_speed_body}</T>
          <Chips value={s.autoProfile} set={(x) => SettingsBridge.autoProfile(x)} options={[['quality', S.speed_auto_quality, 'speed-quality'], ['speed', S.speed_auto_speed, 'speed-speed'], ['manual', S.speed_manual, 'speed-manual']]} />
          <Find k="settings_auto_title"><Toggle id="auto-title" label={S.settings_auto_title} note={S.settings_auto_title_note} on={v.autoTitle} set={(x) => set('autoTitle', x)} /></Find>
        </Group>
      </Find>
      <Find k="settings_backend">
        <Group title={S.settings_backend}>
          <Chips value={s.speechBackend} set={(x) => SettingsBridge.speechBackend(x)} options={[['auto', S.backend_auto, 'speech-backend-auto'], ['gpu', S.backend_gpu, 'speech-backend-gpu'], ['cpu', S.backend_cpu, 'speech-backend-cpu']]} />
          {!!s.gpuStatus && <Note id="speech-backend-status">{s.gpuStatus}</Note>}
        </Group>
      </Find>
      <Find k="settings_mic">
        <Group title={S.settings_mic}>
          <Chips value={v.micDeviceId} set={(x) => set('micDeviceId', x)} options={[[0, S.mic_auto, 'mic-auto'], ...s.microphones.map((m): [number, string, string] => [m.id, m.label, `mic-${m.id}`])]} />
          <Toggle id="mic-boost" label={S.mic_boost} note={S.mic_boost_note} on={v.micBoost} set={(x) => set('micBoost', x)} />
          <Note>{S.mic_note}</Note>
        </Group>
      </Find>
    </>
  );
}
