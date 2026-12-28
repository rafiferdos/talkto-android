import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { Uniwind } from 'uniwind';
import { Shell, type Look } from '../bridge/shell';

/** Theme, accent, black mode, wallpaper colours and tone colours all come from Kotlin (Theme.kt, ToneStyle.kt): the keyboard and the floating orb wear the same. */
const Ctx = createContext<Look | null>(null);
export const useLook = () => useContext(Ctx)!;

/** HeroUI's components read these names. */
function dress({ dark, colors: c }: Look) {
  const theme = dark ? 'dark' : 'light';
  Uniwind.updateCSSVariables(theme, {
    '--background': c.background, '--foreground': c.text, '--muted': c.quiet, '--surface': c.card, '--surface-secondary': c.raised, '--surface-tertiary': c.top, '--overlay': c.raised, '--overlay-foreground': c.text,
    '--default': c.raised, '--default-foreground': c.text, '--accent': c.accent, '--accent-foreground': c.onAccent, '--border': c.line, '--separator': c.line, '--segment': c.top, '--segment-foreground': c.text,
    '--field-background': c.raised, '--field-foreground': c.text, '--field-placeholder': c.quiet, '--danger': c.danger, '--danger-foreground': c.onDanger,
  });
  Uniwind.setTheme(theme);
}
export function LookProvider({ children }: { children: ReactNode }) {
  const [look, setLook] = useState(() => { const l = Shell.look(); dress(l); return l; });
  useEffect(() => { const s = Shell.addListener('look', (l) => { dress(l); setLook(l); }); return () => s.remove(); }, []);
  return <Ctx.Provider value={look}>{children}</Ctx.Provider>;
}
/** `a` with `t` of `b` in it, for "#RRGGBB". */
export function mix(a: string, b: string, t: number) {
  const p = (h: string, i: number) => parseInt(h.slice(i, i + 2), 16);
  return '#' + [1, 3, 5].map((i) => Math.round(p(a, i) * (1 - t) + p(b, i) * t).toString(16).padStart(2, '0')).join('');
}
