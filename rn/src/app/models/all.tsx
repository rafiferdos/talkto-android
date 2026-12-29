import { FlashList } from '@shopify/flash-list';
import { router } from 'expo-router';
import { ArrowLeft, Search, X } from 'lucide-react-native';
import { useEffect, useMemo, useState } from 'react';
import { ScrollView, TextInput, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Models, type Cleanup, type ModelsPage, type Row } from '../../bridge/models';
import { useLook } from '../../design/look';
import { radius, space, type as fonts } from '../../design/tokens';
import { CleanupCard, ModelCard } from '../../models/Card';
import { Details } from '../../models/Details';
import { fmt, useGuard } from '../../models/Download';
import { Meters } from '../../models/Meters';
import { Button, Note } from '../../settings/parts';
import { S } from '../../strings';
import { Chip } from '../../tasks/Views';
import { Ask, Choices } from '../../ui/Ask';
import { Press } from '../../ui/Press';
import { T } from '../../ui/T';

const sections = { best: S.models_section_best, tone: S.models_section_tone, tiny: S.models_section_tiny, small: S.models_section_small, more: S.models_section_more };
type Item = { key: string; kind: 'head' | 'card' | 'cleanup'; section?: keyof typeof sections; count?: number; row?: Row; cleanup?: Cleanup };
const spoken = (r: Row) => [r.english && 'English', r.bangla && 'বাংলা', (r.languageCount ?? 0) > 2 && `${r.languageCount} languages`].filter(Boolean).join(' · ');

/** Every model, in sections; the second tab has the writing models. */
export default function AllModels() {
  const { colors } = useLook(); const insets = useSafeAreaInsets();
  const [page, setPage] = useState<ModelsPage | null>(null);
  const [details, setDetails] = useState<string | null>(null); const [removing, setRemoving] = useState<Row | null>(null); const [switching, setSwitching] = useState(false);
  const [ask, guard] = useGuard(); const languages = useMemo(() => Models.languages(), []);
  useEffect(() => { const s = Models.addListener('page', setPage); return () => s.remove(); }, []);

  const items: Item[] = !page ? [] : page.tab === 1 ? page.cleanup.map((c) => ({ key: c.id, kind: 'cleanup', cleanup: c }))
    : page.sections.flatMap((s): Item[] => [{ key: `head-${s.key}`, kind: 'head', section: s.key, count: s.rows.length }, ...s.rows.map((r): Item => ({ key: `${s.key}-${r.id}`, kind: 'card', row: r }))]);
  const detail = page?.sections.flatMap((s) => s.rows).find((r) => r.id === details);
  const hero = page?.inUse;

  const head = page && (
    <View style={{ gap: space.m, paddingBottom: space.m }}>
      <T kind="display" style={{ paddingHorizontal: space.xl }}>{S.models_all}</T>
      <View testID="models-kind" collapsable={false} style={{ flexDirection: 'row', gap: space.s, paddingHorizontal: space.xl }}>
        {[S.models_tab_speech, S.models_tab_cleanup].map((name, i) => <Chip key={i} id={`models-tab-${i}`} name={name} on={page.tab === i} press={() => Models.tab(i)} />)}
      </View>
      {page.tab === 1 ? <View style={{ paddingHorizontal: space.xl, gap: space.s }}><Note>{S.cleanup_intro}</Note><T kind="small" tone="accent">{S.cleanup_engine_note}</T></View> : <>
        <ScrollView testID="models-languages" horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: space.s, paddingHorizontal: space.xl }}>
          {languages.map((l) => <Chip key={l.key} id={`models-language-${l.key}`} name={l.label} on={page.language === l.key} press={() => Models.language(l.key)} />)}
        </ScrollView>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, marginHorizontal: space.l, paddingHorizontal: space.l, borderRadius: radius.full, backgroundColor: colors.card }}>
          <Search size={18} color={colors.quiet} />
          {/* the field owns its words: fed back from Kotlin while typing, the cursor would jump */}
          <SearchBox />
        </View>
        <View testID="models-inuse" collapsable={false} style={{ gap: space.s, paddingHorizontal: space.xl, paddingVertical: space.l, borderTopWidth: 1, borderBottomWidth: 1, borderColor: colors.line }}>
          <T kind="small" tone="quiet">{S.models_inuse_label}</T>
          {page.auto && <View testID="models-auto-banner" collapsable={false} style={{ gap: space.xs }}>
            <T>{page.auto.choosing ? fmt(S.models_auto_choosing, page.auto.profile === 'speed' ? S.models_auto_speed : S.models_auto_quality, page.auto.choosing) : fmt(S.models_auto_none, page.auto.profile === 'speed' ? S.models_auto_speed : S.models_auto_quality)}</T>
            <Button id="models-auto-own" label={S.models_auto_own} press={() => Models.useOwnChoice()} />
          </View>}
          {!hero ? <T testID="models-inuse-none" tone="quiet">{page.switchTo.length ? S.models_inuse_unchosen : S.models_inuse_none}</T> : <>
            <T testID="models-inuse-name" kind="title">{hero.name}</T>
            <T kind="small" tone="quiet">{spoken(hero)}</T>
            <Meters r={hero} prefix="inuse-" />
            {hero.score !== null && <T testID="inuse-score" kind="small">{hero.score}</T>}
            {page.switchTo.length > 0 && <Button id="models-inuse-switch" label={S.models_switch} press={() => setSwitching(true)} />}
          </>}
        </View>
        {page.hasInstalled && <View style={{ gap: space.xs, paddingHorizontal: space.xl }}>
          <Button id="models-measure" disabled={!!page.measuring} label={page.measuring ? `${fmt(S.models_measuring, page.measuring.name)} (${page.measuring.done}/${page.measuring.total})` : S.models_measure} press={() => Models.measureAll()} />
          <Note>{S.models_measure_note}</Note>
        </View>}
        {page.sections.length === 0 && <T tone="quiet" style={{ paddingHorizontal: space.xl }}>{S.models_no_match}</T>}
      </>}
    </View>
  );

  return (
    <View style={{ flex: 1, paddingTop: insets.top }}>
      <Press testID="models-back" accessibilityLabel={S.navigate_back} onPress={() => router.back()} style={{ alignSelf: 'flex-start', borderRadius: radius.full, margin: space.xs }}><ArrowLeft size={22} color={colors.text} /></Press>
      <FlashList testID="models-list" data={items} keyExtractor={(i) => i.key} getItemType={(i) => i.kind} extraData={page} ListHeaderComponent={head || undefined}
        keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingBottom: insets.bottom + space.huge }}
        renderItem={({ item }) => item.kind === 'head' ? (
          <View testID={`models-section-${item.section}`} accessible style={{ flexDirection: 'row', alignItems: 'baseline', gap: space.m, paddingHorizontal: space.xl, paddingTop: space.l, paddingBottom: space.s }}>
            <T kind="title">{sections[item.section!]}</T><T kind="small" tone="quiet">{item.count}</T>
          </View>
        ) : item.kind === 'card' ? <ModelCard r={item.row!} recommended={item.row!.id === page!.recommendedId} busy={page!.measuring?.id ?? null} guard={guard} details={() => setDetails(item.row!.id)} />
          : <CleanupCard r={item.cleanup!} guard={guard} />} />
      {switching && page && <Choices title={S.models_switch} close={() => setSwitching(false)} choices={page.switchTo.map((o) => ({ id: `models-switch-${o.id}`, name: o.name, run: () => Models.use(o.id) }))} />}
      {detail && <Details r={detail} close={() => setDetails(null)} remove={() => { setRemoving(detail); setDetails(null); }} />}
      {removing && <Ask title={fmt(S.models_remove_q, removing.name)} yes={fmt(S.models_remove, removing.name)} yesId="model-delete-confirm" no={() => setRemoving(null)} done={() => { Models.remove(removing.id); setRemoving(null); }}>
        <T>{S.models_remove_text}</T>
      </Ask>}
      {ask}
    </View>
  );
}

function SearchBox() {
  const { colors } = useLook(); const [query, setQuery] = useState('');
  const type = (q: string) => { setQuery(q); Models.query(q); };
  return <>
    <TextInput testID="models-search" value={query} onChangeText={type} placeholder={S.models_search} placeholderTextColor={colors.quiet} autoCorrect={false} autoCapitalize="none" style={[fonts.body, { flex: 1, color: colors.text, minHeight: 48 }]} />
    {!!query && <Press testID="models-search-clear" accessibilityLabel={S.models_search_clear} onPress={() => type('')} style={{ borderRadius: radius.full }}><X size={18} color={colors.quiet} /></Press>}
  </>;
}
