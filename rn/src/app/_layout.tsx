import { router, Stack, usePathname, useRootNavigationState } from 'expo-router';
import { useEffect, useRef } from 'react';
import { askVoice } from '../ask';
import { Shell } from '../bridge/shell';
import { Voice, type VoiceState } from '../bridge/voice';
import { LookProvider } from '../design/look';
import { launch, open, routes } from '../nav';

/** What brought the app to the front, and a recording that began somewhere else (tile, notification, the floating orb). */
function Arrivals() {
  const ready = !!useRootNavigationState()?.key;
  const path = useRef(''); path.current = usePathname();
  useEffect(() => {
    if (!ready) return;
    let recording = false;
    const heard = (s: VoiceState & { forTasks?: boolean }) => {
      const began = s.kind === 'recording' && !recording; recording = s.kind === 'recording';
      if (began && !s.forTasks && path.current !== '/old') open(routes.live);   // the old pages take themselves there
    };
    const take = async () => {
      const l = Shell.takeLaunch(); if (!l) return;
      if (l.kind !== 'start') return launch(l, !!(Voice.current() as { forTasks?: boolean }).forTasks);
      if (await askVoice()) Voice.start(null);
    };
    if (!Shell.onboarded) router.replace({ pathname: '/old', params: { route: routes.onboarding } });
    const a = Voice.addListener('state', heard), b = Shell.addListener('launch', take);
    heard(Voice.current()); take();   // whatever happened before anyone was listening
    return () => { a.remove(); b.remove(); };
  }, [ready]);
  return null;
}

export default function Root() {
  return <LookProvider><Stack screenOptions={{ headerShown: false }} /><Arrivals /></LookProvider>;
}
