import { useState } from 'react';
import { View } from 'react-native';
import { SettingsBridge, type Settings } from '../bridge/settings';
import { open, routes } from '../nav';
import { Styles } from '../refine/Styles';
import { T } from '../ui/T';
import { Button, choices, Chips, fill, Find, Group, Label, Note, S, set, TextBox, Toggle } from './parts';

const sample = 'um so i think we should uh meet on tuesday at three and bring the the budget numbers';

export default function Cleanup({ s }: { s: Settings }) {
  const v = s.values;
  const [testing, setTesting] = useState(false); const [result, setResult] = useState<string | null>(null);
  const styles = choices().cleanupStyles; const style = styles.find((x) => x.id === v.cleanupStyle) ?? styles[0]!;
  const test = async () => { setTesting(true); setResult(null); try { setResult(await SettingsBridge.testCleanup()); } finally { setTesting(false); } };
  return (
    <Find k="settings_cleanup">
      <Group title={S.settings_cleanup}>
        <Note>{S.cleanup_body}</Note>
        <Toggle id="cleanup-switch" label={S.cleanup_switch} on={v.cleanupOn} set={(x) => set('cleanupOn', x)} />
        {v.cleanupOn && <>
          <Label>{S.cleanup_style}</Label>
          <Chips value={style.id} set={(x) => set('cleanupStyle', x)} options={styles.map((x): [string, string, string] => [x.id, x.name, `cleanup-style-${x.name}`])} />
          <Note>{style.short}</Note>
          {style.custom && <TextBox id="cleanup-custom" label={S.cleanup_custom_hint} value={v.cleanupCustom} set={(x) => set('cleanupCustom', x)} multiline />}
          <Label>{S.cleanup_source}</Label>
          <Chips value={v.cleanupSource} set={(x) => set('cleanupSource', x)} options={[['device', S.cleanup_on_phone, 'cleanup-source-device'], ['server', S.cleanup_my_server, 'cleanup-source-server']]} />
          {v.cleanupSource === 'device' ? <>
            <T>{s.cleanup.modelLine}</T>
            <Button id="cleanup-choose" label={S.cleanup_choose_model} press={() => open(routes.models)} />
            <Toggle id="cleanup-gpu" label={S.cleanup_gpu} on={v.cleanupGpu} set={(x) => SettingsBridge.cleanupGpu(x)} />
            <Note>{s.cleanup.gpuBlocked ? S.cleanup_gpu_blocked : S.cleanup_gpu_note}</Note>
          </> : <>
            <TextBox id="cleanup-url" label={S.cleanup_server_url} value={v.cleanupUrl} set={(x) => set('cleanupUrl', x)} keyboardType="url" />
            <TextBox id="cleanup-server-model" label={S.cleanup_server_model} value={v.cleanupServerModel} set={(x) => set('cleanupServerModel', x)} />
            {/* the stored key never comes back: dots say there is one, and typing replaces it */}
            <TextBox id="cleanup-key" label={S.cleanup_server_key} value="" set={(x) => SettingsBridge.serverKey(x)} secureTextEntry placeholder={s.cleanup.hasKey ? '••••••••' : ''} />
            <Note>{S.cleanup_server_note}</Note>
          </>}
          <Button id="cleanup-test" primary disabled={testing} label={testing ? S.cleanup_testing : S.cleanup_test} press={() => void test()} />
          {result !== null && <>
            <Note>{fill(S.cleanup_test_in, sample)}</Note>
            <T testID="cleanup-result">{fill(S.cleanup_test_out, result)}</T>
          </>}
        </>}
        <Label>{S.refine_styles}</Label>
        <Note>{S.refine_styles_note}</Note>
        <View testID="settings-refine-styles" collapsable={false}><Styles on run={() => {}} /></View>
      </Group>
    </Find>
  );
}
