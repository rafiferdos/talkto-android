import { useEffect, useState } from 'react';
import Animated, { FadeInDown, FadeOut } from 'react-native-reanimated';
import { Home, type Snack as Message } from '../bridge/home';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { P, plural, S } from '../strings';
import { Press } from './Press';
import { T } from './T';

function words({ kind, count }: Message) {
  if (kind === 'Copied') return S.snack_copied;
  if (kind === 'Duplicated') return S.snack_duplicated;
  if (kind === 'TrashEmptied') return S.snack_trash_emptied;
  return plural(P[({ Archived: 'snack_archived', Unarchived: 'snack_unarchived', Trashed: 'snack_trashed', Restored: 'snack_restored', Deleted: 'snack_deleted' } as const)[kind]], count);
}
/** One message at a time, six seconds, with Undo where there is one. */
export function Snack({ bottom }: { bottom: number }) {
  const { colors } = useLook(); const [message, setMessage] = useState<Message | null>(null);
  useEffect(() => { const s = Home.addListener('snack', setMessage); return () => s.remove(); }, []);
  useEffect(() => { if (!message) return; const t = setTimeout(() => setMessage(null), 6000); return () => clearTimeout(t); }, [message]);
  if (!message) return null;
  return (
    <Animated.View key={message.id} entering={FadeInDown} exiting={FadeOut} testID="snack" accessibilityLiveRegion="polite" collapsable={false}
      style={{ position: 'absolute', left: space.l, right: space.l, bottom, minHeight: 52, flexDirection: 'row', alignItems: 'center', paddingLeft: space.l, borderRadius: radius.picture, backgroundColor: colors.inverse }}>
      <T tone="onInverse" style={{ flex: 1, paddingVertical: space.s }}>{words(message)}</T>
      {message.undo && <Press testID="snack-undo" style={{ paddingHorizontal: space.l }} onPress={() => { Home.undo(message.id); setMessage(null); }}><T kind="label" style={{ color: colors.inverseAccent }}>{S.undo}</T></Press>}
    </Animated.View>
  );
}
