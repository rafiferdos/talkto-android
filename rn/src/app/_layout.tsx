import '../global.css';
import { router, Stack, usePathname, useRootNavigationState } from 'expo-router';
import { HeroUINativeProvider } from 'heroui-native';
import { useEffect, useRef } from 'react';
import { TurboModuleRegistry } from 'react-native';
import { GestureHandlerRootView } from 'react-native-gesture-handler';
import { askVoice } from '../ask';
import { Shell } from '../bridge/shell';
import { Voice, type VoiceState } from '../bridge/voice';
import { LookProvider, useLook } from '../design/look';
import { launch, open, routes } from '../nav';
import { OrbProvider } from '../orb/OrbLayer';
import { HeroProvider } from '../ui/Hero';
import { VoiceCard } from '../ui/VoiceCard';

// made at the start whatever else waits (metro.config.js, inlineRequires): the root view asks for its registry first
TurboModuleRegistry.get('RNGestureHandlerModule');

/** What brought the app to the front, and a recording that began somewhere else (tile, notification, the floating orb). */
function Arrivals() {
  const ready = !!useRootNavigationState()?.key;
  const path = useRef(''); path.current = usePathname();
  useEffect(() => {
    if (!ready) return;
    let recording = false;
    const heard = (s: VoiceState & { forTasks?: boolean }) => {
      const began = s.kind === 'recording' && !recording; recording = s.kind === 'recording';
      if (began && !s.forTasks && path.current !== '/old' && path.current !== '/live') open(routes.live);   // the old pages take themselves there
    };
    const take = async () => {
      const l = Shell.takeLaunch(); if (!l) return;
      if (l.kind !== 'start') return launch(l, !!Voice.current().forTasks);
      if (await askVoice()) Voice.start(null);
    };
    if (!Shell.onboarded) router.replace({ pathname: '/old', params: { route: routes.onboarding } });
    const a = Voice.addListener('state', heard), b = Shell.addListener('launch', take);
    heard(Voice.current()); take();   // whatever happened before anyone was listening
    return () => { a.remove(); b.remove(); };
  }, [ready]);
  return null;
}

/** A page that grows out of a card draws itself over the page behind (ui/Hero.tsx). */
const over = { presentation: 'transparentModal', animation: 'none', contentStyle: { backgroundColor: 'transparent' } } as const;

/** The pages, on the theme's ground: a transition never shows another colour. */
function Pages() {
  const ground = { backgroundColor: useLook().colors.background };
  return <HeroProvider><OrbProvider><Stack screenOptions={{ headerShown: false, contentStyle: ground }}><Stack.Screen name="note/[id]" options={over} /><Stack.Screen name="live" options={over} /></Stack><Arrivals /><VoiceCard /></OrbProvider></HeroProvider>;
}

export default function Root() {
  return <GestureHandlerRootView style={{ flex: 1 }}><LookProvider><HeroUINativeProvider><Pages /></HeroUINativeProvider></LookProvider></GestureHandlerRootView>;
}
