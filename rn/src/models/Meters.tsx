import { useWindowDimensions, View } from 'react-native';
import type { Meter, Row } from '../bridge/models';
import { useLook } from '../design/look';
import { radius, space } from '../design/tokens';
import { S } from '../strings';
import { T } from '../ui/T';

function One({ label, meter, id }: { label: string; meter: Meter; id: string }) {
  const { colors } = useLook(); const { fontScale } = useWindowDimensions();
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
      <T kind="small" tone="quiet" style={{ width: 38 * fontScale }}>{label}</T>
      <View style={{ flex: 1, gap: 2 }}>
        <View style={{ height: 4, borderRadius: radius.full, backgroundColor: colors.line }}>{meter.fill !== null && <View style={{ height: 4, width: `${meter.fill * 100}%`, borderRadius: radius.full, backgroundColor: colors.text }} />}</View>
        <T testID={id} kind="small" tone="quiet">{meter.text}</T>
      </View>
    </View>
  );
}

/** Three neutral bars: accuracy, speed, size. An unmeasured one keeps an empty track and says so. `prefix` keeps the hero's ids apart from the card's. */
export function Meters({ r, prefix = '' }: { r: Row; prefix?: string }) {
  return (
    <View style={{ gap: space.xs }}>
      <One label={S.meter_acc} meter={r.accuracy} id={`${prefix}meter-acc-${r.id}`} />
      <One label={S.meter_spd} meter={r.speed} id={`${prefix}meter-spd-${r.id}`} />
      <One label={S.meter_size} meter={r.size} id={`${prefix}meter-size-${r.id}`} />
    </View>
  );
}
