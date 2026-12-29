import { Switch, View } from 'react-native';
import { Tasks, type TasksPage } from '../bridge/tasks';
import { useLook } from '../design/look';
import { space } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { Chip } from './Views';

const days = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];

export function Goals({ goals }: { goals: NonNullable<TasksPage['goals']> }) {
  const { colors } = useLook();
  const fact = (id: string, name: string, value: string) => <View testID={id} collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', minHeight: 40, borderBottomWidth: 1, borderColor: colors.line }}><T style={{ flex: 1 }}>{name}</T><T>{value}</T></View>;
  const stepper = (id: string, name: string, value: number, what: 'daily' | 'weekly') => <View style={{ flexDirection: 'row', alignItems: 'center' }}>
    <T style={{ flex: 1 }}>{name}</T>
    <Press testID={`${id}-less`} accessibilityLabel={`${name} −`} onPress={() => void Tasks.goal(what, value - 1)}><T kind="title">−</T></Press>
    <T testID={id}>{value}</T>
    <Press testID={`${id}-more`} accessibilityLabel={`${name} +`} onPress={() => void Tasks.goal(what, value + 1)}><T kind="title">+</T></Press>
  </View>;
  return <View testID="tasks-productivity" collapsable={false} style={{ paddingHorizontal: space.xl, gap: space.xs }}>
    {fact('karma-points', S.tasks_karma, `${goals.points}  ${goals.level}`)}
    {fact('karma-today', S.tasks_today_goal, `${goals.today} / ${goals.daily}`)}
    {fact('karma-week', S.tasks_week_goal, `${goals.week} / ${goals.weekly}`)}
    {fact('karma-daily-streak', S.tasks_daily_streak, `${goals.streak}`)}
    {fact('karma-weekly-streak', S.tasks_weekly_streak, `${goals.weekStreak}`)}
    {stepper('goal-daily', S.tasks_daily_goal, goals.daily, 'daily')}
    {stepper('goal-weekly', S.tasks_weekly_goal, goals.weekly, 'weekly')}
    <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 48 }}>
      <T style={{ flex: 1 }}>{S.tasks_vacation}</T>
      <Switch testID="karma-vacation" value={goals.vacation} onValueChange={(v) => void Tasks.goal('vacation', v ? 1 : 0)} trackColor={{ true: colors.accent, false: colors.line }} thumbColor={colors.text} />
    </View>
    <T>{S.tasks_days_off}</T>
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
      {days.map((d, i) => <Chip key={d} id={`day-off-${i + 1}`} name={d} on={goals.daysOff.includes(i + 1)} press={() => void Tasks.goal('dayOff', i + 1)} />)}
    </View>
  </View>;
}
