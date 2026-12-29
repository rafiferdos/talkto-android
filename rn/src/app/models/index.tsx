import { router } from 'expo-router';
import { ArrowLeft, ChevronRight } from 'lucide-react-native';
import { useEffect, useRef, useState, type ComponentRef } from 'react';
import { ScrollView, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Models, type Batch, type Front, type Job } from '../../bridge/models';
import { useLook } from '../../design/look';
import { radius, space } from '../../design/tokens';
import { DownloadLine, fmt, size, useGuard } from '../../models/Download';
import { JobSheet } from '../../models/Job';
import { jobNames, SetCard } from '../../models/Set';
import { Button } from '../../settings/parts';
import { S } from '../../strings';
import { Press } from '../../ui/Press';
import { T } from '../../ui/T';

/** Whole sets first, then the three choices one by one, and the long list behind a button. */
export default function ModelsFront() {
  const { colors } = useLook(); const insets = useSafeAreaInsets();
  const [front, setFront] = useState<Front | null>(null); const [batch, setBatch] = useState<Batch | null>(null);
  const [open, setOpen] = useState<string | null>(null); const [job, setJob] = useState<Job | null>(null);
  const [ask, guard] = useGuard(); const scroll = useRef<ComponentRef<typeof ScrollView>>(null);
  useEffect(() => {
    Models.open();
    const a = Models.addListener('front', setFront), b = Models.addListener('batch', (e) => setBatch(e.batch));
    return () => { a.remove(); b.remove(); };
  }, []);
  // the bar comes in at the top, above what is on screen: go there when a download begins
  useEffect(() => { if (batch) scroll.current?.scrollTo({ y: 0 }); }, [!!batch]);
  const shown = open ?? front?.sets.find((s) => s.inUse)?.id ?? front?.sets.find((s) => s.recommended)?.id;
  const sheet = front?.jobs.find((j) => j.job === job);
  return (
    <View style={{ flex: 1, paddingTop: insets.top }}>
      <Press testID="models-back" accessibilityLabel={S.navigate_back} onPress={() => router.back()} style={{ alignSelf: 'flex-start', borderRadius: radius.full, margin: space.xs }}><ArrowLeft size={22} color={colors.text} /></Press>
      <ScrollView ref={scroll} testID="models-front" contentContainerStyle={{ gap: space.m, paddingBottom: insets.bottom + space.huge }}>
        <T kind="display" style={{ paddingHorizontal: space.xl }}>{S.models_title}</T>
        {batch && <DownloadLine b={batch} />}
        <T tone="quiet" style={{ paddingHorizontal: space.xl }}>{S.set_intro}</T>
        {front && <>
          {front.sets.map((r) => <SetCard key={r.id} r={r} open={shown === r.id} batch={batch} onOpen={() => setOpen(r.id)} onUse={() => guard(r.mbLeft, () => Models.useSet(r.id))} />)}
          <T kind="title" style={{ paddingHorizontal: space.xl, paddingTop: space.l }}>{S.models_each}</T>
          {front.jobs.map((j) => (
            <Press key={j.job} testID={`job-${j.job}`} onPress={() => setJob(j.job)} style={{ flexDirection: 'row', gap: space.m, minHeight: 60, paddingHorizontal: space.xl, borderBottomWidth: 1, borderColor: colors.line, justifyContent: 'flex-start' }}>
              <View style={{ flex: 1 }}>
                <T kind="label" tone="quiet">{jobNames[j.job]}</T>
                <T testID={`job-name-${j.job}`} kind="cardTitle">{j.now?.name ?? (j.job === 'writing' ? S.job_auto : S.job_none)}</T>
                {j.now && !j.now.installed && <T kind="small" tone="quiet">{S.job_not_here}</T>}
              </View>
              <ChevronRight size={20} color={colors.quiet} />
            </Press>
          ))}
          {!!front.autoNote && <T testID="models-auto-note" kind="small" tone="quiet" style={{ paddingHorizontal: space.xl }}>{fmt(S.job_auto_note, front.autoNote)}</T>}
          <View testID="models-helpers" accessible style={{ paddingHorizontal: space.xl, gap: space.xs }}>
            <T kind="label" tone="quiet">{S.helpers_title}</T>
            <T kind="small" tone="quiet">{fmt(S.helpers_text, front.helpers[0]!.name, size(front.helpers[0]!.mb), front.helpers[1]!.name, size(front.helpers[1]!.mb))}</T>
          </View>
          <View style={{ paddingHorizontal: space.xl }}><Button id="models-all" label={S.models_all} press={() => router.push('/models/all')} /></View>
        </>}
      </ScrollView>
      {sheet && <JobSheet j={sheet} close={() => setJob(null)} pick={(p) => { setJob(null); guard(p.installed ? 0 : p.mb, () => Models.usePart(sheet.job, p.id)); }} />}
      {ask}
    </View>
  );
}
