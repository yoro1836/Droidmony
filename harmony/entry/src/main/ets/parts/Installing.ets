import { uiMaterial } from '@kit.ArkUI';
import { Door, Pack, Packs, Way, size, Started, why } from './Door';
import { Back, Card, glass, Item, Wide } from './Glass';

/** Choosing packages, looking into them, and the installation: a sheet over all pages. */
export class Install {
  /** Files of data/ that are packages. */
  static take(f: string[]): void { AppStorage.setOrCreate('packages', f); }
  static async pick(c: UIContext): Promise<void> {
    try { const f = await Door.choose(20, ['.hap,.hsp,.app']); if (f.length === 0) { return; } AppStorage.setOrCreate('packages', f); } catch (e) { c.getPromptAction().showToast({ message: why(e as Error) }); }
  }
}
@Component export struct Installing {
  @StorageLink('packages') @Watch('look') files: string[] = []; @StorageLink('installed') installed: number = 0; @State open: boolean = false; @StorageProp('tall') tall: number = 2400; @StorageProp('wide') wide: number = 0; @State packs: Pack[] = []; @State wrong: ResourceStr = ''; @State grant: boolean = true; @State p: Way | null = null; private turn: number = 0;
  aboutToAppear(): void { Back.add(() => { if (!this.open) { return false; } if (!this.busy()) { this.open = false; } return true; }); }
  busy(): boolean { return this.p !== null && !this.p.done && !this.p.error; }
  async look(): Promise<void> {
    if (this.files.length === 0) { return; } const t = ++this.turn; this.packs = []; this.wrong = ''; this.p = null; this.grant = true; this.open = true;
    try { const p = await Door.ask<Packs>({ do: 'inspect', files: this.files }, 120); if (t === this.turn) { this.packs = p.packages; } } catch (e) { if (t === this.turn) { this.wrong = why(e as Error); } }
  }
  async go(): Promise<void> {
    const good = this.files.filter((_f: string, i: number) => !this.packs[i].error); this.p = { step: 0, whole: 0, detail: '', error: '', done: false };
    try { const s = await Door.ask<Started>({ do: 'install', files: good, grant: this.grant }); while (this.busy()) { await new Promise<void>((ok) => { setTimeout(ok, 250); }); this.p = await Door.ask<Way>({ do: 'job', job: s.job }); } }
    catch (e) { this.p = { step: 0, whole: 0, detail: '', error: (e as Error).message || '?', done: false }; }
    if (this.p?.done) { this.installed++; }
  }
  leave(): void { this.turn++; for (const f of this.files) { Door.drop(f); } this.files = []; this.open = false; }

  @Builder sheet() {
    Scroll() {
      Column({ space: 14 }) {
        Text($r('app.string.install')).fontSize(22).fontWeight(FontWeight.Bold).width('100%').padding({ left: 8 })
        if (this.wrong) { this.said($r('sys.symbol.xmark_circle_fill'), $r('app.color.warn'), $r('app.string.failed'), this.wrong) }
        else if (this.packs.length === 0) { Column({ space: 14 }) { LoadingProgress().width(44).height(44).color($r('app.color.accent')); Text($r('app.string.reading')).fontSize(14).fontColor($r('sys.color.font_secondary')) }.padding(32) }
        else if (this.p?.done) { this.said($r('sys.symbol.checkmark_circle_fill'), $r('app.color.good'), $r('app.string.installed'), this.packs.filter((x: Pack) => !x.error).map((x: Pack) => x.bundle).join('\n')) }
        else if (this.p?.error) { this.said($r('sys.symbol.xmark_circle_fill'), $r('app.color.warn'), $r('app.string.failed'), this.p.error) }
        else {
          Card() { ForEach(this.packs, (x: Pack, i: number) => { Item({ symbol: x.error ? $r('sys.symbol.xmark_circle') : $r('sys.symbol.cube_and_arrow_down'), color: x.error ? $r('app.color.warn') : $r('app.color.accent'), title: Door.shown(x.name), note: x.error ? x.error : `${x.bundle}\n${size(x.size)}`, mark: x.error ? '' : x.signed ? $r('app.string.signed') : '', last: i === this.packs.length - 1 }) }, (x: Pack) => x.name) }
          if (this.packs.some((x: Pack) => !x.error && !x.signed)) { Text($r('app.string.unsigned')).fontSize(13).fontColor($r('sys.color.font_secondary')).width('100%').padding({ left: 8, right: 8 }) }
          if (this.wants().length > 0) {
            Card() {
              Column({ space: 6 }) { Text($r('app.string.permissions')).fontSize(14).fontWeight(FontWeight.Medium).width('100%'); Text(this.wants().join('\n')).fontSize(12).fontColor($r('sys.color.font_secondary')).width('100%').maxLines(12).textOverflow({ overflow: TextOverflow.Ellipsis }) }.padding(16)
              if (this.packs.some((x: Pack) => !x.signed)) { Row() { Text($r('app.string.grant')).fontSize(15).layoutWeight(1); Toggle({ type: ToggleType.Switch, isOn: $$this.grant }).selectedColor($r('app.color.accent')) }.width('100%').padding({ left: 16, right: 16, bottom: 14 }) }
            }
          }
          if (this.busy()) { Column({ space: 10 }) { Progress({ value: (this.p?.whole ?? 0) * 100, total: 100, type: ProgressType.Capsule }).width('100%').height(10).color($r('app.color.accent')); Text([$r('app.string.step_0'), $r('app.string.step_1'), $r('app.string.step_2'), $r('app.string.step_3')][this.p?.step ?? 0]).fontSize(13).fontColor($r('sys.color.font_secondary')) }.width('100%').padding({ left: 8, right: 8, top: 8 }) }
        }
        Row({ space: 12 }) {
          Wide({ full: true, text: this.p?.done || this.p?.error || this.wrong ? $r('app.string.close') : $r('app.string.cancel'), on: !this.busy(), tap: () => { this.open = false; } }).layoutWeight(1)
          if (!this.p && !this.wrong && this.packs.length > 0) { Wide({ full: true, text: $r('app.string.do_install'), symbol: $r('sys.symbol.cube_and_arrow_down'), strong: true, on: this.packs.some((x: Pack) => !x.error), tap: () => { this.go(); } }).layoutWeight(1) }
        }.width('100%').margin({ top: 6 })
      }.padding({ left: 16, right: 16, top: 20, bottom: 36 })
    }.scrollBar(BarState.Off).constraintSize({ maxHeight: this.getUIContext().px2vp(this.tall) * .8 })
  }
  wants(): string[] { const s = new Set<string>(); this.packs.forEach((x: Pack) => { x.permissions.forEach((y: string) => { s.add(y.replace('ohos.permission.', '')); }); }); return Array.from(s); }
  @Builder said(symbol: Resource, color: Resource, title: ResourceStr, note: ResourceStr) { Column({ space: 10 }) { SymbolGlyph(symbol).fontSize(56).fontColor([color]); Text(title).fontSize(18).fontWeight(FontWeight.Bold); Text(note).fontSize(13).fontColor($r('sys.color.font_secondary')).textAlign(TextAlign.Center).copyOption(CopyOptions.LocalDevice) }.width('100%').padding(20) }
  build() { Column().width(0).height(0).bindSheet($$this.open, this.sheet(), { height: SheetSize.FIT_CONTENT, showClose: false, dragBar: true, enableOutsideInteractive: false, preferType: this.wide > 0 ? SheetType.CENTER : SheetType.BOTTOM, backgroundColor: Color.Transparent, systemMaterial: glass(uiMaterial.ImmersiveStyle.THICK), onWillDismiss: (d: DismissSheetAction) => { if (!this.busy()) { d.dismiss(); } }, onDisappear: () => this.leave() }) }
}
