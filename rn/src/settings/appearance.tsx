import { Check } from 'lucide-react-native';
import { useRef, useState, type ComponentRef } from 'react';
import { Modal, ScrollView, useWindowDimensions, View } from 'react-native';
import Animated, { useAnimatedStyle, useSharedValue, withTiming } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { SettingsBridge, type Choices, type Settings } from '../bridge/settings';
import { NativeOrb } from '../bridge/shell';
import { useLook } from '../design/look';
import { useReduced } from '../design/motion';
import { radius, space } from '../design/tokens';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { choices, Chips, fill, Find, Group, Label, Note, Range, S, Toggle } from './parts';

type Theme = Choices['themes'][number];

function Tile({ theme, chosen, enabled, pick }: { theme: Theme; chosen: boolean; enabled: boolean; pick(x: number, y: number): void }) {
  const { colors, dark } = useLook(); const r = dark ? theme.dark : theme.light;
  const bar = (width: `${number}%`, colour: string) => <View style={{ width, height: 5, borderRadius: radius.full, backgroundColor: colour }} />;
  return (
    <View style={{ width: '47%' }}>
      <Press testID={`theme-${theme.id}`} disabled={!enabled} accessibilityRole="radio" accessibilityLabel={theme.label} accessibilityState={{ selected: chosen, checked: chosen, disabled: !enabled }}
        onPress={(e) => pick(e.nativeEvent.pageX, e.nativeEvent.pageY)}
        style={{ height: 120, alignItems: 'stretch', justifyContent: 'flex-start', gap: space.s, padding: space.m, borderRadius: radius.picture, borderWidth: chosen ? 2 : 1, borderColor: chosen ? colors.text : r.line, backgroundColor: r.ground }}>
        <View style={{ flexDirection: 'row', gap: space.xs }}>{['#59EB9E', '#6699FF', '#FF4545'].map((c) => <View key={c} style={{ width: 14, height: 3, borderRadius: radius.full, backgroundColor: c }} />)}</View>
        <T kind="small" style={{ color: r.quiet }}>12:35</T>
        {bar('80%', r.text)}{bar('55%', r.quiet)}
        {chosen && <View style={{ position: 'absolute', top: space.s, right: space.s }}><Check size={16} color={r.text} /></View>}
      </Press>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, paddingTop: space.xs }} importantForAccessibility="no-hide-descendants"><T kind="label">{theme.label}</T><View style={{ width: 8, height: 8, borderRadius: radius.full, backgroundColor: theme.accent }} /></View>
    </View>
  );
}

/** A new theme spreads from the tile: a circle of its ground grows over the page, the look changes under it, and it fades. */
function useSpread() {
  const { width, height } = useWindowDimensions(); const reduced = useReduced();
  const [from, setFrom] = useState<{ x: number; y: number; ground: string } | null>(null);
  const grown = useSharedValue(0), seen = useSharedValue(1); const then = useRef<() => void>(() => {});
  const r = Math.hypot(width, height);
  const circle = useAnimatedStyle(() => ({ opacity: seen.value, transform: [{ scale: grown.value }] }));
  const gone = () => setFrom(null);
  const covered = () => { then.current(); seen.value = withTiming(0, { duration: 220 }, () => scheduleOnRN(gone)); };
  const spread = (x: number, y: number, ground: string, apply: () => void) => {
    if (reduced) return apply();
    then.current = apply; grown.value = 0; seen.value = 1; setFrom({ x, y, ground });
    grown.value = withTiming(1, { duration: 420 }, () => scheduleOnRN(covered));
  };
  const over = from && <Modal transparent statusBarTranslucent navigationBarTranslucent animationType="none">
    <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: from.x - r, top: from.y - r, width: r * 2, height: r * 2, borderRadius: r, backgroundColor: from.ground }, circle]} />
  </Modal>;
  return { spread, over };
}

export default function Appearance({ s }: { s: Settings }) {
  const { colors, dark } = useLook(); const c = choices(); const { spread, over } = useSpread();
  const t = s.theme; const look = c.orbStyles.find((o) => o.id === s.orbStyle);
  const preview = useRef<ComponentRef<typeof View>>(null);
  return (
    <>
      <Find k="settings_mode">
        <Group title={S.settings_mode}>
          <Chips<Settings['theme']['mode']> value={t.mode} set={(mode) => SettingsBridge.theme({ mode })} options={[['System', S.theme_system, 'mode-system'], ['Light', S.theme_light, 'mode-light'], ['Dark', S.theme_dark, 'mode-dark']]} />
        </Group>
      </Find>
      <Find k="settings_theme">
        <Group title={S.settings_theme}>
          <View testID="theme-grid" collapsable={false} style={{ flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between', gap: space.m, opacity: t.dynamicColor ? 0.4 : 1 }}>
            {c.themes.map((th) => <Tile key={th.id} theme={th} chosen={t.theme === th.id} enabled={!t.dynamicColor}
              pick={(x, y) => { if (th.id !== t.theme) spread(x, y, (dark ? th.dark : th.light).ground, () => SettingsBridge.theme({ theme: th.id })); }} />)}
          </View>
          {t.dynamicColor && <Note id="theme-dynamic-note">{S.settings_theme_dynamic_note}</Note>}
        </Group>
      </Find>
      <Find k="settings_colour">
        <Group title={S.settings_colour}>
          <Find k="settings_dynamic"><Toggle id="settings-dynamic" label={S.settings_dynamic + (s.dynamicAvailable ? '' : ` (${S.settings_needs_12})`)} on={t.dynamicColor} disabled={!s.dynamicAvailable} set={(dynamicColor) => SettingsBridge.theme({ dynamicColor })} /></Find>
          <Find k="settings_amoled"><Toggle id="settings-amoled" label={S.settings_amoled} on={t.amoled} set={(amoled) => SettingsBridge.theme({ amoled })} /></Find>
          <Label>{S.settings_accent}</Label>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
            {c.accents.map((a) => <Swatch key={a.id} id={`accent-${a.id}`} name={a.label} colour={a.seed} on={t.accent === a.id} press={() => SettingsBridge.theme({ accent: a.id })} />)}
          </View>
        </Group>
      </Find>
      <Find k="settings_animation">
        <Group title={S.settings_animation}>
          <View ref={preview} testID="orb-preview" collapsable={false} style={{ alignItems: 'center' }}><NativeOrb style={{ width: 140, height: 140 }} mode="listening" tone={null} look={s.orbStyle} /></View>
          <T kind="label" tone="quiet" style={{ textAlign: 'center' }}>{look?.name}</T>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: space.s }}>
            {c.orbStyles.map((o) => <Press key={o.id} testID={`orb-style-${o.id}`} accessibilityState={{ selected: o.id === s.orbStyle }} onPress={() => SettingsBridge.orbStyle(o.id)}
              style={{ width: 92, gap: space.s, padding: space.s, borderRadius: radius.picture, borderWidth: o.id === s.orbStyle ? 2 : 1, borderColor: o.id === s.orbStyle ? colors.accent : colors.line }}>
              <View pointerEvents="none"><NativeOrb style={{ width: 64, height: 64 }} mode="idle" tone={null} look={o.id} still /></View>
              <T kind="small" numberOfLines={1}>{o.name}</T>
            </Press>)}
          </ScrollView>
          <Label>{S.bubble_colours}</Label>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
            {c.palettes.map((p) => <Swatch key={p.id} id={`orb-palette-${p.id}`} name={p.name} colour={p.color} on={s.values.orbPalette === p.id} press={() => SettingsBridge.set('orbPalette', p.id)} />)}
          </View>
          <Range id="orb-speed" name={fill(S.animation_speed, Math.round(s.orb.speed * 100))} value={s.orb.speed} min={0.5} max={2} step={0.05} end={(v) => SettingsBridge.orb(v, s.orb.glow)} label={(v) => <Label>{fill(S.animation_speed, Math.round(v * 100))}</Label>} />
          <Range id="orb-glow" name={fill(S.animation_glow, Math.round(s.orb.glow * 100))} value={s.orb.glow} min={0} max={2} step={0.05} end={(v) => SettingsBridge.orb(s.orb.speed, v)} label={(v) => <Label>{fill(S.animation_glow, Math.round(v * 100))}</Label>} />
        </Group>
      </Find>
      {over}
    </>
  );
}

function Swatch({ id, name, colour, on, press }: { id: string; name: string; colour: string; on: boolean; press(): void }) {
  const { colors } = useLook();
  return (
    <Press testID={id} accessibilityState={{ selected: on }} onPress={press} style={{ flexDirection: 'row', gap: space.s, paddingHorizontal: space.l, borderRadius: radius.full, borderWidth: 1, borderColor: on ? colors.text : colors.line }}>
      <View style={{ width: 12, height: 12, borderRadius: radius.full, backgroundColor: colour }} />
      <T kind="label" tone={on ? 'text' : 'quiet'}>{name}</T>
    </Press>
  );
}
