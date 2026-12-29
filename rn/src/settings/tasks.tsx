import { Host, TimePickerDialog } from '@expo/ui/jetpack-compose';
import { useState } from 'react';
import { View } from 'react-native';
import type { Settings } from '../bridge/settings';
import { Shell } from '../bridge/shell';
import { space } from '../design/tokens';
import { T } from '../ui/T';
import { Button, Chips, fill, Find, Group, Label, Note, S, set } from './parts';

const two = (n: number) => String(n).padStart(2, '0');
const snooze = (m: number) => (m % 60 === 0 ? fill(S.tasks_settings_hours, m / 60) : fill(S.tasks_settings_minutes, m));

export default function Tasks({ s }: { s: Settings }) {
  const [picking, setPicking] = useState(false); const v = s.values;
  const at = `${two(Math.floor(v.allDayMinute / 60))}:${two(v.allDayMinute % 60)}`;
  return (
    <Group title={S.settings_cat_tasks}>
      <Find k="tasks_settings_allday">
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
          <T style={{ flex: 1 }}>{S.tasks_settings_allday}</T>
          <Button id="settings-allday-time" label={at} press={() => setPicking(true)} />
        </View>
        <Note>{S.tasks_settings_allday_note}</Note>
      </Find>
      <Find k="tasks_settings_snooze_short">
        <Label>{S.tasks_settings_snooze_short}</Label>
        <Chips value={v.snoozeShort} set={(m) => set('snoozeShort', m)} options={[5, 10, 15, 30].map((m): [number, string, string] => [m, snooze(m), `settings-snooze-short-${m}`])} />
      </Find>
      <Find k="tasks_settings_snooze_long">
        <Label>{S.tasks_settings_snooze_long}</Label>
        <Chips value={v.snoozeLong} set={(m) => set('snoozeLong', m)} options={[30, 60, 120, 180].map((m): [number, string, string] => [m, snooze(m), `settings-snooze-long-${m}`])} />
      </Find>
      <Find k="tasks_settings_alarms">
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
          <View testID="settings-alarms-status" accessible style={{ flex: 1 }}>
            <T>{S.tasks_settings_alarms}</T>
            <Note>{s.exactAlarms ? S.tasks_settings_alarms_on : S.tasks_settings_alarms_off}</Note>
          </View>
          {!s.exactAlarms && <Button id="settings-alarms-fix" label={S.tasks_settings_fix} press={() => Shell.system('alarms')} />}
        </View>
      </Find>
      {picking && <Host matchContents>
        <TimePickerDialog initialDate={new Date(2026, 0, 1, Math.floor(v.allDayMinute / 60), v.allDayMinute % 60).toISOString()} confirmButtonLabel={S.tasks_settings_ok} dismissButtonLabel={S.tasks_settings_cancel}
          onDismissRequest={() => setPicking(false)} onDateSelected={(d) => { set('allDayMinute', d.getHours() * 60 + d.getMinutes()); setPicking(false); }} />
      </Host>}
    </Group>
  );
}
