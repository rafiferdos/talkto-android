import { router } from 'expo-router';
import type { Launch } from './bridge/shell';

/** Every place in the app, by the route names of nav/AppNav.kt. A page that is not in React Native yet opens in its old form. */
const ported: Record<string, (rest: string) => string> = {
  home: (rest) => '/' + rest,
  live: () => '/live',
  note: (rest) => `/note/${rest}`,
  labels: () => '/labels',
  tasks: (rest) => '/tasks' + rest,
  settings: (rest) => '/settings' + rest,
  models: (rest) => '/models' + rest,
};
export function open(route: string) {
  const [path = '', query = ''] = route.split('?'); const [name = '', rest = ''] = path.split(/\/(.*)/);
  const page = ported[name];
  // dismissTo only goes back to Home: for a page that is not in the stack it would put it in Home's place
  if (page) router[name === 'home' ? 'dismissTo' : 'navigate'](page(rest + (query ? `?${query}` : '')) as never); else router.push({ pathname: '/old', params: { route } });
}
export const routes = {
  note: (id: number) => `note/${id}`, newNote: (kind: 'Text' | 'List', label: string | null) => `note/0?kind=${kind}&label=${encodeURIComponent(label ?? '')}`,
  tasks: (id = 0) => `tasks?open=${id}`, meeting: (id: number) => (id ? `meeting/${id}` : 'meetings'), settings: (page = '') => `settings?page=${page}`,
  live: 'live', models: 'models', history: 'history', words: 'words', labels: 'labels/edit', meetings: 'meetings', onboarding: 'onboarding',
} as const;
export function launch(l: Launch, recordingForTasks: boolean) {
  switch (l.kind) {
    case 'note': return open(routes.note(l.id));
    case 'task': return open(routes.tasks(l.id));
    case 'meeting': return open(routes.meeting(l.id));
    case 'live': return open(recordingForTasks ? routes.tasks() : routes.live);
    case 'start': return;   // the caller asks for the microphone and starts
  }
}
