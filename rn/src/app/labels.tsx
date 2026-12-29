import { router } from 'expo-router';
import { ArrowLeft, Pencil, Plus, Trash2 } from 'lucide-react-native';
import { useEffect, useRef, useState, type ComponentRef } from 'react';
import { Modal, Pressable, ScrollView, TextInput, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Labels } from '../bridge/refine';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

/** A small question over the page. Back and a tap outside say no. */
function Ask({ title, yes, done, no, children }: { title: string; yes: string; done(): void; no(): void; children: React.ReactNode }) {
  const { colors } = useLook();
  return (
    <Modal transparent statusBarTranslucent navigationBarTranslucent animationType="fade" onRequestClose={no}>
      <Pressable onPress={no} style={{ flex: 1, justifyContent: 'center', padding: space.xxl, backgroundColor: 'rgba(0,0,0,0.5)' }}>
        <Pressable style={{ gap: space.m, padding: space.xxl, borderRadius: radius.sheet, backgroundColor: colors.raised }}>
          <T kind="title">{title}</T>
          {children}
          <View style={{ flexDirection: 'row', justifyContent: 'flex-end', gap: space.s }}>
            <Press testID="dialog-cancel" onPress={no} style={{ paddingHorizontal: space.l }}><T kind="label">{S.dialog_cancel}</T></Press>
            <Press testID="dialog-yes" onPress={done} style={{ paddingHorizontal: space.l }}><T kind="label" tone="accent">{yes}</T></Press>
          </View>
        </Pressable>
      </Pressable>
    </Modal>
  );
}

export default function LabelsPage() {
  const { colors } = useLook(); const insets = useSafeAreaInsets();
  const [labels, setLabels] = useState<string[] | null>(null);
  const [draft, setDraft] = useState(''); const [clash, setClash] = useState(false);
  const [renaming, setRenaming] = useState<{ old: string; name: string } | null>(null);
  const [deleting, setDeleting] = useState<string | null>(null);
  const field = useRef<ComponentRef<typeof TextInput>>(null);
  useEffect(() => { const s = Labels.addListener('labels', (e) => setLabels(e.labels)); return () => s.remove(); }, []);
  const box = [fonts.body, { color: colors.text, borderWidth: 1, borderColor: clash ? colors.danger : colors.line, borderRadius: radius.full, paddingHorizontal: space.l, paddingVertical: space.s }];
  const taken = clash && <T kind="small" tone="danger">{S.labels_exists}</T>;
  const create = async () => { if (await Labels.create(draft)) { setDraft(''); setClash(false); } else setClash(true); };
  const rename = async () => { if (!renaming) return; if (await Labels.rename(renaming.old, renaming.name)) { setRenaming(null); setClash(false); } else setClash(true); };
  const icon = (label: string, id: string, Icon: typeof Plus, press: () => void) =>
    <Press testID={id} accessibilityLabel={label} onPress={press} style={{ borderRadius: radius.full }}><Icon size={22} color={colors.text} /></Press>;
  return (
    <View testID="labels-page" collapsable={false} style={{ flex: 1, paddingTop: insets.top }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, padding: space.xs }}>
        {icon(S.navigate_back, 'labels-back', ArrowLeft, () => router.back())}
        <T kind="title">{S.labels_title}</T>
      </View>
      <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingHorizontal: space.xl, paddingBottom: insets.bottom + space.huge }}>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
          <TextInput ref={field} testID="label-draft" value={renaming ? '' : draft} onChangeText={(t) => { setDraft(t); setClash(false); }} onSubmitEditing={() => void create()} submitBehavior="submit" placeholder={S.labels_create_hint} placeholderTextColor={colors.quiet} style={[box, { flex: 1 }]} />
          {icon(S.labels_create, 'label-create', Plus, () => void create())}
        </View>
        {!renaming && taken}
        {labels?.length === 0 && <T tone="quiet" style={{ paddingVertical: space.xl }}>{S.labels_empty}</T>}
        {labels?.map((name) => <View key={name} testID={`label-${name}`} collapsable={false} style={{ flexDirection: 'row', alignItems: 'center', borderBottomWidth: 1, borderColor: colors.line, minHeight: 56 }}>
          <T style={{ flex: 1 }}><T tone="quiet">#</T>{name}</T>
          {icon(`${S.labels_rename} ${name}`, `label-edit-${name}`, Pencil, () => { setClash(false); setRenaming({ old: name, name }); })}
          {icon(`${S.labels_delete} ${name}`, `label-delete-${name}`, Trash2, () => setDeleting(name))}
        </View>)}
      </ScrollView>
      {renaming && <Ask title={S.labels_rename} yes={S.labels_rename} done={() => void rename()} no={() => { setRenaming(null); setClash(false); }}>
        <TextInput testID="label-rename" autoFocus defaultValue={renaming.name} onChangeText={(t) => { setRenaming({ old: renaming.old, name: t }); setClash(false); }} onSubmitEditing={() => void rename()} style={box} />
        {taken}
      </Ask>}
      {deleting && <Ask title={S.labels_delete} yes={S.labels_delete} done={() => { void Labels.delete(deleting); setDeleting(null); }} no={() => setDeleting(null)}><T>{deleting}</T></Ask>}
    </View>
  );
}
