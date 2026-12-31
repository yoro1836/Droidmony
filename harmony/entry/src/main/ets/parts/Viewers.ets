import { Bytes, Content, Door, Entry, Lines, size, Table, Tables, why } from './Door';
import { Back, glass, Round, Wide } from './Glass';
import { Rows } from './Kinds';

/** A file, opened over the whole window: as text, as bytes, as a picture or as a database. */
@Component export struct Viewer {
  @Prop file: Entry; @Prop how: string; close: () => void = () => { }; saved: () => void = () => { }; @StorageProp('wide') wide: number = 0; @StorageProp('top') top: number = 0; @StorageProp('below') below: number = 0;
  @State ready: boolean = false; @State wrong: ResourceStr = ''; @State text: string = ''; @State finding: boolean = false; @State word: string = ''; @State hits: number = 0; @State hit: number = 0; @State zoom: number = 1; @State dirty: boolean = false;
  @State lines: Rows<number> = new Rows([]); @State tables: Table[] = []; @State table: string = ''; @State columns: string[] = []; @State cells: string[][] = [];
  private copy: string = ''; private was: string = ''; private spots: number[] = []; private from: number = 1; private pages: Map<number, Promise<string>> = new Map(); private more: boolean = false; private area: TextAreaController = new TextAreaController(); private off: () => void = () => { };

  aboutToAppear(): void { this.off = Back.add(() => { this.leave(); return true; }); this.load(); }
  aboutToDisappear(): void { this.off(); Door.drop(this.copy); }
  say(t: ResourceStr): void { this.getUIContext().getPromptAction().showToast({ message: t, duration: 2500 }); }
  async load(): Promise<void> {
    try {
      if (this.how === 'hex') { const l: number[] = []; for (let i = 0; i < Math.min(this.file.size, 1 << 23); i += 8) { l.push(i); } this.lines = new Rows(l); }
      else if (this.how === 'table') { this.tables = (await Door.ask<Tables>({ do: 'table', path: this.file.path }, 60)).tables; }
      else { this.copy = Door.fresh('-view'); const c = await Door.ask<Content>({ do: 'read', path: this.file.path, as: this.copy }, 120); if (this.how === 'text') { if (!c.text) { this.wrong = $r('app.string.too_long'); return; } this.text = Door.text(this.copy); this.was = this.text; } }
      this.ready = true;
    } catch (e) { this.wrong = why(e as Error); }
  }
  leave(): void {
    this.getUIContext().getFocusController().clearFocus(); if (this.how === 'table' && this.table) { this.table = ''; return; } if (!this.dirty) { this.close(); return; }
    this.getUIContext().showAlertDialog({ message: $r('app.string.unsaved'), autoCancel: true, systemMaterial: glass(), primaryButton: { value: $r('app.string.cancel'), action: () => { } }, secondaryButton: { value: $r('app.string.discard'), fontColor: $r('app.color.warn'), action: () => { this.close(); } } });
  }
  async save(): Promise<void> { const t = this.text; try { await Door.ask<Object>({ do: 'write', path: this.file.path, from: Door.put(t) }); this.was = t; this.dirty = this.text !== t; this.say($r('app.string.saved')); this.saved(); } catch (e) { this.say(why(e as Error)); } }
  search(): void { this.spots = []; const w = this.word.toLowerCase(); if (w) { const t = this.text.toLowerCase(); for (let i = t.indexOf(w); i >= 0 && this.spots.length < 9999; i = t.indexOf(w, i + w.length)) { this.spots.push(i); } } this.hits = this.spots.length; this.hit = 0; }
  jump(by: number): void { this.search(); if (this.hits === 0) { return; } const at = this.spots.findIndex((x: number) => by > 0 ? x >= this.from : false); this.hit = by > 0 ? (at < 0 ? 0 : at) : (() => { let k = this.hits - 1; for (let i = 0; i < this.hits; i++) { if (this.spots[i] < this.from - 1) { k = i; } } return k; })(); this.from = this.spots[this.hit] + 1; this.area.setTextSelection(this.from - 1, this.from - 1 + this.word.length); }
  /** The bytes from `at`, eight of them; 4096 are fetched together. */
  async eight(at: number): Promise<string> { const p = Math.floor(at / 4096) * 4096; let q = this.pages.get(p); if (!q) { q = Door.ask<Bytes>({ do: 'bytes', path: this.file.path, from: p, count: 4096 }).then((b: Bytes) => b.hex); this.pages.set(p, q); } return (await q).substring((at - p) * 2, (at - p) * 2 + 16); }
  async rows(n: string, from: number): Promise<void> { try { const l = await Door.ask<Lines>({ do: 'table', path: this.file.path, name: n, from: from }, 60); this.columns = l.columns; this.cells = from ? this.cells.concat(l.rows) : l.rows; this.more = l.rows.length === 50; this.table = n; } catch (e) { this.say(why(e as Error)); } }
  whole(name: string, v: string): void { this.getUIContext().showAlertDialog({ title: name, message: v, autoCancel: true, systemMaterial: glass(), confirm: { value: $r('app.string.close'), action: () => { } } }); }

  build() {
    Column({ space: 10 }) {
      Row({ space: 10 }) {
        Round({ symbol: this.wide > 0 ? $r('sys.symbol.xmark') : $r('sys.symbol.chevron_left'), say: $r('app.string.close'), tap: () => this.leave() })
        Column({ space: 1 }) { Text(this.table ? this.table : this.file.name).fontSize(17).fontWeight(FontWeight.Bold).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }); Text(size(this.file.size)).fontSize(12).fontColor($r('sys.color.font_secondary')) }.alignItems(HorizontalAlign.Start).layoutWeight(1)
        if (this.how === 'text' && this.ready) { Round({ symbol: $r('sys.symbol.magnifyingglass'), say: $r('app.string.search'), tap: () => { this.finding = !this.finding; } }); Wide({ text: $r('app.string.save'), strong: true, on: this.dirty, tap: () => { this.save(); } }) }
      }.width('100%').padding({ left: 16, right: 16 })
      if (this.finding) { Row({ space: 8 }) {
        TextInput({ text: $$this.word, placeholder: $r('app.string.search') }).layoutWeight(1).height(44).type(InputType.URL).backgroundColor($r('app.color.card')).defaultFocus(true).onChange(() => { this.search(); }).onSubmit(() => { this.jump(1); })
        Text(this.word ? `${this.hits}` : '').fontSize(13).fontColor($r('sys.color.font_secondary')); Round({ symbol: $r('sys.symbol.chevron_up'), say: '↑', on: this.hits > 0, tap: () => this.jump(-1) }); Round({ symbol: $r('sys.symbol.chevron_down'), say: '↓', on: this.hits > 0, tap: () => this.jump(1) })
      }.width('100%').padding({ left: 16, right: 16 }) }
      if (this.wrong) { Text(this.wrong).fontSize(14).fontColor($r('sys.color.font_secondary')).padding(40).textAlign(TextAlign.Center) }
      else if (!this.ready) { LoadingProgress().width(48).height(48).margin(48).color($r('app.color.accent')) }
      else if (this.how === 'text') { TextArea({ text: $$this.text, controller: this.area }).width('100%').layoutWeight(1).fontSize(13).lineHeight(19).fontFamily('Noto Sans Mono, monospace').borderRadius(0).padding({ left: 16, right: 16, top: 12, bottom: 12 }).backgroundColor($r('app.color.editor')).enableAutoFill(false).barState(BarState.Auto).onChange((t: string) => { this.dirty = t !== this.was; }).onTextSelectionChange((a: number) => { this.from = a + 1; }) }
      else if (this.how === 'hex') { List() { LazyForEach(this.lines, (at: number) => { ListItem() { Eight({ at: at, load: (n: number) => this.eight(n) }) } }, (at: number) => `${at}`) }.width('100%').layoutWeight(1).backgroundColor($r('app.color.editor')).cachedCount(24).scrollBar(BarState.On).padding({ left: 16, top: 8 }) }
      else if (this.how === 'image') { Stack() { Image(Door.uri(this.copy)).objectFit(ImageFit.Contain).width('100%').height('100%').scale({ x: this.zoom, y: this.zoom }).draggable(false).gesture(PinchGesture().onActionUpdate((e: GestureEvent) => { this.zoom = Math.max(1, Math.min(8, e.scale)); })).onError(() => { this.wrong = $r('app.string.e_read'); }) }.width('100%').layoutWeight(1).clip(true) }
      else if (!this.table) { List() { ForEach(this.tables, (t: Table) => { ListItem() { Row() { Text(t.name).fontSize(16).layoutWeight(1).wordBreak(WordBreak.BREAK_ALL); Text(t.count < 0 ? '–' : `${t.count}`).fontSize(13).fontColor($r('sys.color.font_secondary')) }.width('100%').padding({ left: 20, right: 20, top: 14, bottom: 14 }).onClick(() => { this.rows(t.name, 0); }) } }, (t: Table) => t.name) }.divider({ strokeWidth: 1, color: $r('app.color.line'), startMargin: 20 }).width('100%').layoutWeight(1).backgroundColor($r('app.color.editor')) }
      else { Scroll() { Column() {
        Row() { ForEach(this.columns, (n: string) => { Text(n).cell().fontWeight(FontWeight.Bold) }, (n: string, i: number) => `${i}${n}`) }.backgroundColor($r('app.color.tint'))
        List() { ForEach(this.cells, (r: string[]) => { ListItem() { Row() { ForEach(r, (v: string, i: number) => { Text(v).cell().onClick(() => this.whole(this.columns[i], v)) }, (v: string, i: number) => `${i}`) } } }, (r: string[], i: number) => `${this.table}/${i}`) }.divider({ strokeWidth: 1, color: $r('app.color.line') }).layoutWeight(1).width(this.columns.length * 150).onReachEnd(() => { if (this.more) { this.more = false; this.rows(this.table, this.cells.length); } })
      }.alignItems(HorizontalAlign.Start).height('100%') }.scrollable(ScrollDirection.Horizontal).align(Alignment.TopStart).width('100%').layoutWeight(1).backgroundColor($r('app.color.editor')) }
    }.width('100%').height('100%').backgroundColor($r('app.color.ground')).padding({ top: this.getUIContext().px2vp(this.top) + 8, bottom: this.getUIContext().px2vp(this.below) })
  }
}
@Extend(Text) function cell() { .width(150).fontSize(13).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis }).padding({ left: 12, right: 8, top: 9, bottom: 9 }) }
/** A line of eight bytes. */
@Component struct Eight {
  at: number = 0; load: (n: number) => Promise<string> = async () => ''; @State hex: string = '';
  aboutToAppear(): void { this.load(this.at).then((h: string) => { this.hex = h; }).catch(() => { }); }
  shown(): string { let a = ''; let b = ''; for (let i = 0; i < 16; i += 2) { const w = this.hex.substring(i, i + 2); a += (w || '  ') + ' '; if (w) { const n = parseInt(w, 16); b += n > 31 && n < 127 ? String.fromCharCode(n) : '·'; } } return `${this.at.toString(16).padStart(7, '0')}  ${a} ${b}`; }
  build() { Text(this.shown()).fontSize(12).fontFamily('Noto Sans Mono, monospace').height(20).maxLines(1).copyOption(CopyOptions.LocalDevice) }
}
