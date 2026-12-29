import { useEffect, useState } from 'react';
import { AppState, PermissionsAndroid, Platform, View } from 'react-native';
import { Tasks } from '../bridge/tasks';
import { useLook } from '../design/look';
import { space } from '../design/tokens';
import { Sheet } from '../refine/Sheet';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

const hasNotifications = () => (Number(Platform.Version) < 33 ? Promise.resolve(true) : PermissionsAndroid.check(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS!));

/** Shown once, when a reminder is first made and something is missing. */
export function Permission({ exact, close }: { exact: boolean; close(): void }) {
  const { colors } = useLook();
  const [notifications, setNotifications] = useState(true);
  useEffect(() => {
    const look = () => void hasNotifications().then(setNotifications);
    look();
    // coming back from Android's own settings page: read both again
    const s = AppState.addEventListener('change', (state) => { if (state === 'active') { look(); Tasks.open(); } });
    return () => s.remove();
  }, []);
  const row = (name: string, allowed: boolean, id: string, allow: () => void) => <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 56, borderTopWidth: 1, borderColor: colors.line }}>
    <View style={{ flex: 1 }}><T>{name}</T><T kind="small" tone="quiet">{allowed ? S.reminder_permission_allowed : S.reminder_permission_needed}</T></View>
    {!allowed && <Press testID={id} onPress={allow} style={{ paddingHorizontal: space.l }}><T kind="label" tone="accent">{S.reminder_permission_allow}</T></Press>}
  </View>;
  return <Sheet id="reminder-permission-sheet" title={S.reminder_permission_title} close={close}>
    {row(S.reminder_permission_notifications, notifications, 'perm-notifications', () => void PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS!).then(() => hasNotifications().then(setNotifications)))}
    {row(S.reminder_permission_alarms, exact, 'perm-alarms', () => Tasks.askExactAlarms())}
    <T kind="small" tone="quiet">{S.reminder_permission_note}</T>
    <Press testID="perm-later" onPress={close} style={{ alignSelf: 'flex-start' }}><T kind="label">{S.reminder_permission_later}</T></Press>
  </Sheet>;
}
