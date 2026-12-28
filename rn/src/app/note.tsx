import { useLocalSearchParams } from 'expo-router';
import { OldPages } from '../bridge/shell';
import { useLook } from '../design/look';
import { open } from '../nav';
import { HeroPage } from '../ui/Hero';

/** A note grown out of its card. The editor itself is still the Compose one (phase 2 replaces it). */
export default function Note() {
  const { route } = useLocalSearchParams<{ route: string }>();
  return <HeroPage color={useLook().colors.background}>{(close) => <OldPages testID="old-page" style={{ flex: 1 }} route={route} onLeave={close} onElsewhere={(e) => open(e.nativeEvent.route)} />}</HeroPage>;
}
