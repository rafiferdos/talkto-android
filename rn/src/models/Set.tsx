import { Check } from 'lucide-react-native';
import { useEffect, useState } from 'react';
import { useWindowDimensions, View } from 'react-native';
import Animated, { cancelAnimation, Easing, useAnimatedProps, useAnimatedStyle, useSharedValue, withRepeat, withTiming } from 'react-native-reanimated';
import Svg, { Path } from 'react-native-svg';
import type { Batch, Job, SetRow } from '../bridge/models';
import { useLook } from '../design/look';
import { useReduced } from '../design/motion';
import { radius, space } from '../design/tokens';
import { Button, Note } from '../settings/parts';
import { S } from '../strings';
import { Press } from '../ui/Press';
import { T } from '../ui/T';
import { fmt, size } from './Download';

export const jobNames: Record<Job, string> = { english: S.models_job_english, bangla: S.models_job_bangla, writing: S.models_job_writing, helper: S.models_job_helper };
const names: Record<string, [string, string]> = {
  everyday: [S.set_everyday, S.set_everyday_for], light: [S.set_light, S.set_light_for], feelings: [S.set_feelings, S.set_feelings_for], many: [S.set_many, S.set_many_for], biggest: [S.set_biggest, S.set_biggest_for],
};

const Line = Animated.createAnimatedComponent(Path);
const wave = 'M0 6 Q 30 0 60 6 T 120 6 T 180 6 T 240 6 T 300 6 T 360 6 T 420 6 T 480 6 T 540 6 T 600 6 V 12 H 0 Z';

/** The card fills like a glass while its set downloads: a slow wave on top, still with reduced motion. */
function Glass({ at, done }: { at: number; done: boolean }) {
  const { colors } = useLook(); const reduced = useReduced();
  const level = useSharedValue(at), shift = useSharedValue(0);
  useEffect(() => { level.value = withTiming(done ? 1 : at, { duration: reduced ? 0 : 300 }); }, [at, done, reduced]);
  useEffect(() => {
    if (reduced || done) { cancelAnimation(shift); shift.value = withTiming(0, { duration: 300 }); return; }
    shift.value = withRepeat(withTiming(-120, { duration: 2600, easing: Easing.linear }), -1);
  }, [reduced, done]);
  const fill = useAnimatedStyle(() => ({ height: `${level.value * 100}%` }));
  const move = useAnimatedStyle(() => ({ transform: [{ translateX: shift.value }] }));
  return (
    <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: 0, right: 0, bottom: 0, opacity: 0.16 }, fill]}>
      <Animated.View style={[{ width: 600, height: 12, marginTop: -11 }, move]}><Svg width={600} height={12}><Path d={wave} fill={colors.accent} /></Svg></Animated.View>
      <View style={{ flex: 1, backgroundColor: colors.accent }} />
    </Animated.View>
  );
}

/** Draws itself once. */
function Tick() {
  const { colors } = useLook(); const reduced = useReduced(); const left = useSharedValue(reduced ? 0 : 24);
  useEffect(() => { left.value = withTiming(0, { duration: reduced ? 0 : 450 }); }, []);
  const props = useAnimatedProps(() => ({ strokeDashoffset: left.value }));
  return <Svg width={22} height={22} viewBox="0 0 24 24"><Line d="M20 6 9 17l-5-5" stroke={colors.accent} strokeWidth={2.5} fill="none" strokeDasharray={24} animatedProps={props} /></Svg>;
}

/** One set: its name and size; opened, also what it is good for, its models and the one button that sets everything. */
export function SetCard({ r, open, batch, onOpen, onUse }: { r: SetRow; open: boolean; batch: Batch | null; onOpen(): void; onUse(): void }) {
  const { colors } = useLook();
  const [name, forWhat] = names[r.id] ?? [r.id, ''];
  const missing = r.parts.filter((p) => !p.installed);
  const big = useWindowDimensions().fontScale > 1.15;   // large text: the job's name stands above, or words break mid-letter
  const filling = !!batch && r.inUse && missing.length > 0;
  const [filled, setFilled] = useState(false);
  useEffect(() => { if (filling) setFilled(true); }, [filling]);
  const done = filled && !filling && missing.length === 0;
  const note = r.inUse && missing.length ? S.set_waiting : r.inUse ? S.models_in_use : r.recommended ? S.set_recommended : null;
  return (
    <View testID={`set-${r.id}`} collapsable={false} style={{ marginHorizontal: space.l, borderRadius: radius.card, backgroundColor: colors.card, overflow: 'hidden' }}>
      {(filling || done) && <Glass at={batch?.at ?? 1} done={done} />}
      <Press testID={`set-open-${r.id}`} accessibilityRole="radio" accessibilityState={{ selected: open, checked: open }} onPress={onOpen}
        style={{ flexDirection: 'row', gap: space.m, minHeight: 64, padding: space.l, justifyContent: 'flex-start' }}>
        <View style={{ width: 20, height: 20, borderRadius: radius.full, borderWidth: 2, borderColor: open ? colors.accent : colors.outline, alignItems: 'center', justifyContent: 'center' }}>{open && <View style={{ width: 10, height: 10, borderRadius: radius.full, backgroundColor: colors.accent }} />}</View>
        <View style={{ flex: 1 }}>
          <T kind="cardTitle">{name}</T>
          {!!note && <T testID={`set-note-${r.id}`} kind="small" tone="accent">{note}</T>}
        </View>
        {filling ? <T kind="title">{Math.floor(batch.at * 100)} %</T> : done ? <Tick /> : <T kind="small" tone="quiet">{missing.length ? size(r.mbLeft) : S.set_here}</T>}
      </Press>
      {open && <View style={{ gap: space.m, paddingHorizontal: space.l, paddingBottom: space.l }}>
        {/* one item of its own, or a screen reader says it before the set's name */}
        <View accessible style={{ gap: space.m }}>
          <T>{forWhat}</T>
          <View style={{ gap: space.xs }}>
            {(['english', 'bangla', 'writing', 'helper'] as Job[]).map((j) => {
              const ps = r.parts.filter((p) => p.job === j);
              return ps.length === 0 ? null : (
                <View key={j} style={{ flexDirection: big ? 'column' : 'row', gap: big ? 0 : space.m }}>
                  <T kind="small" tone="quiet" style={!big && { width: 76 }}>{jobNames[j]}</T>
                  <T kind="small" style={!big && { flex: 1 }}>{ps.map((p) => p.name).join(', ')}</T>
                  {missing.length > 0 && <T kind="small" tone="quiet">{ps.every((p) => p.installed) ? S.set_here : size(ps.filter((p) => !p.installed).reduce((n, p) => n + p.mb, 0))}</T>}
                </View>
              );
            })}
          </View>
        </View>
        {r.noWriter && <Note>{S.set_no_writer}</Note>}
        {!!r.error && <T testID={`set-error-${r.id}`} kind="small" tone="danger">{fmt(S.meeting_download_failed, r.error)}</T>}
        {(!r.inUse || (missing.length > 0 && !batch)) && <Button id={`set-use-${r.id}`} primary label={missing.length ? fmt(S.set_use_download, size(r.mbLeft)) : S.set_use} press={onUse} />}
      </View>}
    </View>
  );
}
