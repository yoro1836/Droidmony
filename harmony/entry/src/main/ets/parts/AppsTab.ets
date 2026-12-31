import { SymbolGlyphModifier, uiMaterial } from '@kit.ArkUI';
import { About, App, Apps, Door, Said, why } from './Door';
import { Card, Empty, glass, Head, Item, Round } from './Glass';
import { Install } from './Installing';
import { AppDetails } from './Details';
import { Known, visit } from './Kinds';

@Component export struct AppsTab {
  @State all: App[] = []; @State find: string = ''; @State every: number = 0; @State busy: boolean = true; @State wrong: ResourceStr = ''; @StorageProp('top') top: number = 0; @StorageProp('installed') @Watch('look') installed: number = 0; @State one: App | null = null; @StorageProp('wide') @Watch('turned') wide: number = 0; @State open: boolean = false;
  aboutToAppear(): void { this.look(); }
  look(): void { this.busy = true; this.wrong = ''; Door.ask<Apps>({ do: 'apps' }, 60).then((a) => { this.all = a.apps; Known.keep(a.apps); }).catch((e: Error) => { this.wrong = why(e); }).finally(() => { this.busy = false; }); }
  shown(): App[] { const f = this.find.trim().toLowerCase(); return this.all.filter((a: App) => (this.every === 1 || !a.system) && (a.name.toLowerCase().includes(f) || a.bundle.toLowerCase().includes(f))); }
  say(t: ResourceStr): void { this.getUIContext().getPromptAction().showToast({ message: t, duration: 3000 }); }
  start(a: App): void { Door.ask<Said>({ do: 'open', bundle: a.bundle }).then((r) => { if (!r.text.includes('successfully')) { this.say(r.text.split('\n')[0]); } }).catch((e: Error) => { this.say(why(e)); }); }
  remove(a: App): void {
    this.getUIContext().showAlertDialog({ title: a.name, message: $r('app.string.uninstall_ask'), autoCancel: true, systemMaterial: glass(), primaryButton: { value: $r('app.string.cancel'), action: () => { } },
      secondaryButton: { value: $r('app.string.uninstall'), fontColor: $r('app.color.warn'), action: () => { Door.ask<Said>({ do: 'remove', bundle: a.bundle }, 90).then((r) => { this.say(r.text.includes('successfully') ? $r('app.string.done') : r.text); this.look(); }).catch((e: Error) => { this.say(why(e)); }); } } });
  }
  /** Shows a folder on the page for files. */
  go(p: string): void { this.open = false; visit(p, 1); }
  /** Straight to the app's data. An app that was never opened may have none; then its other folders are offered. */
  data(a: App): void { const p = 'data/app/el2/100/base/' + a.bundle; Door.ask<About>({ do: 'about', path: p }).then(() => { this.go(p); }).catch(() => { this.about(a); }); }
  about(a: App): void { this.one = a; this.open = this.wide === 0; }
  turned(): void { if (this.wide > 0) { this.open = false; } }
  @Builder sheet() { if (this.one) { this.details(this.one, this.wide > 0) } }
  @Builder details(a: App, pane: boolean) { AppDetails({ app: a, pane: pane, go: (p: string) => this.go(p), start: () => { if (this.one) { this.start(this.one); } }, remove: () => { this.open = false; if (this.one) { this.remove(this.one); } } }) }
  @Builder menu(a: App) { Menu() { MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.arrow_right')), content: $r('app.string.open') }).onClick(() => this.start(a)); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.folder')), content: $r('app.string.h_data') }).onClick(() => this.data(a)); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.cube_and_arrow_down')), content: $r('app.string.h_package') }).onClick(() => this.go('data/app/el1/bundle/public/' + a.bundle)); MenuItem({ symbolStartIcon: new SymbolGlyphModifier($r('sys.symbol.trash')), content: $r('app.string.uninstall') }).contentFontColor($r('app.color.warn')).onClick(() => this.remove(a)) } }
  build() {
    Row() {
    Column() {
      Row({ space: 10 }) { Head({ title: $r('app.string.apps') }).layoutWeight(1); Round({ symbol: $r('sys.symbol.arrow_clockwise'), say: $r('app.string.again'), on: !this.busy, tap: () => this.look() }); Round({ symbol: $r('sys.symbol.plus'), say: $r('app.string.install'), tap: () => { Install.pick(this.getUIContext()); } }) }.width('100%').padding({ right: 4 })
      Search({ value: $$this.find, placeholder: $r('app.string.search') }).width('100%').height(44).margin({ top: 8 }).backgroundColor($r('app.color.card')).systemMaterial(glass())
      Row() { this.choice($r('app.string.added'), 0); this.choice($r('app.string.all'), 1) }.width('100%').height(40).margin({ top: 10, bottom: 12 }).padding(3).borderRadius(20).backgroundColor($r('app.color.card')).systemMaterial(glass())
      if (this.busy && this.all.length === 0) { LoadingProgress().width(48).height(48).margin(48).color($r('app.color.accent')) }
      else {
        Scroll() { Column() {
          if (this.shown().length === 0) { Empty({ symbol: $r('sys.symbol.square_grid_2x2'), text: this.wrong ? this.wrong : $r('app.string.nothing') }) }
          else { Card() { ForEach(this.shown(), (a: App, i: number) => { Row() { Item({ picture: a.icon ? Door.uri(a.icon) : '', symbol: $r('sys.symbol.square_grid_2x2'), title: a.name, note: a.bundle, last: i === this.shown().length - 1, tap: () => this.about(a) }).layoutWeight(1); Button({ type: ButtonType.Circle }) { SymbolGlyph($r('sys.symbol.folder')).fontSize(22).fontColor([$r('app.color.accent')]) }.width(44).height(44).margin({ right: 10 }).backgroundColor(Color.Transparent).accessibilityText($r('app.string.h_data')).onClick(() => this.data(a)) }.backgroundColor(this.wide > 0 && this.one?.bundle === a.bundle ? $r('app.color.tint') : Color.Transparent).hoverEffect(HoverEffect.Highlight).bindContextMenu(this.menu(a), ResponseType.LongPress, { systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) }).bindContextMenu(this.menu(a), ResponseType.RightClick, { systemMaterial: glass(uiMaterial.ImmersiveStyle.REGULAR) }) }, (a: App, i: number) => `${a.bundle}/${a.name}/${i === this.shown().length - 1}`) } }
        }.padding({ bottom: 140 }) }.layoutWeight(1).align(Alignment.Top).scrollBar(BarState.Off).edgeEffect(EdgeEffect.Spring)
      }
    }.layoutWeight(this.wide === 2 ? 2 : 1).height('100%').padding({ left: 16, right: 16, top: this.getUIContext().px2vp(this.top) })
      if (this.wide > 0) { Column() { if (this.one) { ForEach([this.one], (a: App) => { this.details(a, true) }, (a: App) => a.bundle) } else { Empty({ symbol: $r('sys.symbol.square_grid_2x2'), text: $r('app.string.choose_app') }) } }.layoutWeight(this.wide === 2 ? 3 : 1).height('100%').padding({ top: this.getUIContext().px2vp(this.top) }) }
    }.width('100%').height('100%')
      .bindSheet($$this.open, this.sheet(), { height: SheetSize.FIT_CONTENT, showClose: false, dragBar: true, enableOutsideInteractive: false, backgroundColor: $r('app.color.ground') })
  }
  @Builder choice(t: Resource, n: number) { Text(t).fontSize(14).fontWeight(this.every === n ? FontWeight.Bold : FontWeight.Regular).fontColor(this.every === n ? $r('app.color.on_accent') : $r('sys.color.font_primary')).textAlign(TextAlign.Center).layoutWeight(1).height('100%').borderRadius(17).backgroundColor(this.every === n ? $r('app.color.accent') : Color.Transparent).onClick(() => { this.every = n; }) }
}
