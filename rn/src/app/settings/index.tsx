import { router, useLocalSearchParams } from 'expo-router';
import { ChevronRight, Search, X } from 'lucide-react-native';
import { useState } from 'react';
import { ScrollView, TextInput, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useLook } from '../../design/look';
import { radius, space, type as fonts } from '../../design/tokens';
import { cats, search, type Cat } from '../../settings';
import { BackButton, SettingsPage } from '../../settings/Page';
import { useSettings } from '../../settings/parts';
import { S } from '../../strings';
import { Press } from '../../ui/Press';
import { T } from '../../ui/T';

export default function Settings() {
  const { page, find } = useLocalSearchParams<{ page?: string; find?: string }>();
  // opened on one page (from the drawer, a card, a warning): Back leaves it
  return cats.some((c) => c[0] === page) ? <SettingsPage id={page as Cat} find={find} back={() => router.back()} /> : <List />;
}

function List() {
  const { colors } = useLook(); const insets = useSafeAreaInsets(); const s = useSettings();
  const [query, setQuery] = useState('');
  const open = (id: Cat, find?: string) => router.push({ pathname: '/settings/[page]', params: find ? { page: id, find } : { page: id } });
  const row = (cat: Cat, title: string, line: string | undefined, id: string, press: () => void) => {
    const Icon = cats.find((c) => c[0] === cat)![2];
    return (
      <Press key={id} testID={id} onPress={press} style={{ flexDirection: 'row', gap: space.l, minHeight: 68, paddingVertical: space.s, paddingHorizontal: space.xl, borderBottomWidth: 1, borderColor: colors.line }}>
        <Icon size={22} color={colors.quiet} />
        <View style={{ flex: 1 }}><T kind="cardTitle">{title}</T>{line !== undefined && <T kind="small" tone="quiet" numberOfLines={1}>{line}</T>}</View>
        <ChevronRight size={20} color={colors.quiet} />
      </Press>
    );
  };
  const hits = query.trim() ? search(query) : null;
  return (
    <View style={{ flex: 1, paddingTop: insets.top }}>
      <BackButton back={() => router.back()} />
      <ScrollView testID="settings-list" keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingBottom: insets.bottom + space.huge }}>
        <T kind="display" style={{ paddingHorizontal: space.xl }}>{S.settings_title}</T>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, margin: space.l, paddingHorizontal: space.l, borderRadius: radius.full, backgroundColor: colors.card }}>
          <Search size={18} color={colors.quiet} />
          <TextInput testID="settings-search" value={query} onChangeText={setQuery} placeholder={S.settings_search_hint} placeholderTextColor={colors.quiet} style={[fonts.body, { flex: 1, color: colors.text, minHeight: 48 }]} />
          {!!query && <Press testID="settings-search-clear" accessibilityLabel={S.search_clear} onPress={() => setQuery('')} style={{ borderRadius: radius.full }}><X size={18} color={colors.quiet} /></Press>}
        </View>
        {hits ? hits.map((h, i) => row(h.cat, h.name, undefined, `settings-result-${i}`, () => open(h.cat, h.key)))
          : cats.map(([id, title]) => row(id, title, s?.summaries[id] ?? ' ', `settings-cat-${id}`, () => open(id)))}
        {hits?.length === 0 && <T testID="settings-empty" tone="quiet" style={{ padding: space.xl }}>{S.settings_search_none}</T>}
      </ScrollView>
    </View>
  );
}
