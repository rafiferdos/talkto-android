import { FlashList, type FlashListRef } from '@shopify/flash-list';
import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { Archive, Menu as MenuIcon, Mic, Search, Trash2 } from 'lucide-react-native';
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { AccessibilityInfo, Alert, BackHandler, Keyboard, LayoutAnimation, useWindowDimensions, View, type NativeScrollEvent, type NativeSyntheticEvent } from 'react-native';
import ReanimatedDrawerLayout, { type DrawerLayoutMethods } from 'react-native-gesture-handler/ReanimatedDrawerLayout';
import Animated, { interpolate, useAnimatedStyle, useSharedValue, withDelay, withSpring } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Home, type HomePage, type Row } from '../bridge/home';
import { FilterRow, SearchField, SearchStart } from '../home/Search';
import { useLook } from '../design/look';
import { move, useReduced } from '../design/motion';
import { radius, space } from '../design/tokens';
import { Shell } from '../bridge/shell';
import { open, routes } from '../nav';
import { fmt, P, plural, S } from '../strings';
import { Dock } from '../ui/Dock';
import { Drawer } from '../ui/Drawer';
import { HeroStage } from '../ui/Hero';
import { onReveal } from '../live/arrive';
import { NoteCard } from '../ui/NoteCard';
import { Press } from '../ui/Press';
import { SelectionBar, SelectionMenu, type Menu } from '../ui/SelectionBar';
import { Snack } from '../ui/Snack';
import { lift } from '../ui/VoiceCard';
import { T } from '../ui/T';

type Item = { head: string; key: string } | { row: Row; at: number };
const BAR = 64;
let staggered = false;   // the first rows come in one after another, once per app start

export default function HomeScreen() {
  const { colors } = useLook(); const insets = useSafeAreaInsets(); const { width } = useWindowDimensions(); const reduced = useReduced();
  const [page, setPage] = useState<HomePage | null>(null);
  const list = useRef<FlashListRef<Item>>(null); const ids = useRef(''); const calm = useRef(reduced); calm.current = reduced;
  useEffect(() => {
    const s = Home.addListener('state', (p) => {
      const now = p.sections.flatMap((g) => g.rows.map((r) => r.id)).join();
      if (ids.current && now !== ids.current && !calm.current) { list.current?.prepareForLayoutAnimationRender(); LayoutAnimation.configureNext({ duration: 260, update: { type: 'spring', springDamping: move.damping / (2 * Math.sqrt(move.stiffness)) }, create: { type: 'easeInEaseOut', property: 'opacity' }, delete: { type: 'easeIn', property: 'scaleXY', duration: 160 } }); }
      ids.current = now; setPage(p);
    });
    Home.open();
    return () => s.remove();
  }, []);

  const itemsNow = useRef<Item[]>([]);
  useEffect(() => { onReveal((id) => { const at = itemsNow.current.findIndex((i) => 'row' in i && i.row.id === id); if (at >= 0) void list.current?.scrollToIndex({ index: at, animated: false, viewPosition: 0.3 }); }); return () => onReveal(null); }, []);
  const [opened, setOpened] = useState(false); const params = useLocalSearchParams<{ search?: string }>();
  useEffect(() => { if (params.search) { setOpened(true); router.setParams({ search: undefined }); } }, [params.search]);
  const searching = opened || !!page?.narrowed;   // there is never a filter without the search to show it
  const endSearch = () => { setOpened(false); void Home.endSearch(); Keyboard.dismiss(); };
  const [field, setField] = useState(0);
  const empty = !!page?.loaded && !page.sections.length;
  useEffect(() => { if (empty) void Shell.fullyDrawn(); }, [empty]);   // a list with nothing in it never says it has loaded

  const drawer = useRef<DrawerLayoutMethods>(null); const [drawn, setDrawn] = useState(false);
  const closeDrawer = () => { drawer.current?.closeDrawer(); setDrawn(false); };
  const [menu, setMenu] = useState<Menu>(null);
  const selecting = !!page?.selected.length;
  useEffect(() => { if (!selecting) setMenu(null); }, [selecting]);

  // The toolbar folds away while you read on and comes back the moment you scroll up; never with TalkBack, which scrolls by itself.
  const [folded, setFolded] = useState(false); const last = useRef(0); const spoken = useRef(false); const y = useSharedValue(0);
  useEffect(() => {
    AccessibilityInfo.isScreenReaderEnabled().then((v) => { spoken.current = v; });
    const s = AccessibilityInfo.addEventListener('screenReaderChanged', (v) => { spoken.current = v; if (v) setFolded(false); });
    return () => s.remove();
  }, []);
  const scrolled = (e: NativeSyntheticEvent<NativeScrollEvent>) => {
    const { contentOffset, contentSize, layoutMeasurement } = e.nativeEvent; const now = contentOffset.y, by = now - last.current; y.value = now;
    if (Math.abs(by) < 6) return;
    last.current = now;
    if (by < 0 || now <= 0) setFolded(false); else if (!spoken.current && now < contentSize.height - layoutMeasurement.height) setFolded(true);
  };
  const shown = `${page?.section} ${page?.label}`;
  useEffect(() => { setFolded(false); y.value = 0; last.current = 0; list.current?.scrollToOffset({ offset: 0, animated: false }); }, [shown]);   // another section starts at its top

  // Back: the menu, then a popup, then the selection, then the section. After that the app is left.
  useFocusEffect(useCallback(() => {
    const b = BackHandler.addEventListener('hardwareBackPress', () => {
      if (drawn) closeDrawer(); else if (menu) setMenu(null); else if (selecting) Home.act('none'); else if (searching) endSearch(); else if (page && (page.section !== 'Notes' || page.label)) Home.section('Notes'); else return false;
      return true;
    });
    return () => b.remove();
  }, [drawn, menu, selecting, searching, page?.section, page?.label]));

  const ask = (title: string, text: string, yes: string, run: () => void) => Alert.alert(title, text, [{ text: S.dialog_cancel, style: 'cancel' }, { text: yes, style: 'destructive', onPress: run }], { cancelable: true });
  const forever = (n: number, run: () => void) => ask(plural(P.delete_forever_title, n), plural(P.delete_forever_text, n), S.action_delete_forever, run);
  const deleteOne = useCallback((id: number) => forever(1, () => { Home.select(id); Home.act('forever'); }), []);

  const items = useMemo(() => { let at = 0; return (page?.sections ?? []).flatMap((s): Item[] => [{ head: s.title, key: s.key }, ...s.rows.map((row) => ({ row, at: at++ }))]); }, [page?.sections]);
  itemsNow.current = items;
  const heads = useMemo(() => items.flatMap((i, n) => ('head' in i ? [n] : [])), [items]);
  const chosen = useMemo(() => new Set(page?.selected), [page?.selected]);
  const count = page?.sections.reduce((n, s) => n + s.rows.length, 0) ?? 0;
  useEffect(() => { if (count) { const t = setTimeout(() => { staggered = true; }, 600); return () => clearTimeout(t); } }, [count > 0]);

  const small = useAnimatedStyle(() => ({ opacity: interpolate(y.value, [32, 96], [0, 1], 'clamp') }));
  const [dock, setDock] = useState(0);
  const title = !page ? '' : page.label ?? { Notes: S.drawer_notes, Archive: S.drawer_archive, Trash: S.drawer_trash }[page.section];
  const docked = !!page && page.section === 'Notes' && !selecting && !searching;
  const search = () => setOpened(true);
  const hint = page?.label ? fmt(S.search_hint_in, page.label) : page?.section === 'Archive' ? S.search_hint_archive : page?.section === 'Trash' ? S.search_hint_trash : S.search_hint;
  useEffect(() => { lift.value = docked ? dock : searching ? field : 0; return () => { lift.value = 0; }; }, [docked, dock, searching, field]);   // the recording card stands on the dock

  return (
    <HeroStage>
      <View testID="home" collapsable={false} style={{ flex: 1, backgroundColor: colors.background }}>
        <ReanimatedDrawerLayout ref={drawer} drawerWidth={Math.min(288, width * 0.75)} drawerBackgroundColor={colors.card} overlayColor="rgba(0,0,0,0.5)" edgeWidth={32}
          drawerLockMode={(selecting ? 'locked-closed' : 'unlocked') as never} onDrawerStateChanged={(_, willShow) => setDrawn(willShow)} onDrawerClose={() => setDrawn(false)}
          renderNavigationView={() => (page ? <Drawer page={page} close={closeDrawer} /> : null)}>
          <View style={{ flex: 1, paddingTop: insets.top }}>
            <View style={{ zIndex: 1 }}>
              {page && selecting ? <SelectionBar page={page} menu={menu} setMenu={setMenu} onForever={() => forever(page.selected.length, () => void Home.act('forever'))} /> :
                searching ? null : <View style={{ height: BAR, flexDirection: 'row', alignItems: 'center', paddingHorizontal: space.xs }}>
                  <Press testID="home-menu" accessibilityLabel={S.open_drawer} style={{ borderRadius: radius.full }} onPress={() => { setDrawn(true); drawer.current?.openDrawer(); }}><MenuIcon size={22} color={colors.text} /></Press>
                  <Animated.View style={[{ flex: 1, paddingLeft: space.s }, small]} importantForAccessibility="no-hide-descendants"><T kind="title" numberOfLines={1} style={{ fontSize: 22, lineHeight: 28 }}>{title}</T></Animated.View>
                  <Press testID="home-search" accessibilityLabel={S.home_search} style={{ borderRadius: radius.full }} onPress={search}><Search size={22} color={colors.text} /></Press>
                </View>}
              {page?.narrowed && !selecting && <FilterRow chips={page.chips} />}
            </View>
            {page?.loaded && <View testID="notes-grid" collapsable={false} style={{ flex: 1 }}>
              <FlashList ref={list} onLoad={() => void Shell.fullyDrawn()} data={items} keyExtractor={(i) => ('row' in i ? String(i.row.id) : i.key)} getItemType={(i) => ('row' in i ? 'row' : 'head')} stickyHeaderIndices={heads}
                maintainVisibleContentPosition={{ disabled: true }} onScroll={scrolled} scrollEventThrottle={16} extraData={`${page.selected.join()} ${page.compact}`}
                contentContainerStyle={{ paddingBottom: (docked ? dock : searching ? field : insets.bottom) + space.xl }} keyboardShouldPersistTaps="handled" keyboardDismissMode="on-drag"
                ListHeaderComponent={searching ? <View style={{ paddingHorizontal: space.xxl, paddingVertical: space.s }}>
                  {page.narrowed && <T testID="search-count" tone="quiet">{plural(P.search_found, count)}</T>}
                </View> : <View style={{ paddingHorizontal: space.xxl, paddingBottom: space.s }}>
                  <T kind="display" accessibilityRole="header" numberOfLines={1} adjustsFontSizeToFit>{title}</T>
                  <View style={{ flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', columnGap: space.s }}>
                    {count > 0 && <T tone="quiet">{plural(P.home_notes, count)}</T>}
                    {page.tasksToday > 0 && <Press testID="home-today" style={{ minWidth: 0 }} onPress={() => open(routes.tasks())}><T tone="accent">{plural(P.home_tasks_today, page.tasksToday)}</T></Press>}
                  </View>
                  {page.section === 'Trash' && count > 0 && <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
                    <T kind="small" tone="quiet" style={{ flex: 1 }}>{S.trash_banner}</T>
                    <Press testID="trash-empty" style={{ paddingHorizontal: space.m }} onPress={() => ask(S.empty_trash_title, S.empty_trash_text, S.empty_trash_action, () => void Home.act('emptyTrash'))}><T kind="label" tone="accent">{S.empty_trash_action}</T></Press>
                  </View>}
                </View>}
                renderItem={({ item }) => ('head' in item ?
                  <View style={{ backgroundColor: colors.background, paddingHorizontal: space.xxl, paddingVertical: space.s }}><T kind="label" tone="quiet" accessibilityRole="header">{item.head}</T></View> :
                  <Arrive at={item.at} still={staggered || reduced || item.at >= 8}>
                    <NoteCard row={item.row} section={page.section} selected={chosen.has(item.row.id)} selecting={selecting} compact={page.compact} onDelete={deleteOne} />
                  </Arrive>)} />
              {count === 0 && <Empty page={page} />}
              {searching && !page.narrowed && <SearchStart facets={page.facets} bottom={field} />}
            </View>}
          </View>
          {docked && <Dock folded={folded} today={page.tasksToday} shown={!drawn} onHeight={setDock} onSearch={search}
            onMeetings={() => open(routes.meetings)} onTasks={() => open(routes.tasks())} onNew={() => open(routes.newNote('Text', page.label))} />}
          {searching && !selecting && <SearchField start={page?.search ?? ''} hint={hint} onClose={endSearch} onHeight={setField} />}
          <Snack bottom={docked ? dock : searching ? field : insets.bottom + space.m} />
          {page && selecting && <SelectionMenu page={page} menu={menu} setMenu={setMenu} top={insets.top + BAR - space.xs} />}
        </ReanimatedDrawerLayout>
      </View>
    </HeroStage>
  );
}

/** The first rows of an app start come up one after another. Not Reanimated's `entering`: inside FlashList it left the first card 427 px low for good. */
function Arrive({ at, still, children }: { at: number; still: boolean; children: ReactNode }) {
  const p = useSharedValue(still ? 1 : 0);
  useEffect(() => { p.value = still ? 1 : withDelay(at * 40, withSpring(1, move)); }, []);
  const s = useAnimatedStyle(() => ({ opacity: p.value, transform: [{ translateY: (1 - p.value) * 24 }] }));
  return <Animated.View style={s}>{children}</Animated.View>;
}

function Empty({ page }: { page: HomePage }) {
  const { colors } = useLook();
  const [words, hint, Icon] = page.narrowed ? [S.empty_search, S.empty_search_hint, Search] as const : page.label ? [fmt(S.empty_label, page.label), null, Mic] as const
    : page.section === 'Archive' ? [S.empty_archive, null, Archive] as const
    : page.section === 'Trash' ? [S.empty_trash, S.empty_trash_hint, Trash2] as const : [S.empty_notes, S.empty_notes_hint, Mic] as const;
  return <View pointerEvents="none" style={{ position: 'absolute', top: 0, bottom: 0, left: space.huge, right: space.huge, alignItems: 'center', justifyContent: 'center', gap: space.s }}>
    <Icon size={40} color={colors.outline} />
    <T kind="title" style={{ textAlign: 'center' }}>{words}</T>
    {hint != null && <T tone="quiet" style={{ textAlign: 'center' }}>{hint}</T>}
  </View>;
}
