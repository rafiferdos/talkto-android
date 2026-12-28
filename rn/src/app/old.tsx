import { router, useLocalSearchParams } from 'expo-router';
import { BackHandler } from 'react-native';
import { OldPages } from '../bridge/shell';
import { open } from '../nav';
/** The pages that are not in React Native yet. */
export default function Old() {
  const { route } = useLocalSearchParams<{ route: string }>();
  return <OldPages testID="old-page" style={{ flex: 1 }} route={route} onLeave={() => (router.canGoBack() ? router.back() : BackHandler.exitApp())} onElsewhere={(e) => open(e.nativeEvent.route)} />;
}
