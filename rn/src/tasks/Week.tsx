import { PermissionsAndroid, Switch, View } from 'react-native';
import { Tasks, type TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { space } from '../design/tokens';
import { S } from '../strings';
import { T } from '../ui/T';

/** The next seven days with how much each holds, and the phone's calendar if the person let talkto read it. */
export function Week({ page }: { page: TasksPage }) {
  const { colors } = useLook();
  const want = async (on: boolean) => Tasks.calendar(on && (await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.READ_CALENDAR!)) === 'granted');
  return <View testID="tasks-week" collapsable={false}>
    <View style={{ flexDirection: 'row', paddingHorizontal: space.m }}>
      {page.week!.map((d) => <View key={d.day} style={{ flex: 1, alignItems: 'center', paddingVertical: space.s }}>
        <T kind="small" tone="quiet">{d.name}</T><T kind="cardTitle">{Number(d.day.slice(8))}</T><T kind="small" tone="quiet">{d.tasks || '·'}</T>
      </View>)}
    </View>
    <View style={{ flexDirection: 'row', alignItems: 'center', paddingHorizontal: space.xl }}>
      <T style={{ flex: 1 }}>{S.tasks_calendar}</T>
      <Switch testID="tasks-calendar" value={page.calendar} onValueChange={(on) => void want(on)} trackColor={{ true: colors.accent, false: colors.line }} thumbColor={colors.text} />
    </View>
    {page.week!.flatMap((d) => d.events).map((e, i) => <T key={i} testID="tasks-calendar-event" kind="small" tone="quiet" style={{ paddingHorizontal: space.xl, paddingVertical: space.xs }}>{e}</T>)}
  </View>;
}
