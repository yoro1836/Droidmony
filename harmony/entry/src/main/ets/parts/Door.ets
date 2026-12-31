import { fileIo as fs, picker } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { fileUri } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';

export interface Hello { container: string; droidmony: string; system: string; model: string; free: number; android: string }
export interface Entry { name: string; path: string; folder: boolean; size: number; time: number; link: string; changed: boolean; mode: number }
export interface Listing { path: string; files: Entry[] }
export interface About extends Entry { shared: boolean; kind: string }
export interface Step { at: number; of: number; name: string; error: string; done: boolean; result: Object }
export interface Sizes { bytes: number; files: number; folders: number }
export interface Hashes { md5: string; sha: string }
export interface Bytes { hex: string }
export interface Table { name: string; count: number }
export interface Tables { tables: Table[] }
export interface Lines { columns: string[]; rows: string[][] }
export interface Home { kind: string; path: string }
export interface Homes { version: string; folders: Home[] }
export interface Made { path: string }
export interface Content { size: number; text: boolean; mode: number; changed: boolean }
export interface App { bundle: string; name: string; icon: string; system: boolean }
export interface Pack { name: string; size: number; bundle: string; signed: boolean; permissions: string[]; error: string }
export interface Way { step: number; whole: number; detail: string; error: string; done: boolean }
export interface Apps { apps: App[] }
export interface Packs { packages: Pack[] }
export interface Changes { files: string[] }
export interface Started { job: number }
export interface Said { text: string }
interface Plain { ok: boolean; error?: string }
/** What can be asked; the answers are described in Inside.kt of Droidmony's Android app. */
export interface Question { do: string; path?: string; to?: string; from?: string | number; as?: string; mode?: number; files?: string[]; grant?: boolean; job?: number; bundle?: string; what?: string; clash?: string; word?: string; count?: number; name?: string }

/** The way to Droidmony on Android: a question is a file in ask/, the answer one of the same name in answer/. */
export class Door {
  private static n: number = Date.now();
  private static home: string = '';
  static context: common.UIAbilityContext;

  static open(c: common.UIAbilityContext): void {
    Door.context = c; Door.home = c.getApplicationContext().filesDir + '/door';
    for (const d of ['', '/answer', '/data', '/ask']) { if (!fs.accessSync(Door.home + d)) { fs.mkdirSync(Door.home + d); } }
    for (const d of ['/ask', '/answer']) { for (const f of fs.listFileSync(Door.home + d)) { fs.unlinkSync(`${Door.home}${d}/${f}`); } }
    for (const f of fs.listFileSync(Door.home + '/data')) { if (!f.startsWith('icon-')) { fs.unlinkSync(`${Door.home}/data/${f}`); } }
  }
  static data(name: string): string { return `${Door.home}/data/${name}`; }
  static uri(name: string): string { return fileUri.getUriFromPath(Door.data(name)); }
  static fresh(end: string): string { return `${++Door.n}${end}`; }

  static async ask<T>(q: Question, seconds: number = 30): Promise<T> {
    const n = `${++Door.n}`; const a = `${Door.home}/answer/${n}`; const t = `${Door.home}/ask/${n}`;
    const f = fs.openSync(t + '.new', fs.OpenMode.CREATE | fs.OpenMode.TRUNC | fs.OpenMode.WRITE_ONLY); fs.writeSync(f.fd, JSON.stringify(q)); fs.closeSync(f); fs.renameSync(t + '.new', t);
    const until = Date.now() + seconds * 1000; let wait = 8;
    while (!fs.accessSync(a)) {
      if (Date.now() > until) { if (fs.accessSync(t)) { fs.unlinkSync(t); } throw new Error(''); }
      await new Promise<void>((ok) => { setTimeout(ok, wait); }); wait = Math.min(120, wait * 1.4);
    }
    const s = fs.readTextSync(a); fs.unlinkSync(a);
    const p = JSON.parse(s) as Plain; if (!p.ok) { throw new Error(p.error); }
    return JSON.parse(s) as T;
  }

  /** Work that takes its time; `tell` hears how far it is and gives false to stop it. */
  static async task<T>(q: Question, tell?: (s: Step) => boolean): Promise<T> {
    q.do = 'task'; const j = (await Door.ask<Started>(q)).job; let wait = 40;
    while (true) {
      await new Promise<void>((ok) => { setTimeout(ok, wait); }); wait = Math.min(300, wait * 1.5); const s = await Door.ask<Step>({ do: 'way', job: j });
      if (s.done) { if (s.error) { throw new Error(s.error); } return s.result as T; }
      if (tell && !tell(s)) { await Door.ask<Object>({ do: 'stop', job: j }); }
    }
  }

  /** Lets the user choose files and brings them into data/. The names there; empty: none chosen. */
  static async choose(most: number, ends?: string[]): Promise<string[]> {
    const o = new picker.DocumentSelectOptions(); o.maxSelectNumber = most; if (ends) { o.fileSuffixFilters = ends; }
    const got: string[] = [];
    for (const u of await new picker.DocumentViewPicker(Door.context).select(o)) {
      const n = `${Door.fresh('')}-${new fileUri.FileUri(u).name.replace(/[\/\\]/g, '_')}`; const from = await fs.open(u, fs.OpenMode.READ_ONLY);
      try { await fs.copyFile(from.fd, Door.data(n)); } finally { fs.closeSync(from); } got.push(n);
    }
    return got;
  }
  static shown(n: string): string { return n.substring(n.indexOf('-') + 1); }
  /** Offers to keep a file of data/ somewhere. False: the user went back. */
  static async keep(n: string, as: string): Promise<boolean> {
    const o = new picker.DocumentSaveOptions(); o.newFileNames = [as]; const u = await new picker.DocumentViewPicker(Door.context).save(o); if (u.length === 0) { return false; }
    const to = await fs.open(u[0], fs.OpenMode.WRITE_ONLY | fs.OpenMode.TRUNC); try { await fs.copyFile(Door.data(n), to.fd); } finally { fs.closeSync(to); }
    return true;
  }
  static drop(n: string): void { if (n && fs.accessSync(Door.data(n))) { fs.unlinkSync(Door.data(n)); } }
  static text(n: string): string { const f = fs.openSync(Door.data(n), fs.OpenMode.READ_ONLY); try { const b = new ArrayBuffer(fs.statSync(f.fd).size); fs.readSync(f.fd, b); return util.TextDecoder.create('utf-8', { ignoreBOM: true }).decodeToString(new Uint8Array(b)); } finally { fs.closeSync(f); } }
  static put(text: string): string { const n = Door.fresh('-text'); const f = fs.openSync(Door.data(n), fs.OpenMode.CREATE | fs.OpenMode.TRUNC | fs.OpenMode.WRITE_ONLY); fs.writeSync(f.fd, text); fs.closeSync(f); return n; }
}
export function size(n: number): string { const u = ['B', 'KB', 'MB', 'GB', 'TB']; let i = 0; while (n >= 1000 && i < 4) { n /= 1000; i++; } return `${i > 0 && n < 100 ? n.toFixed(1) : Math.round(n)} ${u[i]}`; }
export function why(e: Error): ResourceStr {
  switch (e.message) { case '': return $r('app.string.no_door'); case 'missing': return $r('app.string.e_missing'); case 'itself': return $r('app.string.e_itself'); case 'secret': return $r('app.string.e_secret'); case 'archive': return $r('app.string.e_archive'); case 'table': return $r('app.string.e_table'); case 'stopped': return $r('app.string.e_stopped'); case 'not readable': return $r('app.string.e_read'); case 'name': return $r('app.string.e_name'); default: return e.message; }
}
