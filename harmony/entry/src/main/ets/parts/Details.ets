import { About, Door, Entry, Hashes, Home, Homes, App, size, Sizes, why } from './Door';
import { Card, Item, Round, Wide } from './Glass';
import { day, look, octal, rights } from './Kinds';

@Component struct Fact {
  @Prop name: ResourceStr = ''; @Prop value: ResourceStr = ''; @Prop last: boolean = false; tap?: () => void;
  build() { Column() { Row({ space: 16 }) { Text(this.name).fontSize(14).fontColor($r('sys.color.font_secondary')); Text(this.value).fontSize(14).fontColor(this.tap ? $r('app.color.accent') : $r('sys.color.font_primary')).textAlign(TextAlign.End).layoutWeight(1).wordBreak(WordBreak.BREAK_ALL).copyOption(this.tap ? CopyOptions.None : CopyOptions.LocalDevice) }.width('100%').padding({ left: 16, right: 16, top: 12, bottom: 12 }); if (!this.last) { Divider().color($r('app.color.line')).margin({ left: 16, right: 16 }) } }.width('100%').onClick(() => { if (this.tap) { this.tap(); } }) }
}

/** Everything about one entry, with the rights to change. */
@Component export struct Details {
  file: Entry = { name: '', path: '', folder: false, size: 0, time: 0, link: '', changed: false, mode: 0 }; changed: () => void = () => { }; restore: () => void = () => { }; @StorageProp('tall') tall: number = 2400; pane: boolean = false; close?: () => void;
  @State about: About | null = null; @State sizes: Sizes | null = null; @State hash: Hashes | null = null; @State hashing: boolean = false; @State mode: number = 0; @State deep: boolean = false; private here: boolean = true;
  aboutToAppear(): void { Door.ask<About>({ do: 'about', path: this.file.path }).then((a) => { this.about = a; this.mode = a.mode; }).catch((e: Error) => this.say(why(e))); if (this.file.folder) { Door.task<Sizes>({ do: '', what: 'size', path: this.file.path }, () => this.here).then((s) => { this.sizes = s; }).catch(() => { }); } }
  aboutToDisappear(): void { this.here = false; }
  say(t: ResourceStr): void { this.getUIContext().getPromptAction().showToast({ message: t, duration: 2500 }); }
  sum(): void { if (this.hashing) { return; } this.hashing = true; Door.task<Hashes>({ do: '', what: 'hash', path: this.file.path }, () => this.here).then((h) => { this.hash = h; }).catch((e: Error) => this.say(why(e))).finally(() => { this.hashing = false; }); }
  set(): void { const q = this.deep ? Door.task<Object>({ do: '', what: 'modes', path: this.file.path, mode: this.mode }) : Door.ask<Object>({ do: 'mode', path: this.file.path, mode: this.mode }); q.then(() => { if (this.about) { this.about.mode = this.mode; this.about = this.about; } this.say($r('app.string.saved')); this.changed(); }).catch((e: Error) => this.say(why(e))); }
  @Builder bit(b: number) { Checkbox().select(((this.mode >> b) & 1) === 1).shape(CheckBoxShape.ROUNDED_SQUARE).selectedColor($r('app.color.accent')).onChange((on: boolean) => { this.mode = on ? this.mode | (1 << b) : this.mode & ~(1 << b); }) }
  @Builder who(name: Resource, at: number) { Row() { Text(name).fontSize(14).layoutWeight(2); ForEach([2, 1, 0], (i: number) => { Row() { this.bit(at + i) }.layoutWeight(1).justifyContent(FlexAlign.Center) }) }.width('100%').height(44) }
  build() {
    Scroll() { Column({ space: 14 }) {
      Row({ space: 14 }) { SymbolGlyph(look(this.file).symbol).fontSize(40).fontColor([look(this.file).color]); Text(this.file.name || '/').fontSize(20).fontWeight(FontWeight.Bold).layoutWeight(1).wordBreak(WordBreak.BREAK_ALL); if (this.close) { Round({ symbol: $r('sys.symbol.xmark'), say: $r('app.string.close'), tap: () => { if (this.close) { this.close(); } } }) } }.width('100%').padding({ left: 8, right: 0 })
      Card() {
        Fact({ name: $r('app.string.where'), value: '/' + this.file.path })
        if (this.file.link) { Fact({ name: $r('app.string.leads_to'), value: this.file.link }) }
        Fact({ name: $r('app.string.size'), value: this.file.folder ? (this.sizes ? size(this.sizes.bytes) : '…') : `${size(this.file.size)} (${this.file.size} B)` })
        if (this.file.folder) { Fact({ name: $r('app.string.inside'), value: this.sizes ? $r('app.string.inside_n', this.sizes.files, this.sizes.folders) : '…' }) }
        Fact({ name: $r('app.string.time'), value: day(this.file.time), last: this.file.folder && !this.about?.shared })
        if (this.about?.shared) { Fact({ name: $r('app.string.shared'), value: $r('app.string.shared_note'), last: this.file.folder }) }
        if (!this.file.folder) { if (this.hash) { Fact({ name: 'MD5', value: this.hash.md5 }); Fact({ name: 'SHA-256', value: this.hash.sha, last: true }) } else { Fact({ name: 'MD5 / SHA-256', value: this.hashing ? '…' : $r('app.string.work_out'), last: true, tap: () => this.sum() }) } }
      }
      if (this.about) { Card() { Column() {
        Row() { Text($r('app.string.mode')).fontSize(16).fontWeight(FontWeight.Medium).layoutWeight(1); Text(`${octal(this.mode)}  ${rights(this.mode)}`).fontSize(13).fontColor($r('sys.color.font_secondary')) }.width('100%').height(40)
        Row() { Text('').layoutWeight(2); ForEach([$r('app.string.can_read'), $r('app.string.can_write'), $r('app.string.can_run')], (s: Resource) => { Text(s).fontSize(12).fontColor($r('sys.color.font_secondary')).layoutWeight(1).textAlign(TextAlign.Center) }) }.width('100%')
        this.who($r('app.string.owner'), 6); this.who($r('app.string.group'), 3); this.who($r('app.string.others'), 0)
        if (this.file.folder) { Row() { Text($r('app.string.deep')).fontSize(14).layoutWeight(1); Toggle({ type: ToggleType.Switch, isOn: $$this.deep }).selectedColor($r('app.color.accent')) }.width('100%').height(48) }
        if (this.mode !== this.about.mode || this.deep) { Wide({ full: true, text: $r('app.string.save'), strong: true, tap: () => this.set() }).margin({ top: 8, bottom: 8 }) }
      }.padding({ left: 16, right: 16, top: 8, bottom: 8 }) } }
      if (this.file.changed) { Card() { Item({ symbol: $r('sys.symbol.arrow_counterclockwise'), title: $r('app.string.restore'), tap: () => this.restore() }) } }
    }.padding({ left: 16, right: 16, top: 20, bottom: 36 }) }.scrollBar(BarState.Off).width('100%').align(Alignment.Top).edgeEffect(EdgeEffect.Spring).constraintSize({ maxHeight: this.pane ? '100%' : this.getUIContext().px2vp(this.tall) * .8 })
  }
}

/** An app: where its things are, one tap away. */
@Component export struct AppDetails {
  app: App = { bundle: '', name: '', icon: '', system: false }; go: (p: string) => void = () => { }; start: () => void = () => { }; remove: () => void = () => { }; @State homes: Homes | null = null; @State wrong: ResourceStr = ''; @StorageProp('tall') tall: number = 2400; pane: boolean = false; close?: () => void;
  aboutToAppear(): void { Door.ask<Homes>({ do: 'homes', bundle: this.app.bundle }).then((h) => { this.homes = h; }).catch((e: Error) => { this.wrong = why(e); }); }
  title(k: string): ResourceStr { const n = k.charAt(k.length - 1); switch (k.replace(/\d$/, '')) { case 'base': return n === '2' ? $r('app.string.h_data') : $r('app.string.h_data_n', `EL${n}`); case 'database': return n === '2' ? $r('app.string.h_db') : $r('app.string.h_db_n', `EL${n}`); case 'shared': return $r('app.string.h_shared'); case 'log': return $r('app.string.h_log'); default: return $r('app.string.h_package'); } }
  ink(k: string): Resource { return k.startsWith('database') ? $r('app.color.k_table') : k === 'package' ? $r('app.color.k_pack') : k === 'log' ? $r('app.color.k_text') : k === 'shared' ? $r('app.color.k_media') : $r('app.color.k_folder'); }
  sign(k: string): Resource { return k.startsWith('database') ? $r('sys.symbol.archivebox') : k === 'package' ? $r('sys.symbol.cube_and_arrow_down') : k === 'log' ? $r('sys.symbol.doc_text_fill') : k === 'shared' ? $r('sys.symbol.share') : $r('sys.symbol.folder_fill'); }
  build() {
    Scroll() { Column({ space: 14 }) {
      Row({ space: 14 }) { if (this.app.icon) { Image(Door.uri(this.app.icon)).width(56).height(56).borderRadius(14).draggable(false) } Column({ space: 3 }) { Text(this.app.name).fontSize(20).fontWeight(FontWeight.Bold); Text(this.app.bundle + (this.homes?.version ? `\n${this.homes.version}` : '')).fontSize(12).fontColor($r('sys.color.font_secondary')).copyOption(CopyOptions.LocalDevice).wordBreak(WordBreak.BREAK_ALL) }.alignItems(HorizontalAlign.Start).layoutWeight(1) }.width('100%').padding({ left: 8, right: 8 })
      Row({ space: 12 }) { Wide({ full: true, text: $r('app.string.open'), strong: true, tap: () => this.start() }).layoutWeight(1); Wide({ full: true, text: $r('app.string.uninstall'), bad: true, tap: () => this.remove() }).layoutWeight(1) }.width('100%')
      if (this.homes) { Card() { ForEach(this.homes.folders, (h: Home, i: number) => { Item({ symbol: this.sign(h.kind), color: this.ink(h.kind), title: this.title(h.kind), note: '/' + h.path, more: true, last: i === (this.homes?.folders.length ?? 0) - 1, tap: () => this.go(h.path) }) }, (h: Home) => h.path) } }
      else if (this.wrong) { Text(this.wrong).fontSize(14).fontColor($r('sys.color.font_secondary')).padding(24) } else { LoadingProgress().width(40).height(40).margin(24).color($r('app.color.accent')) }
    }.padding({ left: 16, right: 16, top: 20, bottom: 36 }) }.scrollBar(BarState.Off).width('100%').align(Alignment.Top).edgeEffect(EdgeEffect.Spring).constraintSize({ maxHeight: this.pane ? '100%' : this.getUIContext().px2vp(this.tall) * .8 })
  }
}
