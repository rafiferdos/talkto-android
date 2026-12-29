import { useState, type ReactNode } from 'react';
import { Modal, Pressable, ScrollView, TextInput, View } from 'react-native';
import { useLook } from '../design/look';
import { radius, space, type as fonts } from '../design/tokens';
import { S } from '../strings';
import { Press } from './Press';
import { T } from './T';

/** A small question over the page. Back and a tap outside say no. */
export function Ask({ title, yes, yesId = 'dialog-yes', done, no, children }: { title: string; yes?: string; yesId?: string; done?(): void; no(): void; children: ReactNode }) {
  const { colors } = useLook();
  return (
    <Modal transparent statusBarTranslucent navigationBarTranslucent animationType="fade" onRequestClose={no}>
      <Pressable onPress={no} style={{ flex: 1, justifyContent: 'center', padding: space.xxl, backgroundColor: 'rgba(0,0,0,0.5)' }}>
        <Pressable style={{ maxHeight: '80%', gap: space.m, padding: space.xxl, borderRadius: radius.sheet, backgroundColor: colors.raised }}>
          <T kind="title">{title}</T>
          {children}
          <View style={{ flexDirection: 'row', justifyContent: 'flex-end', gap: space.s }}>
            <Press testID="dialog-cancel" onPress={no} style={{ paddingHorizontal: space.l }}><T kind="label">{S.dialog_cancel}</T></Press>
            {yes && <Press testID={yesId} onPress={done} style={{ paddingHorizontal: space.l }}><T kind="label" tone="accent">{yes}</T></Press>}
          </View>
        </Pressable>
      </Pressable>
    </Modal>
  );
}

export type Choice = { id: string; name: string; run(): void };
/** A few things to pick one of. */
export function Choices({ title, choices, close }: { title: string; choices: Choice[]; close(): void }) {
  return <Ask title={title} no={close}>
    <ScrollView>{choices.map((c) => <Press key={c.id} testID={c.id} onPress={() => { close(); c.run(); }} style={{ alignItems: 'flex-start' }}><T>{c.name}</T></Press>)}</ScrollView>
  </Ask>;
}

/** Asks for a name. */
export function NameAsk({ title, done, no }: { title: string; done(name: string): void; no(): void }) {
  const { colors } = useLook(); const [name, setName] = useState('');
  const ok = () => { if (name.trim()) { done(name.trim()); no(); } };
  return (
    <Modal transparent statusBarTranslucent navigationBarTranslucent animationType="fade" onRequestClose={no}>
      <Pressable onPress={no} style={{ flex: 1, justifyContent: 'center', padding: space.xxl, backgroundColor: 'rgba(0,0,0,0.5)' }}>
        <Pressable style={{ gap: space.m, padding: space.xxl, borderRadius: radius.sheet, backgroundColor: colors.raised }}>
          <T kind="title">{title}</T>
          <TextInput testID="tasks-name-field" autoFocus onChangeText={setName} onSubmitEditing={ok} style={[fonts.body, { color: colors.text, borderWidth: 1, borderColor: colors.line, borderRadius: radius.full, paddingHorizontal: space.l, paddingVertical: space.s }]} />
          <View style={{ flexDirection: 'row', justifyContent: 'flex-end', gap: space.s }}>
            <Press onPress={no} style={{ paddingHorizontal: space.l }}><T kind="label">{S.task_cancel}</T></Press>
            <Press testID="tasks-name-ok" onPress={ok} style={{ paddingHorizontal: space.l }}><T kind="label" tone="accent">{S.task_ok}</T></Press>
          </View>
        </Pressable>
      </Pressable>
    </Modal>
  );
}
