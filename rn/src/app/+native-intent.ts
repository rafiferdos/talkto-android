/** The launcher activity is exported, so a link from any app reaches the router. No page is opened by a link: the ways in are intents that MainActivity reads. */
export function redirectSystemPath() { return '/'; }
