import type { Settings } from '../bridge/settings';
import { T } from '../ui/T';
import { fill, Group, Note, S } from './parts';

export default function About({ s }: { s: Settings }) {
  return (
    <Group title={S.app_name}>
      <T testID="about-version">{fill(S.about_version, s.version)}</T>
      <Note>{S.about_body}</Note>
    </Group>
  );
}
