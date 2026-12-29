import { ArrowLeft } from 'lucide-react-native';
import { useMemo, useRef, type ComponentRef, type FC } from 'react';
import { ScrollView, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import type { Settings } from '../bridge/settings';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import About from './about';
import Appearance from './appearance';
import Bubble from './bubble';
import Cleanup from './cleanup';
import Emotion from './emotion';
import Keyboard from './keyboard';
import Notetaker from './notetaker';
import Privacy from './privacy';
import Tasks from './tasks';
import Voice from './voice';
import { catTitle, type Cat } from '.';
import { Found, useSettings } from './parts';

const pages: Record<Cat, FC<{ s: Settings }>> = { appearance: Appearance, voice: Voice, emotion: Emotion, cleanup: Cleanup, bubble: Bubble, keyboard: Keyboard, notetaker: Notetaker, tasks: Tasks, privacy: Privacy, about: About };

export function BackButton({ back }: { back(): void }) {
  const { colors } = useLook();
  return <Press testID="settings-back" accessibilityLabel={S.navigate_back} onPress={back} style={{ alignSelf: 'flex-start', borderRadius: radius.full, margin: space.xs }}><ArrowLeft size={22} color={colors.text} /></Press>;
}

export function SettingsPage({ id, find, back }: { id: Cat; find?: string; back(): void }) {
  const insets = useSafeAreaInsets(); const s = useSettings();
  const scroll = useRef<ComponentRef<typeof ScrollView>>(null); const content = useRef<ComponentRef<typeof View>>(null);
  const found = useMemo(() => ({
    key: find,
    show: (at: { current: ComponentRef<typeof View> | null }) => { if (content.current) at.current?.measureLayout(content.current, (_x, y) => scroll.current?.scrollTo({ y: Math.max(0, y - 80) })); },
  }), [find]);
  const Body = pages[id];
  return (
    <View style={{ flex: 1, paddingTop: insets.top }}>
      <BackButton back={back} />
      <ScrollView ref={scroll} testID={`settings-page-${id}`} keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingHorizontal: space.l, paddingBottom: insets.bottom + space.huge }}>
        <View ref={content} collapsable={false} style={{ gap: space.xl }}>
          <T kind="display" style={{ paddingHorizontal: space.s }}>{catTitle(id)}</T>
          {s && <Found.Provider value={found}><Body s={s} /></Found.Provider>}
        </View>
      </ScrollView>
    </View>
  );
}
