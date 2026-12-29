import { useState } from 'react';
import { View } from 'react-native';
import { SettingsBridge, type Settings } from '../bridge/settings';
import { space } from '../design/tokens';
import { T } from '../ui/T';
import { Button, Find, Group, Note, S } from './parts';

export default function Privacy({ s }: { s: Settings }) {
  const [status, setStatus] = useState<string | null>(null);
  const run = async (what: Promise<string | null>) => setStatus(await what);
  const none = !s.exportFolder;
  return (
    <>
      <Find k="settings_export">
        <Group title={S.settings_export}>
          <Note>{S.export_body}</Note>
          <T testID="export-folder-name">{s.exportFolder ?? S.export_no_folder}</T>
          <Button id="export-folder" label={none ? S.export_choose : S.export_change} press={() => void SettingsBridge.exportFolder()} />
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
            <Button id="export-notes" label={S.export_notes} primary disabled={none} press={() => void run(SettingsBridge.exportNotes())} />
            <Button id="export-history" label={S.export_history} disabled={none} press={() => void run(SettingsBridge.exportDictations())} />
          </View>
          {!!status && <T testID="export-status" tone="accent">{status}</T>}
        </Group>
      </Find>
      <Find k="settings_privacy"><Group title={S.settings_privacy}><Note>{S.privacy_body}</Note></Group></Find>
    </>
  );
}
