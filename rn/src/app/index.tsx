// The spike: speech through a React Native window. Replaced by Home.
import { useEffect, useMemo, useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { Canvas, Fill, Shader, Skia } from 'react-native-skia';
import { Voice, type Live, type VoiceState } from '../bridge/voice';
import { rest, uniforms } from '../orb/dynamics';
import { useLook } from '../design/look';
import { open, routes } from '../nav';
import { T } from '../ui/T';

// every page, until Home has its own ways to them
const places = { 'new-text': routes.newNote('Text', null), 'go-list': routes.newNote('List', null), 'go-settings': routes.settings(), 'go-notetaker': routes.settings('notetaker'), 'go-models': routes.models, 'go-tasks': routes.tasks(), 'go-note': routes.note(1), 'go-history': routes.history, 'go-words': routes.words, 'go-labels': routes.labels, 'go-meetings': routes.meetings, 'go-onboarding': routes.onboarding };

export default function Index() {
  const { colors } = useLook();
  const [state, setState] = useState<VoiceState>({ kind: 'idle' });
  const [live, setLive] = useState<Live | null>(null);
  useEffect(() => { const a = Voice.addListener('state', setState), b = Voice.addListener('live', setLive); return () => { a.remove(); b.remove(); }; }, []);
  const effect = useMemo(() => Skia.RuntimeEffect.Make(Voice.orbShader('pearl')!)!, []);
  return <View testID="home" style={{ flex: 1, padding: 24, paddingTop: 64, gap: 16, backgroundColor: colors.background }}>
    <T kind="title" testID="title">Notes</T><T tone="quiet">{colors.background}</T>
    <Text testID="state" style={{ color: '#fff' }}>{JSON.stringify(state)}</Text>
    <Canvas style={{ width: 220, height: 220 }}><Fill><Shader source={effect} uniforms={uniforms(rest(), 220, [[1, 0.4, 0.8], [0.4, 0.6, 1], [0.4, 1, 0.8]], 1)} /></Fill></Canvas>
    <Text style={{ color: '#fff', fontSize: 18, lineHeight: 28 }}>আজকে ক্ষমতা, বিজ্ঞান, শ্রীমঙ্গল</Text>
    <Pressable testID="mic" onPress={() => (state.kind === 'recording' ? Voice.stop() : Voice.start(null))} style={{ padding: 20, borderRadius: 99, backgroundColor: '#333' }}><Text style={{ color: '#fff' }}>{state.kind === 'recording' ? 'Stop' : 'Record'}</Text></Pressable>
    <Text testID="live" style={{ color: '#fff', fontSize: 20, lineHeight: 32 }}>{[live?.text, live?.partial].filter(Boolean).join(' ')}</Text>
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>{Object.entries(places).map(([id, route]) => <Pressable key={id} testID={id} onPress={() => open(route)} style={{ padding: 12, borderRadius: 99, backgroundColor: '#333' }}><Text style={{ color: '#fff' }}>{id}</Text></Pressable>)}</View>
  </View>;
}
