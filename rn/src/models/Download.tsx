import { X } from 'lucide-react-native';
import { useState, type ReactElement } from 'react';
import { View } from 'react-native';
import { Models, type Batch } from '../bridge/models';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { Ask } from '../ui/Ask';
import { Press } from '../ui/Press';
import { T } from '../ui/T';

/** `strings.xml` keeps its `%1$s`. */
export const fmt = (text: string, ...args: (string | number)[]) => text.replace(/%(\d)\$[sd]/g, (_, n) => String(args[Number(n) - 1])).replace(/%%/g, '%');
export const size = (mb: number) => (mb >= 1000 ? `${(mb / 1024).toFixed(1)} GB` : `${mb} MB`);

/** Runs a download at once on Wi-Fi; on mobile data it first says how much it is and asks. */
export function useGuard(): [ReactElement | null, (mb: number, go: () => void) => void] {
  const [asking, setAsking] = useState<{ mb: number; go(): void } | null>(null);
  const ask = asking && <Ask title={S.download_mobile_title} yes={S.download_mobile_ok} yesId="download-mobile-ok" no={() => setAsking(null)} done={() => { setAsking(null); asking.go(); }}>
    <T>{fmt(S.download_mobile_text, size(asking.mb))}</T>
  </Ask>;
  return [ask, (mb, go) => (mb > 0 && Models.metered() ? setAsking({ mb, go }) : go())];
}

export function Bar({ id, at }: { id?: string; at: number }) {
  const { colors } = useLook();
  return (
    <View testID={id} collapsable={false} style={{ height: 4, borderRadius: radius.full, backgroundColor: colors.line }}>
      <View style={{ height: 4, width: `${Math.max(0, Math.min(1, at)) * 100}%`, borderRadius: radius.full, backgroundColor: colors.accent }} />
    </View>
  );
}

/** The one bar for everything that is being downloaded. */
export function DownloadLine({ b }: { b: Batch }) {
  const { colors } = useLook();
  return (
    <View testID="models-downloading" collapsable={false} style={{ gap: space.xs, paddingHorizontal: space.xl }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
        <T style={{ flex: 1 }}>{fmt(S.download_of, b.name, b.index, b.count)}</T>
        <T kind="small" tone="quiet">{Math.floor(b.at * 100)} %</T>
        <Press testID="models-cancel-all" accessibilityLabel={S.models_cancel} onPress={() => Models.cancelAll()} style={{ borderRadius: radius.full }}><X size={20} color={colors.text} /></Press>
      </View>
      <Bar at={b.at} />
      <T kind="small" tone="quiet">{S.download_leave}</T>
    </View>
  );
}
