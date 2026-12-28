// Apart from look.tsx so that jest can test colours without loading Uniwind.
/** `a` with `t` of `b` in it, for "#RRGGBB". */
export function mix(a: string, b: string, t: number) {
  const p = (h: string, i: number) => parseInt(h.slice(i, i + 2), 16);
  return '#' + [1, 3, 5].map((i) => Math.round(p(a, i) * (1 - t) + p(b, i) * t).toString(16).padStart(2, '0')).join('');
}
