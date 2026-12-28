import { mix } from '../mix';
import { cardFill } from '../tint';

const look = { dark: true, colors: { card: '#101010' } as never, tones: { Happy: { bg: '#FF0000' }, Sad: { bg: '#0000FF' } } as never };
const happy = mix('#101010', '#FF0000', 0.14), sad = mix('#101010', '#0000FF', 0.14);

test('no tone, no tint', () => { expect(cardFill(null, look)).toEqual({ color: '#101010' }); expect(cardFill([{ tone: null, words: 3 }], look)).toEqual({ color: '#101010' }); });
test('one tone is one colour, plain words or not', () => expect(cardFill([{ tone: null, words: 9 }, { tone: 'Happy', words: 1 }], look)).toEqual({ color: happy }));
test('two tones run across by their words', () => expect(cardFill([{ tone: 'Happy', words: 3 }, { tone: 'Sad', words: 1 }], look).gradient).toBe(`linear-gradient(90deg, ${happy} 0%, ${happy} 33%, ${happy} 67%, ${sad} 100%)`));
