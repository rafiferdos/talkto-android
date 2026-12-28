import { useEffect, useRef, useState } from 'react';

/** A field owns its text while it is typed in: Kotlin says every value back a moment later, and an old one must not put letters back. */
export function useOwnText(said: string, say: (t: string) => void): [string, (t: string) => void] {
  const [text, setText] = useState(said);
  const sent = useRef<string[]>([]);
  useEffect(() => {
    const echo = sent.current.indexOf(said);
    if (echo >= 0) sent.current.splice(0, echo + 1); else { sent.current = []; setText(said); }
  }, [said]);
  return [text, (t) => { setText(t); sent.current.push(t); say(t); }];
}
