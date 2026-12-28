import { Check } from 'lucide-react-native';
import { Pressable, ScrollView, View } from 'react-native';
import { editor, type Note } from '../bridge/editor';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { BARS } from '../ui/NoteCard';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

const COLOURS = ['Default', ...Object.keys(BARS)];

/** The note's colour or its labels, in a panel over the foot. */
export function Picker({ which, k, note, bottom, close }: { which: 'colour' | 'labels'; k: string; note: Note; bottom: number; close(): void }) {
  const { colors } = useLook();
  return (
    <Pressable onPress={close} style={{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0 }}>
      <Pressable style={{ position: 'absolute', left: space.m, right: space.m, bottom, maxHeight: 320, borderRadius: radius.sheet, backgroundColor: colors.raised, padding: space.m, elevation: 8 }}>
        {which === 'colour' ? <View style={{ flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'center', gap: space.xs }}>
          {COLOURS.map((name) => <Press key={name} testID={`colour-${name}`} accessibilityLabel={name} accessibilityState={{ selected: note.color === name }} onPress={() => { void editor.set(k, 'colour', name); close(); }}>
            <View style={{ width: 36, height: 36, borderRadius: radius.full, borderWidth: 1, borderColor: colors.line, backgroundColor: BARS[name] ?? colors.card, alignItems: 'center', justifyContent: 'center' }}>{note.color === name && <Check size={18} color={BARS[name] ? '#202124' : colors.text} />}</View>
          </Press>)}
        </View> : note.allLabels.length === 0 ? <T tone="quiet" style={{ padding: space.m }}>{S.editor_no_labels}</T> : <ScrollView>
          {note.allLabels.map((l) => <Press key={l} testID={`editor-label-${l}`} accessibilityState={{ selected: note.labels.includes(l) }} onPress={() => void editor.set(k, 'label', l)} style={{ flexDirection: 'row', justifyContent: 'space-between', paddingHorizontal: space.m }}>
            <T>{l}</T>{note.labels.includes(l) && <Check size={18} color={colors.accent} />}
          </Press>)}
        </ScrollView>}
      </Pressable>
    </Pressable>
  );
}
