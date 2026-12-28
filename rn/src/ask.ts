import { PermissionsAndroid, Platform } from 'react-native';
const { RECORD_AUDIO, POST_NOTIFICATIONS } = PermissionsAndroid.PERMISSIONS;
/** Asks for the microphone (and, from Android 13, notifications). The microphone is checked afterwards, not read from the answer: an answer about notifications alone says nothing about it. */
export async function askVoice(): Promise<boolean> {
  const want = [RECORD_AUDIO, ...(Number(Platform.Version) >= 33 ? [POST_NOTIFICATIONS] : [])];
  const missing: typeof want = [];
  for (const p of want) if (!(await PermissionsAndroid.check(p))) missing.push(p);
  if (missing.length) await PermissionsAndroid.requestMultiple(missing);
  return PermissionsAndroid.check(RECORD_AUDIO);
}
