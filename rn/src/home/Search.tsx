import { ArrowLeft, Image as Picture, ListChecks, Mic, X } from 'lucide-react-native';
import { useEffect, useRef, useState, type ComponentRef } from 'react';
import { Keyboard, ScrollView, TextInput, View } from 'react-native';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Home, type ChipKind, type Chips, type HomePage } from '../bridge/home';
import { useLook } from '../design/look';
import { go, move, useReduced } from '../design/motion';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { BARS } from '../ui/NoteCard';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

const TONES = ['Angry', 'Annoyed', 'Excitement', 'Happy', 'Laughing', 'Surprised', 'Sad', 'Fearful', 'Disgusted', 'Whispering', 'Shouting', 'Rushed', 'Slow'];

function Chip({ id, label, on, dot, onPress }: { id: string; label: string; on?: boolean; dot?: string; onPress(): void }) {
  const { colors } = useLook();
  return <Press testID={id} accessibilityLabel={label} accessibilityState={{ selected: !!on }} onPress={onPress}
    style={{ flexDirection: 'row', gap: space.s, paddingHorizontal: space.m, borderRadius: radius.full, borderWidth: 1, borderColor: on ? colors.accentSoft : colors.line, backgroundColor: on ? colors.accentSoft : undefined }}>
    {dot != null && <View style={{ width: 10, height: 10, borderRadius: radius.full, backgroundColor: dot }} />}
    <T kind="label" style={on ? { color: colors.onAccentSoft } : undefined}>{label}</T>
  </Press>;
}

/** Before a word is typed: the ways to narrow down, each with how many notes there are. Only what some note has is offered. */
export function SearchStart({ facets, bottom }: { facets: HomePage['facets']; bottom: number }) {
  const { colors, tones } = useLook();
  const kinds = ([['voice', S.search_voice, Mic], ['lists', S.search_lists, ListChecks], ['images', S.search_images, Picture]] as const).filter(([k]) => facets[k] > 0);
  const head = (words: string) => <T kind="label" tone="quiet" style={{ paddingTop: space.xxl, paddingBottom: space.s }}>{words}</T>;
  const wrap = { flexDirection: 'row', flexWrap: 'wrap', gap: space.s } as const;
  return <View testID="search-start" collapsable={false} style={{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, backgroundColor: colors.background }}>
    <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingHorizontal: space.xl, paddingBottom: bottom + space.xl }}>
      {kinds.map(([kind, name, Icon]) => <Press key={kind} testID={`find-${kind}`} accessibilityLabel={name} onPress={() => void Home.chip(kind, null)}
        style={{ flexDirection: 'row', justifyContent: 'flex-start', gap: space.l, padding: space.l, marginBottom: 2, borderRadius: radius.picture, backgroundColor: colors.card }}>
        <Icon size={22} color={colors.text} /><T style={{ flex: 1 }}>{name}</T><T tone="quiet">{String(facets[kind])}</T>
      </Press>)}
      {facets.tones.length > 0 && <>{head(S.search_tones)}<View style={wrap}>{facets.tones.map(([t, n]) => <Chip key={t} id={`find-tone-${t}`} label={`${t}  ${n}`} dot={tones[t]?.bg ?? colors.outline} onPress={() => void Home.chip('tone', t)} />)}</View></>}
      {facets.colours.length > 0 && <>{head(S.search_colours)}<View style={wrap}>{facets.colours.map(([c, n]) => <Chip key={c} id={`find-colour-${c}`} label={`${c}  ${n}`} dot={BARS[c]} onPress={() => void Home.chip('colour', c)} />)}</View></>}
    </ScrollView>
  </View>;
}

/** The filters in use, above what they found. */
export function FilterRow({ chips }: { chips: Chips }) {
  const { colors, tones } = useLook(); const [open, setOpen] = useState<'tone' | 'colour' | null>(null);
  const row = { paddingHorizontal: space.l, paddingBottom: space.s, gap: space.s };
  const kind = (k: ChipKind, label: string) => <Chip id={`chip-${k}`} label={label} on={!!chips[k]} onPress={() => void Home.chip(k, null)} />;
  const pick = (k: 'tone' | 'colour', value: string) => { setOpen(null); void Home.chip(k, chips[k] === value ? null : value); };
  return <View testID="filter-row" collapsable={false}>
    <ScrollView horizontal keyboardShouldPersistTaps="handled" showsHorizontalScrollIndicator={false} contentContainerStyle={row}>
      {kind('lists', S.filter_lists)}{kind('images', S.filter_images)}{kind('voice', S.filter_voice)}
      <Chip id="chip-tone" label={chips.tone ?? S.filter_tone} on={chips.tone != null} dot={chips.tone ? tones[chips.tone]?.bg : undefined} onPress={() => setOpen(open === 'tone' ? null : 'tone')} />
      <Chip id="chip-colour" label={chips.colour ?? S.filter_colour} on={chips.colour != null} dot={chips.colour ? BARS[chips.colour] : undefined} onPress={() => setOpen(open === 'colour' ? null : 'colour')} />
    </ScrollView>
    {open && <ScrollView horizontal keyboardShouldPersistTaps="handled" showsHorizontalScrollIndicator={false} contentContainerStyle={row}>
      {open === 'tone' ? TONES.map((t) => <Chip key={t} id={`tone-${t}`} label={t} on={chips.tone === t} dot={tones[t]?.bg ?? colors.outline} onPress={() => pick('tone', t)} />)
        : Object.keys(BARS).map((c) => <Chip key={c} id={`colour-${c}`} label={c} on={chips.colour === c} dot={BARS[c]} onPress={() => pick('colour', c)} />)}
    </ScrollView>}
  </View>;
}

/** The field stands at the bottom, on the keyboard, where the thumb is. It owns its words: fed back from the view model, the cursor jumps and letters are lost. */
export function SearchField({ start, hint, onClose, onHeight }: { start: string; hint: string; onClose(): void; onHeight(h: number): void }) {
  const { colors } = useLook(); const insets = useSafeAreaInsets(); const reduced = useReduced();
  const [text, setText] = useState(start); const [keyboard, setKeyboard] = useState(() => Keyboard.metrics()?.height ?? 0);
  const field = useRef<ComponentRef<typeof TextInput>>(null);
  const grown = useSharedValue(0); const up = useSharedValue(keyboard);
  useEffect(() => {
    grown.value = go(1, move, reduced);
    if (start) void Home.search(start);   // Android may have closed the app in between
    const a = Keyboard.addListener('keyboardDidShow', (e) => setKeyboard(e.endCoordinates.height)), b = Keyboard.addListener('keyboardDidHide', () => setKeyboard(0));
    return () => { a.remove(); b.remove(); };
  }, []);
  // Android's keyboard height leaves out the navigation bar under it
  const over = keyboard ? keyboard + insets.bottom : 0;
  useEffect(() => { up.value = go(over, move, reduced); }, [over]);
  const say = (next: string) => { setText(next); void Home.search(next); };
  const style = useAnimatedStyle(() => ({ transform: [{ translateY: -up.value }, { scaleX: 0.3 + 0.7 * grown.value }], opacity: grown.value }));
  return <Animated.View onLayout={(e) => onHeight(e.nativeEvent.layout.height + over)} style={[{ position: 'absolute', left: 0, right: 0, bottom: 0, paddingHorizontal: space.m, paddingTop: space.s, paddingBottom: (keyboard ? 0 : insets.bottom) + space.s, backgroundColor: colors.background }, style]}>
    <View style={{ flexDirection: 'row', alignItems: 'center', borderRadius: radius.full, backgroundColor: colors.card }}>
      <Press testID="search-close" accessibilityLabel={S.search_close} style={{ borderRadius: radius.full }} onPress={onClose}><ArrowLeft size={22} color={colors.text} /></Press>
      <TextInput ref={field} testID="search" autoFocus={!start} defaultValue={start} onChangeText={say} placeholder={hint} placeholderTextColor={colors.quiet} returnKeyType="search" style={[fonts.body, { flex: 1, color: colors.text, paddingVertical: space.m }]} />
      {text !== '' && <Press testID="search-clear" accessibilityLabel={S.search_clear} style={{ borderRadius: radius.full }} onPress={() => { field.current?.clear(); say(''); }}><X size={20} color={colors.text} /></Press>}
    </View>
  </Animated.View>;
}
