import { ALargeSmall, Baseline, Bold, Code, Heading1, Heading2, Heading3, Highlighter, Italic, Link, List, ListOrdered, Redo2, RemoveFormatting, Strikethrough, Underline, Undo2 } from 'lucide-react-native';
import { useState, type ReactNode } from 'react';
import { ScrollView, TextInput, View } from 'react-native';
import { editor, type Format, type FormatState, type Palette } from '../bridge/editor';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

export const PLAIN: FormatState = { selected: false, undo: false, redo: false, bold: false, italic: false, underline: false, strike: false, heading: 0, code: false, bullets: false, numbers: false, link: null, size: null, color: null, highlight: null };
const SIZES = [['s', 13], ['m', 16], ['l', 20], ['xl', 26]] as const;   // M is the default: choosing it clears the size
type Panel = 'size' | 'colour' | 'highlight' | 'link' | null;

export function FormatBar({ state, format }: { state: FormatState; format(what: Format, value?: string | number | null): void }) {
  const { colors } = useLook();
  const [panel, setPanel] = useState<Panel>(null);
  const [palette, setPalette] = useState<Palette | null>(null);
  const [url, setUrl] = useState('');
  const show = (p: Panel) => { if (p === 'colour' || p === 'highlight') setPalette(editor.palette()); if (p === 'link') setUrl(state.link ?? ''); setPanel(panel === p ? null : p); };
  const button = (id: string, label: string, Icon: typeof Bold, active: boolean, press: () => void, off = false) =>
    <Press testID={`format-${id}`} accessibilityLabel={label} accessibilityState={{ selected: active, disabled: off }} disabled={off} onPress={press}
      style={{ borderRadius: radius.full, backgroundColor: active ? colors.accentSoft : undefined, opacity: off ? 0.38 : 1 }}><Icon size={20} color={active ? colors.onAccentSoft : colors.quiet} /></Press>;
  const group = (name: string, children: ReactNode) => <View testID={`format-group-${name}`} collapsable={false} style={{ flexDirection: 'row', alignItems: 'center' }}>{children}</View>;
  const line = <View style={{ width: 1, height: 24, marginHorizontal: space.xs, backgroundColor: colors.line }} />;
  const swatch = (id: string, hex: string, mark: boolean, press: () => void) =>
    <Press key={id} testID={id} accessibilityLabel={id.split('-').pop()} onPress={press}><View style={{ width: 32, height: 32, borderRadius: radius.full, borderWidth: 1, borderColor: colors.line, backgroundColor: mark ? `${hex}66` : hex }} /></Press>;
  const pick = (hex: string | null) => { format(panel as 'colour' | 'highlight', hex); setPanel(null); };
  const box = { marginHorizontal: space.m, borderRadius: radius.field, backgroundColor: colors.raised } as const;
  return (
    <View testID="format-bar" collapsable={false} style={{ gap: space.xs, paddingVertical: space.xs }}>
      {panel === 'size' && <View style={[box, { flexDirection: 'row', justifyContent: 'space-around' }]}>
        {SIZES.map(([name, sp]) => <Press key={name} testID={`format-size-${name}`} accessibilityState={{ selected: name === 'm' ? state.size === null : state.size === sp }} onPress={() => { format('size', name === 'm' ? null : sp); setPanel(null); }} style={{ paddingHorizontal: space.l }}>
          <T kind="label" tone={(name === 'm' ? state.size === null : state.size === sp) ? 'accent' : 'text'}>{`${name.toUpperCase()}  ${sp}`}</T>
        </Press>)}
      </View>}
      {(panel === 'colour' || panel === 'highlight') && palette && <View style={[box, { padding: space.s, alignItems: 'center' }]}>
        {[0, 6].map((from) => <View key={from} style={{ flexDirection: 'row' }}>{palette.colours.slice(from, from + 6).map(([name, hex]) => swatch(`format-swatch-${name}`, hex, panel === 'highlight', () => pick(hex)))}</View>)}
        <View style={{ flexDirection: 'row' }}>{(panel === 'colour' ? palette.text : palette.highlight).map((hex, i) => swatch(`format-recent-${i}`, hex, false, () => pick(hex)))}</View>
        <Press testID="format-swatch-default" onPress={() => pick(null)} style={{ paddingHorizontal: space.l }}><T kind="label">{S.fmt_default}</T></Press>
      </View>}
      {panel === 'link' && <View style={[box, { padding: space.m, gap: space.s }]}>
        <TextInput testID="format-link-url" autoFocus value={url} onChangeText={setUrl} placeholder={S.fmt_link_url} placeholderTextColor={colors.quiet} autoCapitalize="none" autoCorrect={false} keyboardType="url" style={[fonts.body, { color: colors.text, padding: 0 }]} />
        <View style={{ flexDirection: 'row', justifyContent: 'flex-end', gap: space.s }}>
          {state.link !== null ? <Press testID="format-link-remove" style={{ paddingHorizontal: space.l }} onPress={() => { format('link', null); setPanel(null); }}><T kind="label">{S.fmt_link_remove}</T></Press>
            : <Press testID="format-link-cancel" style={{ paddingHorizontal: space.l }} onPress={() => setPanel(null)}><T kind="label">{S.dialog_cancel}</T></Press>}
          <Press testID="format-link-ok" style={{ paddingHorizontal: space.l }} onPress={() => { if (url.trim()) format('link', url); setPanel(null); }}><T kind="label" tone="accent">{S.fmt_link_set}</T></Press>
        </View>
      </View>}
      <View style={{ marginHorizontal: space.m, borderRadius: radius.full, backgroundColor: colors.raised, overflow: 'hidden' }}>
        <ScrollView horizontal keyboardShouldPersistTaps="always" showsHorizontalScrollIndicator={false} contentContainerStyle={{ alignItems: 'center', paddingHorizontal: space.xs }}>
          {group('history', <>{button('undo', S.fmt_undo, Undo2, false, () => format('undo'), !state.undo)}{button('redo', S.fmt_redo, Redo2, false, () => format('redo'), !state.redo)}</>)}{line}
          {group('inline', <>{button('bold', S.fmt_bold, Bold, state.bold, () => format('bold'))}{button('italic', S.fmt_italic, Italic, state.italic, () => format('italic'))}{button('underline', S.fmt_underline, Underline, state.underline, () => format('underline'))}{button('strike', S.fmt_strike, Strikethrough, state.strike, () => format('strike'))}</>)}{line}
          {group('size', button('size', S.fmt_size, ALargeSmall, state.size !== null, () => show('size')))}{line}
          {group('colour', <>{button('colour', S.fmt_colour, Baseline, state.color !== null, () => show('colour'))}{button('highlight', S.fmt_highlight, Highlighter, state.highlight !== null, () => show('highlight'))}</>)}{line}
          {group('block', <>{button('h1', S.fmt_h1, Heading1, state.heading === 1, () => format('heading', 1))}{button('h2', S.fmt_h2, Heading2, state.heading === 2, () => format('heading', 2))}{button('h3', S.fmt_h3, Heading3, state.heading === 3, () => format('heading', 3))}{button('code', S.fmt_code, Code, state.code, () => format('code'))}</>)}{line}
          {group('lists', <>{button('bullets', S.fmt_bullets, List, state.bullets, () => format('bullets'))}{button('numbers', S.fmt_numbers, ListOrdered, state.numbers, () => format('numbers'))}</>)}{line}
          {group('link', <>{button('link', S.fmt_link, Link, state.link !== null, () => show('link'))}{button('clear', S.fmt_clear, RemoveFormatting, false, () => format('clear'))}</>)}
        </ScrollView>
      </View>
    </View>
  );
}
