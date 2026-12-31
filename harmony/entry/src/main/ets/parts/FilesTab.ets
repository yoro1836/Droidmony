import { SymbolGlyphModifier, uiMaterial } from '@kit.ArkUI';
import { deviceInfo, pasteboard } from '@kit.BasicServicesKit';
import { KeyCode } from '@kit.InputKit';
import { About, App, Changes, Door, Entry, Listing, Made, Question, size, Step, why } from './Door';
import { Back, Card, Empty, glass, Item, Round, Tool, Wide } from './Glass';
import { Install } from './Installing';
import { above, Clip, day, end, join, Known, leaf, look, PACKAGES, Place, PLACES, rights, Rows } from './Kinds';
import { Details } from './Details';
import { Viewer } from './Viewers';

/** An entry of the list. */
@Component struct FileLine {
  @Prop file: Entry; @Prop picking: boolean; @Prop on: boolean; @Prop place: boolean; @Prop table: boolean = false; @Prop slim: boolean = false; private app: App | undefined = undefined;
  aboutToAppear(): void { this.app = this.file.folder ? Known.of(this.file.name) : undefined; }
  note(): string { const f = this.file; if (this.place) { return '/' + above(f.path); } return [f.folder ? '' : size(f.size), day(f.time), this.slim ? '' : rights(f.mode)].filter((x: string) => x).join('  ') + (f.link ? `\n→ ${f.link}` : ''); }
  build() {
    Row({ space: 14 }) {
      if (this.picking) { SymbolGlyph(this.on ? $r('sys.symbol.checkmark_circle_fill') : $r('sys.symbol.circle')).fontSize(24).fontColor([this.on ? $r('app.color.accent') : $r('sys.color.icon_tertiary')]) }
      Stack({ alignContent: Alignment.BottomEnd }) {
        if (this.app?.icon) { Image(Door.uri(this.app.icon)).width(34).height(34).borderRadius(8).draggable(false) } else { SymbolGlyph(look(this.file).symbol).fontSize(30).fontColor([look(this.file).color]) }
        if (this.file.link) { SymbolGlyph($r('sys.symbol.link')).fontSize(12).fontColor([$r('sys.color.font_primary')]).padding(1).backgroundColor($r('app.color.ground')).borderRadius(6) }
      }.width(36).height(36)
      Column({ space: 2 }) {
        Text(this.app ? this.app.name : this.file.name).fontSize(16).fontColor($r('sys.color.font_primary')).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis }).ellipsisMode(EllipsisMode.CENTER).wordBreak(WordBreak.BREAK_ALL)
        if (this.app && this.app.name !== this.file.name) { Text(this.file.name).fontSize(12).fontColor($r('sys.color.font_secondary')).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }) }
        if (!this.table || this.file.link) { Text(this.table ? `→ ${this.file.link}` : this.note()).fontSize(12).fontColor($r('sys.color.font_secondary')).maxLines(3).textOverflow({ overflow: TextOverflow.Ellipsis }) }
      }.alignItems(HorizontalAlign.Start).layoutWeight(1)
      if (this.file.changed) { Circle().width(8).height(8).fill($r('app.color.accent')).accessibilityText('*') }
      if (this.table) { Text(day(this.file.time)).column(140); Text(this.file.folder ? '–' : size(this.file.size)).column(90); Text(rights(this.file.mode)).column(100) }
      else if (this.file.folder && !this.picking) { SymbolGlyph($r('sys.symbol.chevron_right')).fontSize(16).fontColor([$r('sys.color.icon_tertiary')]) }
    }.width('100%').constraintSize({ minHeight: this.table ? 48 : 58 }).padding({ left: 16, right: 16, top: this.table ? 4 : 8, bottom: this.table ? 4 : 8 }).backgroundColor(this.on ? $r('app.color.tint') : Color.Transparent)
  }
}

@Component export struct FilesTab {
  @State path: string = ''; @State files: Entry[] = []; @State rows: Rows<Entry> = new Rows<Entry>([]); @State count: number = 0; @State round: number = 0; @State wrong: ResourceStr = ''; @State busy: boolean = false;
  @StorageProp('tall') tall: number = 2400; @StorageProp('top') top: number = 0; @StorageProp('page') page: number = 0; @StorageLink('touched') touched: number = 0; @StorageLink('changes') @Watch('turned') changes: boolean = false; @StorageLink('goto') @Watch('sent') target: string = ''; @StorageProp('sender') sender: number = 0; @StorageLink('here') here: string = ''; @StorageProp('wide') @Watch('filled') wide: number = 0; @StorageLink('full') full: boolean = false;
  @StorageProp('known') @Watch('again') known: number = 0; @StorageLink('marks') marks: string[] = []; @StorageLink('order') @Watch('sorted') order: string = 'name'; @StorageLink('down') @Watch('sorted') down: boolean = false; @StorageLink('hidden') @Watch('sorted') hidden: boolean = true;
  @State finding: boolean = false; @State find: string = ''; @State found: boolean = false;
  @State picking: boolean = false; @State picked: string[] = []; @State held: Clip | null = null; @State step: Step | null = null; private halt: boolean = false;
  @State chosen: Entry | null = null; @State sheet: string = ''; @State open: boolean = false; @State naming: string = ''; @State asking: boolean = false; @State word: string = ''; @State @Watch('filled') viewing: boolean = false; @State how: string = 'text';
  private pc: boolean = deviceInfo.deviceType === '2in1'; private last: string = ''; private at: number = 0; private typing: boolean = false; private scroll: ListScroller = new ListScroller();
  private spots: Map<string, number> = new Map(); private trail: string[] = []; private first: number = 0; private now: number = 0; private turn: number = 0;

  aboutToAppear(): void {
    if (this.target) { this.sent(); } else { this.load(); }
    Back.add(() => {
      if (this.page !== 2) { return false; } if (this.wide > 0 && this.open && this.sheet === 'about') { this.open = false; return true; } if (this.picking) { this.unpick(); return true; } if (this.finding) { this.unfind(); return true; }
      const b = this.trail.pop(); if (b !== undefined) { if (b.startsWith('@')) { AppStorage.setOrCreate('page', Number(b.substring(1))); return true; } this.leap(b); return true; }
      if (this.changes) { this.changes = false; return true; } if (this.path) { this.leap(above(this.path)); return true; } return false;
    });
  }
  /** An opened file has the whole of a narrow window. */
  filled(): void { this.full = this.viewing && this.wide === 0; }
  /** Another page wants a folder shown; back leads there again. */
  sent(): void { if (!this.target) { return; } const p = this.target.substring(1); this.target = ''; if (this.sender !== 2) { this.trail = [this.path, `@${this.sender}`]; } else { this.trail.push(this.path); } this.changes = false; this.viewing = false; this.open = false; this.unpick(); this.leap(p); }
  turned(): void { this.unpick(); this.unfind(); this.files = []; this.first = 0; this.load(); }
  sorted(): void { this.show(0); }
  /** The names of the apps have come. */
  again(): void { if (this.files.length > 0) { this.show(this.now); } }
  say(t: ResourceStr): void { this.getUIContext().getPromptAction().showToast({ message: t, duration: 2500 }); }
  fail(e: Error): void { this.say(why(e)); }
  go(p: string): void { if (p !== this.path || this.changes || this.found) { this.trail.push(this.path); if (this.trail.length > 60) { this.trail.shift(); } } if (this.changes) { this.changes = false; } this.leap(p); }
  leap(p: string): void { if (!this.found) { this.spots.set(this.path, this.now); } this.finding = false; this.found = false; this.find = ''; this.path = p; this.files = []; this.picked = []; this.here = p; this.first = this.spots.get(p) ?? 0; this.load(); }
  unfind(): void { const was = this.found; this.finding = false; this.found = false; this.find = ''; if (was) { this.files = []; this.load(); } else { this.show(0); } }
  unpick(): void { this.picking = false; this.picked = []; }

  show(from: number): void {
    const w = this.find.trim().toLowerCase(); const l = this.files.filter((x: Entry) => (this.hidden || this.changes || !x.name.startsWith('.')) && (this.found || !w || x.name.toLowerCase().includes(w) || (Known.of(x.name)?.name.toLowerCase().includes(w) ?? false)));
    const s = this.down ? -1 : 1; const names = (a: Entry, b: Entry): number => a.name.localeCompare(b.name);
    l.sort((a: Entry, b: Entry) => a.folder !== b.folder ? (a.folder ? -1 : 1) : s * (this.order === 'size' ? a.size - b.size || names(a, b) : this.order === 'time' ? a.time - b.time || names(a, b) : this.order === 'kind' ? end(a.name).localeCompare(end(b.name)) || names(a, b) : names(a, b)));
    this.rows = new Rows<Entry>(l); this.count = l.length; this.first = Math.min(from, Math.max(0, l.length - 1)); this.now = this.first; this.round++;
  }
  async load(): Promise<void> {
    const same = this.files.length > 0; const t = ++this.turn; this.busy = true; this.wrong = '';
    try {
      if (this.changes) { const c = await Door.ask<Changes>({ do: 'changes' }); if (t !== this.turn) { return; } this.files = c.files.map((p: string): Entry => { return { name: leaf(p), path: p, folder: false, size: 0, time: 0, link: '', changed: true, mode: 0 }; }); }
      else { const l = await Door.ask<Listing>({ do: 'list', path: this.path }); if (t !== this.turn) { return; } this.files = l.files; }
      this.show(same ? this.now : this.changes ? 0 : this.first);
    } catch (e) { if (t === this.turn) { this.files = []; this.count = 0; this.wrong = why(e as Error); } } finally { if (t === this.turn) { this.busy = false; } }
  }
  /** Looks for a name in this folder and everything below. */
  async deeper(): Promise<void> { const w = this.find.trim(); if (!w) { return; } this.getUIContext().getFocusController().clearFocus(); const l = await this.run<Listing>({ do: '', what: 'find', path: this.path, word: w }); if (l) { this.turn++; this.found = true; this.files = l.files; this.wrong = ''; this.show(0); } }

  /** Work that takes its time, with how far it is on the screen. */
  async run<T>(q: Question): Promise<T | null> {
    if (this.step) { return null; } this.halt = false; this.step = { at: 0, of: 0, name: '', error: '', done: false, result: {} };
    try { return await Door.task<T>(q, (s: Step) => { this.step = s; return !this.halt; }); } catch (e) { this.fail(e as Error); return null; } finally { this.step = null; }
  }
  after(t?: ResourceStr): void { this.open = false; this.asking = false; this.touched++; if (t) { this.say(t); } if (!this.found) { this.load(); } }
  async finish(q: Question): Promise<void> { const r = await this.run<Object>(q); if (r) { this.unpick(); this.after($r('app.string.done')); } else { this.load(); } }
  /** With the mouse of a PC a click marks, a second one opens; Ctrl adds to what is marked, Shift reaches to it. A finger opens at once. */
  click(e: ClickEvent, f: Entry): void {
    if (!this.pc || e.source !== SourceType.Mouse || this.picking) { if (!this.picking) { this.picked = []; } this.tap(f); return; } this.getUIContext().getFocusController().requestFocus('files'); const again = this.last === f.path && Date.now() - this.at < 450; const keys = (k: string): boolean => e.getModifierKeyState ? e.getModifierKeyState([k]) : false;
    if (keys('Ctrl')) { this.picked = this.picked.includes(f.path) ? this.picked.filter((x: string) => x !== f.path) : this.picked.concat([f.path]); this.last = f.path; this.at = 0; return; }
    if (keys('Shift') && this.last) { const l = this.rowsPaths(); const a = l.indexOf(this.last); const b = l.indexOf(f.path); if (a >= 0 && b >= 0) { this.picked = l.slice(Math.min(a, b), Math.max(a, b) + 1); return; } }
    this.picked = [f.path]; this.last = f.path; this.at = Date.now(); if (again) { this.at = 0; this.tap(f); } else if (this.open && this.sheet === 'about') { this.info(f); }
  }
  marked(): Entry | undefined { return this.picked.length === 1 ? this.files.find((x: Entry) => x.path === this.picked[0]) : undefined; }
  press(e: KeyEvent): boolean {
    if (e.type !== KeyType.Down || this.typing || this.asking) { return false; } const ctrl = e.getModifierKeyState ? e.getModifierKeyState(['Ctrl']) : false; const one = this.marked(); const here = !this.changes && !this.found;
    if (ctrl) { switch (e.keyCode) { case KeyCode.KEYCODE_C: this.take(this.picked, false); return true; case KeyCode.KEYCODE_X: this.take(this.picked, true); return true; case KeyCode.KEYCODE_V: if (here) { this.paste(); } return true; case KeyCode.KEYCODE_A: this.picked = this.rowsPaths(); return true; case KeyCode.KEYCODE_F: this.finding = true; return true; case KeyCode.KEYCODE_L: this.ask('path', '/' + this.path); return true; default: return false; } }
    switch (e.keyCode) {
      case KeyCode.KEYCODE_FORWARD_DEL: this.remove(this.picked); return true; case KeyCode.KEYCODE_F2: if (one) { this.chosen = one; this.ask('name', one.name); } return true; case KeyCode.KEYCODE_F5: this.load(); return true;
      case KeyCode.KEYCODE_ENTER: case KeyCode.KEYCODE_NUMPAD_ENTER: if (one) { this.tap(one); } return true; case KeyCode.KEYCODE_DEL: if (this.path && here) { this.go(above(this.path)); } return true; case KeyCode.KEYCODE_SPACE: if (one) { this.info(one); } return true;
      case KeyCode.KEYCODE_DPAD_DOWN: case KeyCode.KEYCODE_DPAD_UP: { const l = this.rowsPaths(); if (l.length === 0) { return true; } const n = l.indexOf(this.last); const to = Math.max(0, Math.min(l.length - 1, n < 0 ? 0 : n + (e.keyCode === KeyCode.KEYCODE_DPAD_DOWN ? 1 : -1))); this.last = l[to]; this.picked = [l[to]]; this.scroll.scrollToIndex(to, false, ScrollAlign.AUTO); return true; }
      default: return false;
    }
  }
  tap(f: Entry): void { if (this.picking) { this.picked = this.picked.includes(f.path) ? this.picked.filter((x: string) => x !== f.path) : this.picked.concat([f.path]); return; } if (f.folder) { this.go(f.path); return; } this.view(f); }
  async view(f: Entry): Promise<void> {
    this.getUIContext().getFocusController().clearFocus();
    if (PACKAGES.includes(end(f.name))) { this.install(f); return; }
    try { const a = await Door.ask<About>({ do: 'about', path: f.path }); this.chosen = a; if (a.kind === 'zip' || a.kind === 'tar') { this.unpack(f); return; } this.as(a, a.kind === 'text' ? (a.size > 1048576 ? 'hex' : 'text') : a.kind === 'image' || a.kind === 'table' ? a.kind : 'hex'); } catch (e) { if (this.changes) { this.info(f); } else { this.fail(e as Error); } }
  }
  as(f: Entry, how: string): void { this.open = false; this.chosen = f; this.how = how; this.viewing = true; }
  info(f: Entry): void { this.viewing = false; this.chosen = f; this.sheet = 'about'; this.open = true; }
  async install(f: Entry): Promise<void> { const n = Door.fresh('-' + f.name); try { await Door.ask<Object>({ do: 'read', path: f.path, as: n }, 180); Install.take([n]); } catch (e) { this.fail(e as Error); } }
  unpack(f: Entry): void { this.sure(f.name, $r('app.string.unpack_ask'), $r('app.string.unpack'), async () => { const m = await this.run<Made>({ do: '', what: 'unpack', path: f.path, to: above(f.path) }); if (m) { this.after(); this.go(m.path); } }, false); }
  sure(title: string, text: ResourceStr, go: ResourceStr, then: () => void, bad: boolean = true): void { this.getUIContext().showAlertDialog({ title: title, message: text, autoCancel: true, systemMaterial: glass(), primaryButton: { value: $r('app.string.cancel'), action: () => { } }, secondaryButton: { value: go, fontColor: bad ? $r('app.color.warn') : $r('app.color.accent'), action: () => then() } }); }
  remove(l: string[]): void { if (l.length === 0) { return; } this.sure(l.length === 1 ? leaf(l[0]) : `${l.length}`, l.every((p: string) => p.startsWith('data/')) ? $r('app.string.delete_ask_data') : $r('app.string.delete_ask'), $r('app.string.delete'), () => { this.finish({ do: '', what: 'delete', files: l }); }); }
  take(l: string[], cut: boolean): void { if (l.length > 0) { this.held = new Clip(l, cut); this.unpick(); } }
  paste(): void {
    const c = this.held; if (!c) { return; } const put = (clash: string): void => { this.run<Object>({ do: '', what: c.cut ? 'move' : 'copy', files: c.files, to: this.path, clash: clash }).then((r) => { if (r) { if (c.cut) { this.held = null; } this.after($r('app.string.done')); } else { this.load(); } }); };
    const twice = c.files.filter((p: string) => above(p) !== this.path && this.files.some((x: Entry) => x.name === leaf(p))); if (twice.length === 0) { put('both'); return; }
    this.getUIContext().showAlertDialog({ title: twice.length === 1 ? leaf(twice[0]) : `${twice.length}`, message: $r('app.string.clash'), autoCancel: true, systemMaterial: glass(), buttonDirection: DialogButtonDirection.VERTICAL, buttons: [{ value: $r('app.string.keep_both'), action: () => put('both') }, { value: $r('app.string.overwrite'), fontColor: $r('app.color.warn'), action: () => put('replace') }, { value: $r('app.string.skip'), action: () => put('skip') }, { value: $r('app.string.cancel'), action: () => { } }] });
  }
  star(p: string): void { this.marks = this.marks.includes(p) ? this.marks.filter((x: string) => x !== p) : this.marks.concat([p]); }
  async keepCopy(f: Entry): Promise<void> { const n = Door.fresh('-keep'); try { await Door.ask<Object>({ do: 'read', path: f.path, as: n }, 180); if (await Door.keep(n, f.name)) { this.say($r('app.string.saved')); } } catch (e) { this.fail(e as Error); } finally { Door.drop(n); } }
  async replace(f: Entry): Promise<void> { try { const n = await Door.choose(1); if (n.length > 0) { await Door.ask<Object>({ do: 'write', path: f.path, from: n[0] }, 180); this.after($r('app.string.saved')); } } catch (e) { this.fail(e as Error); } }
  async add(): Promise<void> { try { const l = await Door.choose(50); for (const n of l) { await Door.ask<Object>({ do: 'write', path: join(this.path, Door.shown(n)), from: n }, 180); } if (l.length > 0) { this.after($r('app.string.done')); } } catch (e) { this.fail(e as Error); this.load(); } }
  restore(f: Entry): void { Door.ask<Object>({ do: 'restore', path: f.path }).then(() => { this.after($r('app.string.restored')); }).catch((e: Error) => { this.fail(e); }); }

  ask(what: string, first: string): void { this.open = false; this.naming = what; this.word = first; this.asking = true; }
  title(): Resource { switch (this.naming) { case 'folder': return $r('app.string.new_folder'); case 'file': return $r('app.string.new_file'); case 'link': return $r('app.string.new_link'); case 'path': return $r('app.string.go_to'); case 'pack': return $r('app.string.pack'); default: return $r('app.string.rename'); } }
  async named(): Promise<void> {
    const w = this.word.trim(); if (!w) { return; } const f = this.chosen;
    try {
      if (this.naming === 'path') { const p = w.replace(/^\/+|\/+$/g, ''); if (p) { const a = await Door.ask<About>({ do: 'about', path: p }); this.asking = false; if (a.folder) { this.go(p); } else { this.go(above(p)); this.view(a); } } else { this.asking = false; this.go(''); } return; }
      if (this.naming === 'link') { await Door.ask<Object>({ do: 'link', path: join(this.path, leaf(w)), to: w }); this.after($r('app.string.done')); return; }
      if (w.includes('/')) { this.say($r('app.string.e_name')); return; }
      if (this.naming === 'pack') { this.asking = false; await this.finish({ do: '', what: 'pack', files: this.picked.length > 0 ? this.picked : f ? [f.path] : [], to: join(this.path, w.toLowerCase().endsWith('.zip') ? w : w + '.zip') }); return; }
      if (this.naming === 'folder') { await Door.ask<Object>({ do: 'folder', path: join(this.path, w) }); }
      else if (this.naming === 'file') { if (this.files.some((x: Entry) => x.name === w)) { this.say($r('app.string.clash')); return; } await Door.ask<Object>({ do: 'write', path: join(this.path, w), from: Door.put('') }); }
      else if (f && w !== f.name) { await Door.ask<Object>({ do: 'move', path: f.path, to: join(above(f.path), w) }); }
      this.after($r('app.string.done'));
    } catch (e) { this.fail(e as Error); }
  }

  @Builder plus() { Menu() { MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.folder_badge_plus')), content: $r('app.string.new_folder') }).onClick(() => this.ask('folder', '')); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.square_and_pencil')), content: $r('app.string.new_file') }).onClick(() => this.ask('file', '')); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.link')), content: $r('app.string.new_link') }).onClick(() => this.ask('link', '/')); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.square_and_arrow_down')), content: $r('app.string.add_file') }).onClick(() => { this.add(); }) } }
  @Builder more() {
    Menu() {
      MenuItemGroup() { MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.checkmark_circle')), content: $r('app.string.select') }).onClick(() => { this.picking = true; }); MenuItem({ symbolStartIcon: new SymbolGlyphModifier(this.marks.includes(this.path) ? $r('sys.symbol.star_fill') : $r('sys.symbol.star')), content: this.marks.includes(this.path) ? $r('app.string.unmark') : $r('app.string.mark') }).onClick(() => this.star(this.path)); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.arrow_right_folder_circle')), content: $r('app.string.go_to') }).onClick(() => this.ask('path', '/' + this.path)); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.arrow_clockwise')), content: $r('app.string.refresh') }).onClick(() => { this.load(); }) }
      MenuItemGroup({ header: $r('app.string.sort') }) { this.by('name', $r('app.string.name')); this.by('size', $r('app.string.size')); this.by('time', $r('app.string.time')); this.by('kind', $r('app.string.kind')) }
      MenuItemGroup() { MenuItem({ symbolStartIcon: new SymbolGlyphModifier(this.hidden ? $r('sys.symbol.eye') : $r('sys.symbol.eye_slash')), content: $r('app.string.hidden') }).selectIcon(true).selected(this.hidden).onClick(() => { this.hidden = !this.hidden; }) }
    }
  }
  @Builder by(k: string, n: Resource) { MenuItem({ symbolStartIcon: new SymbolGlyphModifier(this.order === k ? (this.down ? $r('sys.symbol.chevron_down') : $r('sys.symbol.chevron_up')) : $r('sys.symbol.sort')), content: n }).selected(this.order === k).onClick(() => { if (this.order === k) { this.down = !this.down; } else { this.order = k; } }) }
  @Builder act(s: Resource, n: Resource, f: () => void, bad: boolean = false) { MenuItem({ symbolStartIcon: new SymbolGlyphModifier(s), content: n }).contentFontColor(bad ? $r('app.color.warn') : $r('sys.color.font_primary')).onClick(() => f()) }
  @Builder menu(f: Entry) {
    Menu() {
      MenuItemGroup() {
        if (this.found || this.changes) { this.act($r('sys.symbol.folder'), $r('app.string.show_place'), () => this.go(above(f.path))) }
        if (!f.folder) { this.act($r('sys.symbol.doc_text'), $r('app.string.as_text'), () => this.as(f, 'text')); this.act($r('sys.symbol.code'), $r('app.string.as_hex'), () => this.as(f, 'hex')) }
        this.act($r('sys.symbol.info_circle'), $r('app.string.about'), () => this.info(f))
      }
      MenuItemGroup() {
        this.act($r('sys.symbol.plus_square_on_square'), $r('app.string.copy'), () => this.take([f.path], false)); this.act($r('sys.symbol.cut'), $r('app.string.cut'), () => this.take([f.path], true)); this.act($r('sys.symbol.rename'), $r('app.string.rename'), () => { this.chosen = f; this.ask('name', f.name); })
        this.act($r('sys.symbol.rectangle_on_rectangle'), $r('app.string.copy_path'), () => { pasteboard.getSystemPasteboard().setDataSync(pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, '/' + f.path)); this.say('/' + f.path); })
      }
      MenuItemGroup() {
        this.act($r('sys.symbol.doc_zipper'), $r('app.string.pack'), () => { this.chosen = f; this.picked = []; this.ask('pack', f.name + '.zip'); })
        if (['zip', 'tar', 'gz', 'tgz', 'jar', 'apk'].concat(PACKAGES).includes(end(f.name))) { this.act($r('sys.symbol.archivebox'), $r('app.string.unpack'), () => this.unpack(f)) }
        if (!f.folder) { this.act($r('sys.symbol.arrow_up_to_line'), $r('app.string.replace'), () => { this.replace(f); }); this.act($r('sys.symbol.square_and_arrow_down'), $r('app.string.export'), () => { this.keepCopy(f); }) } else { this.act(this.marks.includes(f.path) ? $r('sys.symbol.star_fill') : $r('sys.symbol.star'), this.marks.includes(f.path) ? $r('app.string.unmark') : $r('app.string.mark'), () => this.star(f.path)) }
        if (f.changed) { this.act($r('sys.symbol.arrow_counterclockwise'), $r('app.string.restore'), () => this.restore(f)) }
      }
      this.act($r('sys.symbol.trash'), $r('app.string.delete'), () => this.remove([f.path]), true)
    }
  }
  @Builder swipe(f: Entry) { Row() { this.flick($r('sys.symbol.info_circle'), $r('app.color.k_text'), () => this.info(f)); this.flick($r('sys.symbol.trash'), $r('app.color.warn'), () => this.remove([f.path])) }.height('100%').padding({ left: 8, right: 12 }) }
  @Builder flick(s: Resource, c: Resource, f: () => void) { Button({ type: ButtonType.Circle }) { SymbolGlyph(s).fontSize(20).fontColor([Color.White]) }.width(42).height(42).margin(4).backgroundColor(c).onClick(() => f()) }

  @Builder places() {
    Scroll() { Column({ space: 14 }) {
      if (this.marks.length > 0) { this.group($r('app.string.marks')); Card() { ForEach(this.marks, (p: string, i: number) => { Item({ symbol: $r('sys.symbol.star_fill'), color: $r('app.color.k_pack'), title: leaf(p) ? (Known.of(leaf(p))?.name ?? leaf(p)) : '/', note: '/' + p, last: i === this.marks.length - 1, tap: () => { this.open = false; this.go(p); }, hold: () => this.star(p) }) }, (p: string, i: number) => `${p}/${i === this.marks.length - 1}`) } }
      this.group($r('app.string.places'))
      Card() {
        ForEach(PLACES, (p: Place, i: number) => { Item({ symbol: p.symbol, color: p.color, title: p.name, note: '/' + p.path, last: i === PLACES.length - 1, tap: () => { this.open = false; this.go(p.path); } }) }, (p: Place) => p.path)
      }
      Card() { Item({ symbol: $r('sys.symbol.arrow_counterclockwise_clock'), color: $r('app.color.k_table'), title: $r('app.string.changes'), more: true, tap: () => { this.open = false; this.trail.push(this.path); this.changes = true; } }) }
    }.padding({ left: 16, right: 16, top: 20, bottom: 36 }) }.scrollBar(BarState.Off).align(Alignment.Top).constraintSize({ maxHeight: this.getUIContext().px2vp(this.tall) * .8 })
  }
  @Builder group(n: Resource) { Text(n).fontSize(14).fontWeight(FontWeight.Medium).fontColor($r('sys.color.font_secondary')).width('100%').padding({ left: 12 }) }
  @Builder body() { if (this.wide > 0 && this.sheet === 'about') { } else if (this.sheet === 'places') { this.places() } else if (this.chosen) { Details({ file: this.chosen, changed: () => { this.touched++; this.load(); }, restore: () => { if (this.chosen) { this.restore(this.chosen); } } }) } }
  @Builder question() {
    Column({ space: 16 }) {
      Row({ space: 8 }) { Round({ symbol: $r('sys.symbol.xmark'), say: $r('app.string.cancel'), tap: () => { this.asking = false; } }); Text(this.title()).fontSize(20).fontWeight(FontWeight.Bold).layoutWeight(1).textAlign(TextAlign.Center); Round({ symbol: $r('sys.symbol.checkmark'), say: $r('app.string.done'), tap: () => { this.named(); } }) }.width('100%')
      if (this.naming === 'link') { Text($r('app.string.link_note')).fontSize(13).fontColor($r('sys.color.font_secondary')).width('100%').padding({ left: 8 }) }
      TextInput({ text: $$this.word, placeholder: this.naming === 'path' || this.naming === 'link' ? '/' : $r('app.string.name') }).height(52).fontSize(16).defaultFocus(true).type(InputType.URL).backgroundColor($r('app.color.editor')).onSubmit(() => { this.named(); })
    }.padding({ left: 16, right: 16, top: 20, bottom: 36 })
  }
  @Builder about() { if (this.chosen) { ForEach([this.chosen], (f: Entry) => { Details({ file: f, pane: true, close: () => { this.open = false; }, changed: () => { this.touched++; this.load(); }, restore: () => this.restore(f) }) }, (f: Entry) => f.path) } }
  @Builder viewer() { ForEach([this.chosen], (f: Entry) => { Viewer({ file: f, how: this.how, close: () => { this.viewing = false; }, saved: () => { this.touched++; if (!this.found) { this.load(); } } }) }, (f: Entry) => `${f.path}/${this.how}`) }
  @Builder crumb(t: string, p: string) { Text(t).fontSize(13).fontColor(p === this.path ? $r('app.color.accent') : $r('sys.color.font_secondary')).fontWeight(p === this.path ? FontWeight.Medium : FontWeight.Regular).padding({ left: 6, right: 6, top: 5, bottom: 5 }).onClick(() => { if (p !== this.path) { this.go(p); } else { this.ask('path', '/' + this.path); } }) }
  @Builder circle(s: Resource) { SymbolGlyph(s).fontSize(22).fontColor([$r('sys.color.icon_primary')]) }

  build() {
    Row() {
    Stack({ alignContent: Alignment.Bottom }) {
      Column() {
        if (this.picking) { Row({ space: 10 }) { Round({ symbol: $r('sys.symbol.xmark'), say: $r('app.string.cancel'), tap: () => this.unpick() }); Text($r('app.string.picked', this.picked.length)).fontSize(20).fontWeight(FontWeight.Bold).layoutWeight(1); Wide({ text: $r('app.string.all'), tap: () => { this.picked = this.picked.length === this.count ? [] : this.rowsPaths(); } }) }.width('100%').height(60).padding({ left: 16, right: 16 }) }
        else if (this.finding) { Row({ space: 8 }) { Search({ value: this.find, placeholder: $r('app.string.search') }).layoutWeight(1).height(44).backgroundColor($r('app.color.card')).searchButton($r('app.string.below_too')).defaultFocus(true).onChange((s: string) => { if (s !== this.find) { this.find = s; if (!this.found) { this.show(0); } } }).onFocus(() => { this.typing = true; }).onBlur(() => { this.typing = false; }).onSubmit(() => { this.deeper(); }); Round({ symbol: $r('sys.symbol.xmark'), say: $r('app.string.close'), tap: () => this.unfind() }) }.width('100%').height(60).padding({ left: 16, right: 16 }) }
        else { Row({ space: 8 }) {
          Round({ symbol: $r('sys.symbol.arrow_up'), say: $r('app.string.in_front'), on: this.changes || this.path !== '', tap: () => { if (this.changes) { this.changes = false; } else { this.go(above(this.path)); } } })
          Column({ space: 1 }) { Text(this.changes ? $r('app.string.changes') : this.path ? (Known.of(leaf(this.path))?.name ?? leaf(this.path)) : '/').fontSize(20).fontWeight(FontWeight.Bold).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }); Text($r('app.string.items', this.count)).fontSize(12).fontColor($r('sys.color.font_secondary')) }.alignItems(HorizontalAlign.Start).layoutWeight(1).padding({ left: 4 })
          if (this.wide < 2 && !this.tight()) { Round({ symbol: $r('sys.symbol.star'), say: $r('app.string.places'), tap: () => { this.viewing = false; this.sheet = 'places'; this.open = true; } }) } if (!this.tight()) { Round({ symbol: $r('sys.symbol.magnifyingglass'), say: $r('app.string.search'), tap: () => { this.finding = true; } }) }
          Button({ type: ButtonType.Circle }) { this.circle($r('sys.symbol.ellipsis_circle')) }.width(44).height(44).backgroundColor($r('app.color.card')).systemMaterial(glass(uiMaterial.ImmersiveStyle.REGULAR, true)).accessibilityText($r('app.string.more')).bindMenu(this.more(), { placement: Placement.BottomRight, systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) })
        }.width('100%').height(60).padding({ left: 16, right: 16 }) }
        if (!this.changes && !this.found) { Scroll() { Row({ space: 2 }) { this.crumb('/', ''); ForEach(this.path ? this.path.split('/') : [], (w: string, i: number) => { if (i > 0) { Text('/').fontSize(13).fontColor($r('sys.color.font_tertiary')) } this.crumb(w, this.path.split('/').slice(0, i + 1).join('/')) }, (w: string, i: number) => `${i}/${w}/${this.path}`) }.padding({ left: 16, right: 16 }) }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).width('100%').height(32).align(Alignment.Start).initialOffset({ xOffset: '100%' }) }
        if (this.count === 0) { if (this.busy) { LoadingProgress().width(48).height(48).margin(48).color($r('app.color.accent')) } else { Empty({ symbol: this.finding || this.found ? $r('sys.symbol.magnifyingglass') : $r('sys.symbol.folder'), text: this.wrong ? this.wrong : $r('app.string.nothing') }) } }
        else { if (this.table()) { Row({ space: 14 }) { this.heading('name', $r('app.string.name'), 0); this.heading('time', $r('app.string.time'), 140); this.heading('size', $r('app.string.size'), 90); Text($r('app.string.mode')).column(100) }.width('100%').height(32).padding({ left: 82, right: 32 }) }
          ForEach([this.round], () => { List({ initialIndex: this.first, scroller: this.scroll }) {
            LazyForEach(this.rows, (f: Entry, i: number) => { ListItem() { FileLine({ file: f, picking: this.picking, table: this.table(), slim: this.tight(), on: this.picked.includes(f.path) || this.wide > 0 && this.split() && this.chosen?.path === f.path, place: this.found || this.changes }) }.stateStyles({ pressed: { .backgroundColor($r('app.color.line')) }, normal: { .backgroundColor($r('app.color.card')) } }).borderRadius({ topLeft: i === 0 ? 24 : 0, topRight: i === 0 ? 24 : 0, bottomLeft: i === this.count - 1 ? 24 : 0, bottomRight: i === this.count - 1 ? 24 : 0 }).clip(true).swipeAction(this.picking ? undefined : { end: { builder: () => { this.swipe(f) } }, edgeEffect: SwipeEdgeEffect.None }).hoverEffect(HoverEffect.Highlight).onClick((e: ClickEvent) => this.click(e, f)).bindContextMenu(this.menu(f), ResponseType.LongPress, { systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) }).bindContextMenu(this.menu(f), ResponseType.RightClick, { systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) }) }, (f: Entry) => f.path)
          }.width('100%').layoutWeight(1).padding({ left: 16, right: 16 }).contentStartOffset(6).contentEndOffset(190).divider({ strokeWidth: 1, color: $r('app.color.line'), startMargin: 66, endMargin: 16 }).scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring).cachedCount(8).onScrollIndex((n: number) => { this.now = n; })
        }, (n: number) => `${n}`) }
      }.width('100%').height('100%').padding({ top: this.getUIContext().px2vp(this.top) })
        .bindSheet(this.open && !(this.wide > 0 && this.sheet === 'about'), this.body(), { onDisappear: () => { if (this.wide === 0 || this.sheet !== 'about') { this.open = false; } }, height: SheetSize.FIT_CONTENT, showClose: false, dragBar: true, enableOutsideInteractive: false, backgroundColor: $r('app.color.ground') })
      Column().width(0).height(0).bindSheet($$this.asking, this.question(), { height: SheetSize.FIT_CONTENT, showClose: false, dragBar: true, enableOutsideInteractive: false, backgroundColor: $r('app.color.ground') })
      Column({ space: 10 }) {
        if (this.step) { Row({ space: 14 }) { LoadingProgress().width(32).height(32).color($r('app.color.accent')); Column({ space: 2 }) { Text(this.halt ? $r('app.string.stopping') : this.step.of > 1 ? `${this.step.at} / ${this.step.of}` : this.step.at > 0 ? `${this.step.at}` : $r('app.string.working')).fontSize(14).fontWeight(FontWeight.Medium); Text(this.step.name).fontSize(12).fontColor($r('sys.color.font_secondary')).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }) }.alignItems(HorizontalAlign.Start).layoutWeight(1); Wide({ text: $r('app.string.cancel'), on: !this.halt, tap: () => { this.halt = true; } }) }.panel() }
        else if (this.picking || this.picked.length > 1) { Row() { Tool({ symbol: $r('sys.symbol.plus_square_on_square'), name: $r('app.string.copy'), on: this.picked.length > 0, tap: () => this.take(this.picked, false) }); Tool({ symbol: $r('sys.symbol.cut'), name: $r('app.string.cut'), on: this.picked.length > 0, tap: () => this.take(this.picked, true) }); Tool({ symbol: $r('sys.symbol.doc_zipper'), name: 'ZIP', on: this.picked.length > 0, tap: () => this.ask('pack', (this.path ? leaf(this.path) : 'root') + '.zip') }); Tool({ symbol: $r('sys.symbol.trash'), name: $r('app.string.delete'), on: this.picked.length > 0, bad: true, tap: () => this.remove(this.picked) }) }.panel() }
        else if (this.held) { Row({ space: 10 }) { Column({ space: 2 }) { Text(this.held.files.length === 1 ? leaf(this.held.files[0]) : $r('app.string.items', this.held.files.length)).fontSize(14).fontWeight(FontWeight.Medium).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }); Text(this.held.cut ? $r('app.string.cut') : $r('app.string.copy')).fontSize(12).fontColor($r('sys.color.font_secondary')) }.alignItems(HorizontalAlign.Start).layoutWeight(1); Wide({ text: $r('app.string.paste'), strong: true, on: !this.changes && !this.found, tap: () => this.paste() }); Round({ symbol: $r('sys.symbol.xmark'), say: $r('app.string.cancel'), tap: () => { this.held = null; } }) }.panel() }
        else if (!this.changes && !this.found && !this.finding && !this.tight()) { Row() { Button({ type: ButtonType.Circle, stateEffect: true }) { SymbolGlyph($r('sys.symbol.plus')).fontSize(26).fontColor([$r('app.color.on_accent')]) }.width(56).height(56).backgroundColor($r('app.color.accent')).systemMaterial(glass(uiMaterial.ImmersiveStyle.REGULAR, true, $r('app.color.accent'))).accessibilityText($r('app.string.create')).bindMenu(this.plus(), { placement: Placement.TopRight, systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) }) }.width('100%').justifyContent(FlexAlign.End).hitTestBehavior(HitTestMode.Transparent) }
      }.width('100%').padding({ left: 16, right: 16, bottom: this.wide > 0 ? 28 : 112 }).hitTestBehavior(HitTestMode.Transparent)
    }.layoutWeight(this.split() && this.viewing && this.wide === 2 ? 2 : 1).height('100%').visibility(this.full ? Visibility.None : Visibility.Visible).id('files').focusable(true).focusOnTouch(true).onKeyPreIme((e: KeyEvent) => e.keyCode === KeyCode.KEYCODE_DPAD_DOWN || e.keyCode === KeyCode.KEYCODE_DPAD_UP ? this.press(e) : false).onKeyEvent((e: KeyEvent) => this.press(e)).bindContextMenu(this.blank(), ResponseType.RightClick, { systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) })
    if (this.viewing) { Column() { this.viewer() }.layoutWeight(this.wide === 2 ? 3 : 1).height('100%').transition(TransitionEffect.OPACITY.animation({ duration: 180 })) }
    else if (this.wide > 0 && this.open && this.sheet === 'about') { Column() { this.about() }.width(360).height('100%').padding({ top: this.getUIContext().px2vp(this.top) }) }
    }.width('100%').height('100%')
  }
  /** Whether something stands beside the list. */
  split(): boolean { return this.wide > 0 && (this.viewing || this.open && this.sheet === 'about'); }
  /** Little room for the list: a file beside it on a foldable. */
  tight(): boolean { return this.wide === 1 && this.split(); }
  /** Columns, where there is room for them. */
  table(): boolean { return this.wide === 2 && !this.split() && !this.found && !this.changes; }
  @Builder heading(k: string, n: Resource, w: number) { Row({ space: 4 }) { Text(n).fontSize(12).fontColor(this.order === k ? $r('app.color.accent') : $r('sys.color.font_secondary')); if (this.order === k) { SymbolGlyph(this.down ? $r('sys.symbol.chevron_down') : $r('sys.symbol.chevron_up')).fontSize(12).fontColor([$r('app.color.accent')]) } }.width(w ? w : 'auto').layoutWeight(w ? 0 : 1).height('100%').onClick(() => { if (this.order === k) { this.down = !this.down; } else { this.order = k; } }) }
  @Builder blank() { Menu() { if (this.held && !this.changes && !this.found) { MenuItem({ content: $r('app.string.paste') }).onClick(() => this.paste()) } if (!this.changes) { MenuItem({ content: $r('app.string.new_folder') }).onClick(() => this.ask('folder', '')); MenuItem({ content: $r('app.string.new_file') }).onClick(() => this.ask('file', '')) } MenuItem({ content: $r('app.string.refresh') }).onClick(() => { this.load(); }) } }
  rowsPaths(): string[] { const l: string[] = []; for (let i = 0; i < this.rows.totalCount(); i++) { l.push(this.rows.getData(i).path); } return l; }
}
@Extend(Text) function column(w: number) { .width(w).fontSize(13).fontColor($r('sys.color.font_secondary')).maxLines(1) }
@Extend(Row) function panel() { .width('100%').constraintSize({ minHeight: 64, maxWidth: 560 }).padding({ left: 16, right: 12, top: 6, bottom: 6 }).borderRadius(32).backgroundColor($r('app.color.card')).systemMaterial(glass(uiMaterial.ImmersiveStyle.THICK, true)) }
