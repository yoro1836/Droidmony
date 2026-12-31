import { App, Entry } from './Door';

export function above(p: string): string { const i = p.lastIndexOf('/'); return i < 0 ? '' : p.substring(0, i); }
export function leaf(p: string): string { return p.substring(p.lastIndexOf('/') + 1); }
export function join(d: string, n: string): string { return d ? `${d}/${n}` : n; }
export function end(n: string): string { const i = n.lastIndexOf('.'); return i > 0 ? n.substring(i + 1).toLowerCase() : ''; }
export function octal(m: number): string { return m.toString(8).padStart(4, '0'); }
export function rights(m: number): string { let s = ''; for (let i = 8; i >= 0; i--) { s += (m >> i) & 1 ? 'rwx'.charAt((8 - i) % 3) : '-'; } return s; }
export function day(t: number): string { const d = new Date(t); const two = (n: number): string => n.toString().padStart(2, '0'); return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())} ${two(d.getHours())}:${two(d.getMinutes())}`; }
export const PACKAGES: string[] = ['hap', 'hsp', 'app'];

/** How a file looks in the list. */
export interface Look { symbol: Resource; color: Resource }
export function look(f: Entry): Look {
  if (f.folder) { return { symbol: $r('sys.symbol.folder_fill'), color: $r('app.color.k_folder') }; }
  switch (end(f.name)) {
    case 'png': case 'jpg': case 'jpeg': case 'gif': case 'webp': case 'heic': case 'heif': case 'avif': case 'bmp': case 'svg': return { symbol: $r('sys.symbol.picture_fill'), color: $r('app.color.k_image') };
    case 'mp4': case 'mkv': case 'mov': case 'webm': case 'ts': case '3gp': return { symbol: $r('sys.symbol.video'), color: $r('app.color.k_media') };
    case 'mp3': case 'ogg': case 'wav': case 'flac': case 'm4a': case 'aac': return { symbol: $r('sys.symbol.music'), color: $r('app.color.k_media') };
    case 'hap': case 'hsp': case 'app': return { symbol: $r('sys.symbol.cube_and_arrow_down'), color: $r('app.color.k_pack') };
    case 'zip': case 'tar': case 'gz': case 'tgz': case 'jar': case 'apk': case '7z': case 'rar': return { symbol: $r('sys.symbol.doc_zipper'), color: $r('app.color.k_pack') };
    case 'db': case 'sqlite': case 'sqlite3': return { symbol: $r('sys.symbol.archivebox'), color: $r('app.color.k_table') };
    case 'so': case 'abc': case 'an': case 'bin': case 'img': return { symbol: $r('sys.symbol.code'), color: $r('app.color.k_code') };
    case 'json': case 'json5': case 'xml': case 'cfg': case 'conf': case 'para': case 'txt': case 'log': case 'ini': case 'sh': case 'js': case 'html': case 'css': case 'md': case 'yml': case 'rc': case 'csv': return { symbol: $r('sys.symbol.doc_text_fill'), color: $r('app.color.k_text') };
    default: return { symbol: $r('sys.symbol.doc'), color: $r('app.color.k_text') };
  }
}
/** The installed apps by name, so that the folder of one can show whose it is. */
export class Known { static apps: Map<string, App> = new Map(); static keep(l: App[]): void { Known.apps = new Map(l.map((a: App): [string, App] => [a.bundle, a])); } static of(n: string): App | undefined { return Known.apps.get(n); } }
/** What was copied or cut and waits to be put somewhere. */
export class Clip { files: string[] = []; cut: boolean = false; constructor(files: string[], cut: boolean) { this.files = files; this.cut = cut; } }
/** The entries for a list that makes only the lines that are seen. A new one for each change. */
export class Rows<T> implements IDataSource {
  private all: T[]; constructor(all: T[]) { this.all = all; }
  totalCount(): number { return this.all.length; } getData(i: number): T { return this.all[i]; } registerDataChangeListener(_: DataChangeListener): void { } unregisterDataChangeListener(_: DataChangeListener): void { }
}
/** Folders worth a direct way. */
export interface Place { symbol: Resource; color: Resource; name: Resource; path: string }
export const PLACES: Place[] = [
  { symbol: $r('sys.symbol.externaldrive'), color: $r('app.color.k_text'), name: $r('app.string.root'), path: '' }, { symbol: $r('sys.symbol.house'), color: $r('app.color.k_folder'), name: $r('app.string.p_docs'), path: 'data/service/el2/100/hmdfs/account/files' },
  { symbol: $r('sys.symbol.square_grid_2x2'), color: $r('app.color.k_folder'), name: $r('app.string.p_data'), path: 'data/app/el2/100/base' }, { symbol: $r('sys.symbol.cube_and_arrow_down'), color: $r('app.color.k_pack'), name: $r('app.string.p_packages'), path: 'data/app/el1/bundle/public' },
  { symbol: $r('sys.symbol.gearshape'), color: $r('app.color.k_text'), name: $r('app.string.p_system'), path: 'system' }, { symbol: $r('sys.symbol.gearshape'), color: $r('app.color.k_text'), name: $r('app.string.p_config'), path: 'system/etc' }, { symbol: $r('sys.symbol.gearshape'), color: $r('app.color.k_text'), name: $r('app.string.p_vendor'), path: 'vendor' },
  { symbol: $r('sys.symbol.textformat'), color: $r('app.color.k_image'), name: $r('app.string.p_fonts'), path: 'system/fonts' }, { symbol: $r('sys.symbol.doc_text'), color: $r('app.color.k_code'), name: $r('app.string.p_crashes'), path: 'data/log/faultlog/faultlogger' }, { symbol: $r('sys.symbol.clock'), color: $r('app.color.k_media'), name: $r('app.string.p_tmp'), path: 'data/local/tmp' }
];
/** Opens a folder on the page for files; back leads to the page `from`. */
export function visit(p: string, from: number): void { AppStorage.setOrCreate('sender', from); AppStorage.setOrCreate('goto', '/' + p); AppStorage.setOrCreate('page', 2); }
