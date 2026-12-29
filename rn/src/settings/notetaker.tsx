import { router } from 'expo-router';
import { useState } from 'react';
import { PermissionsAndroid, View } from 'react-native';
import { SettingsBridge, type Settings } from '../bridge/settings';
import { Shell } from '../bridge/shell';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { open, routes } from '../nav';
import { Ask } from '../ui/Ask';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { Button, choices, Chips, fill, Find, Group, Label, Note, S, set, Toggle } from './parts';

const whens = [['QuickThenBetter', S.meeting_when_quick], ['WhenFree', S.meeting_when_free], ['Charging', S.meeting_when_charging], ['Manual', S.meeting_when_manual]] as const;

export default function Notetaker({ s }: { s: Settings }) {
  const { colors } = useLook(); const v = s.values; const m = s.meeting;
  const [metered, setMetered] = useState(0);
  const download = () => { const mb = SettingsBridge.meteredMb(); if (mb > 0) setMetered(mb); else SettingsBridge.downloadMeetingModels(); };
  const calendar = async (on: boolean) => {
    if (on && (await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.READ_CALENDAR)) !== 'granted') return;
    set('meetingCalendar', on);
  };
  const models = () => open(routes.models);
  return (
    <>
      {m.waiting && <Group title={S.meeting_set_waiting}>
        <T testID="notetaker-why">{m.waiting.why}</T>
        {!m.waiting.working && <Button id="notetaker-run-now" label={S.meeting_run_now} press={() => void SettingsBridge.runMeetings()} />}
      </Group>}
      {m.missing.length > 0 && <Group title={S.meeting_set_models}>
        <View testID="meeting-missing" collapsable={false} style={{ gap: space.s }}>
          <T>{S.meeting_missing}</T>
          {m.missing.map((w) => <View key={w.name} style={{ flexDirection: 'row', gap: space.m }}><View style={{ flex: 1 }}><T kind="label">{w.name}</T><Note>{w.job}</Note></View><Note>{w.size}</Note></View>)}
          {!!m.error && <T kind="small" tone="danger">{m.error}</T>}
          {m.progress !== null ? <>
            <View style={{ height: 6, borderRadius: radius.full, backgroundColor: colors.line }}><View style={{ height: 6, width: `${Math.round(m.progress * 100)}%`, borderRadius: radius.full, backgroundColor: colors.accent }} /></View>
            <Button id="meeting-download-cancel" label={S.tasks_settings_cancel} press={() => SettingsBridge.cancelMeetingDownload()} />
          </> : <>
            <Button id="meeting-download" primary label={fill(S.meeting_download, m.missingSize)} press={download} />
            <Button id="meeting-other-models" label={S.meeting_other_models} press={models} />
          </>}
        </View>
      </Group>}
      <Find k="meeting_set_language">
        <Group title={S.meeting_set_language}>
          <Chips value={v.meetingLanguage} set={(x) => set('meetingLanguage', x)} options={[['en', S.language_english, 'meeting-language-en'], ['bn', S.language_bangla, 'meeting-language-bn'], ['mix', S.meeting_language_mix, 'meeting-language-mix']]} />
          <Find k="meeting_set_summary_language">
            <Label>{S.meeting_set_summary_language}</Label>
            <Chips value={v.meetingSummaryLanguage} set={(x) => set('meetingSummaryLanguage', x)} options={[['auto', S.meeting_set_as_spoken, 'summary-language-auto'], ['en', S.language_english, 'summary-language-en'], ['bn', S.language_bangla, 'summary-language-bn']]} />
          </Find>
        </Group>
      </Find>
      <Find k="meeting_set_when">
        <Group title={S.meeting_set_when}>
          <View accessibilityRole="radiogroup">
            {whens.map(([id, name]) => <Press key={id} testID={`when-${id}`} accessibilityRole="radio" accessibilityState={{ selected: m.when === id, checked: m.when === id }} onPress={() => SettingsBridge.meetingWhen(id)}
              style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.m, minHeight: 52 }}>
              <View style={{ width: 20, height: 20, borderRadius: radius.full, borderWidth: 2, borderColor: m.when === id ? colors.accent : colors.outline, alignItems: 'center', justifyContent: 'center' }}>{m.when === id && <View style={{ width: 10, height: 10, borderRadius: radius.full, backgroundColor: colors.accent }} />}</View>
              <T style={{ flex: 1 }}>{name}</T>
            </Press>)}
          </View>
        </Group>
      </Find>
      <Find k="meeting_set_better">
        <Group title={S.meeting_set_better}>
          <Note>{S.meeting_set_better_note}</Note>
          <Chips value={v.meetingBetter} set={(x) => set('meetingBetter', x)} options={[['auto', S.meeting_set_auto, 'better-auto'], ...choices().betterModels.map((b): [string, string, string] => [b.id, b.name, `better-${b.id}`]), ['off', S.meeting_set_off, 'better-off']]} />
          {!!m.betterMissing && <><T testID="better-missing">{m.betterMissing}</T><Button id="better-models" label={S.drawer_models} press={models} /></>}
          {!!m.betterTooBig && <T testID="better-too-big" tone="quiet">{m.betterTooBig}</T>}
          <Find k="meeting_set_keep_free">
            <Label>{S.meeting_set_keep_free}</Label>
            <Chips value={v.meetingKeepFreeMb} set={(x) => set('meetingKeepFreeMb', x)} options={m.keepFree.map((k): [number, string, string] => [k.mb, k.label, `keep-free-${k.mb}`])} />
          </Find>
          <Note>{S.meeting_set_keep_free_note}</Note>
        </Group>
      </Find>
      <Find k="meeting_set_detect">
        <Group title={S.meeting_set_detect}>
          <Toggle id="meeting-detect" label={S.meeting_set_detect_switch} on={v.meetingDetect} set={(x) => set('meetingDetect', x)} />
          {v.meetingDetect && !m.detectorOn && <><Note>{S.meeting_set_needs_orb}</Note><Button id="meeting-needs-orb" label={S.settings_cat_bubble} press={() => router.push({ pathname: '/settings/[page]', params: { page: 'bubble' } })} /></>}
          <Find k="meeting_set_calendar"><Toggle id="meeting-calendar" label={S.meeting_set_calendar} disabled={!v.meetingDetect} on={m.calendar} set={(x) => void calendar(x)} /></Find>
          <Toggle id="meeting-phone-calls" label={S.meeting_set_phone_calls} disabled={!v.meetingDetect} on={v.meetingPhoneCalls} set={(x) => set('meetingPhoneCalls', x)} />
          {m.blocked.length > 0 && <>
            <Label>{S.meeting_set_blocked}</Label>
            {m.blocked.map((b) => <View key={b.pkg} style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}><T style={{ flex: 1 }}>{b.name}</T><Button id={`unblock-${b.pkg}`} label={S.meeting_set_ask_again} press={() => SettingsBridge.unblock(b.pkg)} /></View>)}
          </>}
          <Find k="meeting_set_calls">
            <Label>{S.meeting_set_calls}</Label>
            <T testID="meeting-calls-status">{m.callsHeard ? S.meeting_set_calls_on : S.meeting_set_calls_off}</T>
          </Find>
          {!m.callsHeard && <Button id="meeting-hear-calls" label={S.meeting_set_calls_open} press={() => Shell.system('accessibility')} />}
        </Group>
      </Find>
      <Find k="meeting_set_audio">
        <Group title={S.meeting_set_audio}>
          <Chips value={v.meetingKeepAudio} set={(x) => set('meetingKeepAudio', x)} options={[['always', S.meeting_set_audio_always, 'keep-audio-always'], ['30', S.meeting_set_audio_30, 'keep-audio-30'], ['delete', S.meeting_set_audio_delete, 'keep-audio-delete']]} />
        </Group>
      </Find>
      {metered > 0 && <Ask title={S.download_mobile_title} yes={S.download_mobile_ok} yesId="download-mobile-ok" no={() => setMetered(0)} done={() => { setMetered(0); SettingsBridge.downloadMeetingModels(); }}>
        <T>{fill(S.download_mobile_text, metered >= 1000 ? `${(metered / 1024).toFixed(1)} GB` : `${metered} MB`)}</T>
      </Ask>}
    </>
  );
}
