/** The colours a person can give a project or label (the same as the old page's); "grey" is the line colour of the theme. */
const fixed: Record<string, string> = { red: '#D4534F', orange: '#D9822B', yellow: '#C9A227', green: '#3F9B4F', teal: '#1FA58A', blue: '#3B82D9', purple: '#7B61FF', pink: '#D65A93' };
export const COLORS = ['grey', ...Object.keys(fixed)];
export const dot = (name: string, grey: string) => fixed[name] ?? grey;
