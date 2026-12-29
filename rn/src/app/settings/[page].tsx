import { router, useLocalSearchParams } from 'expo-router';
import type { Cat } from '../../settings';
import { SettingsPage } from '../../settings/Page';

export default function One() {
  const { page, find } = useLocalSearchParams<{ page: Cat; find?: string }>();
  return <SettingsPage id={page} find={find} back={() => router.back()} />;
}
