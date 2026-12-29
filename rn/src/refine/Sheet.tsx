import { BottomSheet } from 'heroui-native';
import { useEffect, useRef, type ReactNode } from 'react';
import { ScrollView, useWindowDimensions, View } from 'react-native';
import { GestureHandlerRootView } from 'react-native-gesture-handler';
import { space } from '../design/tokens';
import { T } from '../ui/T';

/** A sheet that is up as long as it is drawn. A drag down or Back puts it away and says so. */
export function Sheet({ id, title, close, foot, children }: { id: string; title: string; close(): void; foot?: ReactNode; children: ReactNode }) {
  const ref = useRef<any>(null); const { height } = useWindowDimensions();
  useEffect(() => { void ref.current?.present(); }, []);
  return (
    <BottomSheet ref={ref} detents={['auto']} maxContentHeight={height * 0.85} onDidDismiss={close}>
      <BottomSheet.Content>
        <GestureHandlerRootView style={{ maxHeight: height * 0.8 }}>
          <ScrollView testID={id} nestedScrollEnabled keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingHorizontal: space.xxl, paddingBottom: space.xxl, gap: space.m }}>
            {!!title && <T kind="title">{title}</T>}
            {children}
          </ScrollView>
          {foot}
        </GestureHandlerRootView>
      </BottomSheet.Content>
    </BottomSheet>
  );
}
