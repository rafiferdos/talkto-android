import { useFocusEffect, useLocalSearchParams } from 'expo-router';
import { ImageIcon, Mic, Palette as PaletteIcon, Sparkles, Tag, Type, X } from 'lucide-react-native';
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { BackHandler, Image, Keyboard, ScrollView, TextInput, ToastAndroid, View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { askVoice } from '../../ask';
import { editor, forget, lastNote, NoteBody, type Format, type Note, type NoteBodyRef } from '../../bridge/editor';
import { Refine } from '../../bridge/refine';
import { Voice } from '../../bridge/voice';
import { useLook } from '../../design/look';
import { radius, space, type as fonts } from '../../design/tokens';
import { open, routes } from '../../nav';
import { BAR, Head, Menu, type Do } from '../../editor/Head';
import { Checklist } from '../../editor/Checklist';
import { FormatBar, PLAIN } from '../../editor/FormatBar';
import { useOwnText } from '../../editor/own';
import { Picker } from '../../editor/Pickers';
import { HeardAgain, ModelSheet } from '../../editor/ModelSheet';
import { Lens, Player } from '../../editor/Voice';
import { RefineSheet } from '../../refine/RefineSheet';
import { S } from '../../strings';
import { HeroPage, useHeroDrag } from '../../ui/Hero';
import { Press } from '../../ui/Press';
import { T } from '../../ui/T';

/** The page's note in Kotlin. A page that was covered and comes back opens the same note again, not a second new one. */
function useNote(id: number, kind: 'Text' | 'List', label: string): [string | null, Note | null] {
  const [key, setKey] = useState<string | null>(null);
  const [note, setNote] = useState<Note | null>(null);
  const known = useRef(id);
  useEffect(() => {
    let k: string | null = null, gone = false;
    const s = editor.addListener('note', (e) => { if (e.key === k) { known.current = e.note.id; setNote(e.note); } });
    editor.open(known.current, kind, label).then((opened) => {
      if (gone) { void editor.close(opened); return; }
      k = opened; setKey(opened); const first = lastNote(opened); if (first) { known.current = first.id; setNote(first); }
    });
    return () => { gone = true; s.remove(); if (k) { void editor.close(k); forget(k); } };
  }, []);
  return [key, note];
}

function Picture({ uri, remove }: { uri: string; remove(): void }) {
  const { colors } = useLook(); const [ratio, setRatio] = useState(4 / 3); const [width, setWidth] = useState(0);
  return (
    <View onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={{ marginBottom: space.m }}>
      <Image source={{ uri }} onLoad={(e) => setRatio(e.nativeEvent.source.width / e.nativeEvent.source.height)} style={{ width: '100%', height: Math.min(320, width / ratio), borderRadius: radius.picture }} resizeMode="cover" />
      <Press accessibilityLabel={S.editor_remove_image} testID="editor-remove-image" onPress={remove} style={{ position: 'absolute', top: space.xs, right: space.xs }}>
        <View style={{ padding: space.xs, borderRadius: radius.full, backgroundColor: colors.background }}><X size={18} color={colors.text} /></View>
      </Press>
    </View>
  );
}

function Editor({ k, note, close, fresh }: { k: string; note: Note; close(): void; fresh: boolean }) {
  const { colors } = useLook(); const insets = useSafeAreaInsets(); const drag = useHeroDrag();
  const body = useRef<NoteBodyRef>(null);
  const [state, setState] = useState(PLAIN);
  const [hasLens, setHasLens] = useState(false); const [chosen, setChosen] = useState(true);
  const [panel, setPanel] = useState<'menu' | 'colour' | 'labels' | null>(null);
  const [formatting, setFormatting] = useState(false);
  const [sheet, setSheet] = useState<'refine' | 'model' | null>(null);
  const [keyboard, setKeyboard] = useState(0);
  const [head, setHead] = useState(0); const [foot, setFoot] = useState(64);
  const y = useSharedValue(0), titleAt = useSharedValue(48);
  const [title, setTitle] = useOwnText(note.title, (t) => void editor.title(k, t));
  const text = note.kind === 'Text';
  const lens = hasLens && chosen;

  useEffect(() => {
    const a = Keyboard.addListener('keyboardDidShow', (e) => setKeyboard(e.endCoordinates.height)), b = Keyboard.addListener('keyboardDidHide', () => setKeyboard(0));
    // a new note is opened to be written: the cursor is there and the keyboard comes up, once the card has grown
    const t = fresh && text ? setTimeout(() => void body.current?.focusEnd(), 350) : undefined;
    return () => { a.remove(); b.remove(); clearTimeout(t); };
  }, []);
  useFocusEffect(useCallback(() => {
    if (!panel) return;
    const b = BackHandler.addEventListener('hardwareBackPress', () => { setPanel(null); return true; });
    return () => b.remove();
  }, [panel]));

  const on = (what: Do) => {
    if (what === 'back') close();
    else if (what === 'menu') { Keyboard.dismiss(); setPanel('menu'); }
    else if (what === 'copy') void editor.copy(k, lens);
    else if (what === 'trash') void editor.trash(k).then(close);
    else if (what === 'tasks') void makeTasks();
    else void editor.set(k, what);
  };
  const format = (what: Format, value?: string | number | null) => void body.current?.format(what, value == null ? null : String(value));
  const makeTasks = async () => {
    const words = text ? note.body : note.items.map((i) => i.text).join('\n');
    if (await Refine.makeTasks(words)) open(routes.tasks()); else ToastAndroid.show(S.editor_make_tasks_none, ToastAndroid.SHORT);
  };
  const speak = async () => { Keyboard.dismiss(); await editor.flush(k); if (await askVoice()) Voice.start(note.id); };
  const lifted = useAnimatedStyle(() => ({ transform: [{ translateY: -y.value }] }));

  const above: ReactNode = <>
    {note.images.map((i) => <Picture key={i.path} uri={i.uri} remove={() => void editor.set(k, 'removeImage', i.path)} />)}
    {note.recording && <View testID="editor-recording" collapsable={false}><T kind="label" tone="accent" style={{ paddingBottom: space.s }}>{S.editor_recording_into}</T></View>}
    <TextInput testID="editor-title" value={title} onChangeText={setTitle} editable={!note.recording} multiline submitBehavior="blurAndSubmit" returnKeyType="next" onSubmitEditing={() => void body.current?.focusEnd()}
      onLayout={(e) => { titleAt.value = e.nativeEvent.layout.y + e.nativeEvent.layout.height; }} placeholder={S.editor_title_hint} placeholderTextColor={colors.quiet} style={[fonts.noteTitle, { color: colors.text, padding: 0 }]} />
    {note.audio && <View style={{ marginTop: space.m }}><Player path={note.audio} /></View>}
    {note.accent && <T kind="small" tone="quiet" style={{ marginTop: space.xs }}>{`accent · ${note.accent}`}</T>}
    {(note.audio !== null || hasLens) && <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: space.xs }}>
      {note.audio !== null ? <Press testID="editor-model-chip" disabled={note.recording} onPress={() => { Keyboard.dismiss(); setSheet('model'); }}><View style={{ height: 32, justifyContent: 'center', paddingHorizontal: space.m, borderRadius: radius.full, borderWidth: 1, borderColor: colors.line }}><T kind="small" numberOfLines={1}>{note.model?.name || S.editor_model_unknown}</T></View></Press> : <View />}
      {hasLens && <Lens on={lens} toggle={() => setChosen(!chosen)} />}
    </View>}
    {note.labels.length > 0 && <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.m }}>
      {note.labels.map((l) => <Press key={l} testID={`editor-label-chip-${l}`} onPress={() => void editor.set(k, 'label', l)}><T kind="small" tone="quiet">{`#${l}`}</T></Press>)}
    </View>}
  </>;

  const tool = (id: string, label: string, Icon: typeof Mic, press: () => void, active = false, off = false) =>
    <Press testID={id} accessibilityLabel={label} accessibilityState={{ selected: active, disabled: off }} disabled={off} onPress={press} style={{ borderRadius: radius.full, opacity: off ? 0.38 : 1 }}><Icon size={22} color={active ? colors.accent : colors.text} /></Press>;

  return (
    <View testID="note-page" collapsable={false} style={{ flex: 1, paddingTop: insets.top, paddingBottom: insets.bottom + keyboard }}>
      <GestureDetector gesture={drag}><View collapsable={false}><Head note={note} y={y} titleAt={titleAt} on={on} /></View></GestureDetector>
      <View style={{ flex: 1, overflow: 'hidden' }}>
        {text ? <>
          <NoteBody ref={body} style={{ flex: 1 }} html={note.html} body={note.body} rev={note.rev} enrich={note.model?.tones === false ? null : note.enrich} lens={lens} readOnly={note.recording} hint={S.editor_body_hint} clear={head + 8}
            onWords={(e) => void editor.words(k, e.nativeEvent.body, e.nativeEvent.html)} onFormat={(e) => setState(e.nativeEvent)} onScroll={(e) => { y.value = e.nativeEvent.y; }} onHasLens={(e) => setHasLens(e.nativeEvent.on)} />
          {/* over the words and moved with them; where it holds nothing to touch, the finger reaches the words */}
          <Animated.View pointerEvents="box-none" onLayout={(e) => setHead(e.nativeEvent.layout.height)} style={[{ position: 'absolute', left: 0, right: 0, top: 0, paddingHorizontal: space.xl }, lifted]}>{above}</Animated.View>
        </> : <ScrollView keyboardShouldPersistTaps="handled" onScroll={(e) => { y.value = e.nativeEvent.contentOffset.y; }} scrollEventThrottle={16}>
          <View style={{ paddingHorizontal: space.xl }}>{above}</View>
          <Checklist k={k} note={note} />
        </ScrollView>}
      </View>
      <View onLayout={(e) => setFoot(e.nativeEvent.layout.height)}>
        {text && (formatting || state.selected) && !note.recording && <FormatBar state={state} format={format} />}
        <View style={{ flexDirection: 'row', justifyContent: 'space-between', paddingHorizontal: space.m, paddingVertical: space.xs }}>
          {tool('editor-colour', S.action_colour, PaletteIcon, () => { Keyboard.dismiss(); setPanel('colour'); })}
          {text && tool('editor-format', S.fmt_open, Type, () => setFormatting(!formatting), formatting)}
          {note.id !== 0 && tool('editor-voice', S.editor_continue_voice, Mic, () => void speak(), false, note.recording)}
          {tool('editor-refine', S.refine_open, Sparkles, () => { Keyboard.dismiss(); setSheet('refine'); }, false, note.recording)}
          {tool('editor-picture', S.editor_add_image, ImageIcon, () => void editor.addImage(k), false, note.recording)}
          {tool('editor-labels', S.editor_labels, Tag, () => { Keyboard.dismiss(); setPanel('labels'); })}
        </View>
      </View>
      <HeardAgain k={k} note={note} bottom={foot + insets.bottom + space.s} />
      {sheet === 'refine' && <RefineSheet k={k} note={note} close={() => setSheet((s) => (s === 'refine' ? null : s))} hear={() => setSheet('model')} />}
      {sheet === 'model' && note.audio !== null && <ModelSheet k={k} note={note} close={() => setSheet(null)} />}
      {panel === 'menu' && <Menu note={note} top={insets.top + BAR} on={on} close={() => setPanel(null)} />}
      {(panel === 'colour' || panel === 'labels') && <Picker which={panel} k={k} note={note} bottom={foot + insets.bottom} close={() => setPanel(null)} />}
    </View>
  );
}

function Loaded({ close }: { close(): void }) {
  const p = useLocalSearchParams<{ id: string; kind?: string; label?: string }>();
  const id = Number(p.id) || 0;
  const [key, note] = useNote(id, p.kind === 'List' ? 'List' : 'Text', p.label ?? '');
  return key && note ? <Editor k={key} note={note} close={close} fresh={id === 0} /> : null;
}

/** A note grown out of its card. */
export default function NotePage() {
  const { tint } = useLocalSearchParams<{ tint?: string }>(); const { colors } = useLook();
  return <HeroPage color={colors.background}>{(close) => <>
    {/* the tone stays as a soft light behind the title */}
    {tint && tint !== colors.card && <View pointerEvents="none" style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 260, experimental_backgroundImage: `linear-gradient(180deg, ${tint} 0%, ${colors.background} 100%)` }} />}
    <Loaded close={close} />
  </>}</HeroPage>;
}
