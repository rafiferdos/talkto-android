import { View } from 'react-native';
import { Tasks, type Which as Question } from '../bridge/tasks';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

export type Message = { text: string; tag: 'tasks-review' | 'tasks-answer' | 'tasks-snack'; ms: number; change: number | null };

/** What just happened, with Undo where there is something to take back. */
export function Strip({ message, gone }: { message: Message; gone(): void }) {
  const { colors } = useLook();
  return <View testID={message.tag} collapsable={false} accessibilityLiveRegion="polite" style={{ flexDirection: 'row', alignItems: 'center', minHeight: 52, paddingLeft: space.l, borderRadius: radius.picture, backgroundColor: colors.inverse }}>
    <T tone="onInverse" style={{ flex: 1, paddingVertical: space.s }}>{message.text}</T>
    {message.change != null && <Press testID="tasks-undo" style={{ paddingHorizontal: space.l }} onPress={() => { void Tasks.revert(message.change!); gone(); }}><T kind="label" style={{ color: colors.inverseAccent }}>{S.tasks_undo}</T></Press>}
  </View>;
}

/** A spoken change that fits two tasks, or none: it is asked, never guessed. */
export function Which({ question, gone }: { question: Question; gone(): void }) {
  const { colors } = useLook();
  return <View testID="tasks-which" collapsable={false} style={{ gap: space.xs, padding: space.l, borderRadius: radius.picture, backgroundColor: colors.raised }}>
    <T>{question.phrase}</T>
    {question.options.map((o) => <Press key={o.id} testID={`tasks-which-${o.id}`} onPress={() => { void Tasks.choose(o.id); gone(); }} style={{ alignItems: 'flex-start' }}><T kind="label" tone="accent" numberOfLines={1}>{o.title}</T></Press>)}
    <View style={{ flexDirection: 'row', gap: space.l }}>
      {question.canAdd && <Press testID="tasks-which-new" onPress={() => { void Tasks.addAsNew(); gone(); }}><T kind="label" tone="accent">{S.tasks_which_new}</T></Press>}
      <Press testID="tasks-which-dismiss" onPress={gone}><T kind="label">{S.dialog_cancel}</T></Press>
    </View>
  </View>;
}
