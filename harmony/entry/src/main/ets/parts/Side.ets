import { LengthMetrics, uiMaterial } from '@kit.ArkUI';
import { glass } from './Glass';
import { Known, leaf, Place, PLACES, visit } from './Kinds';

@Component struct SideLine {
  @Prop symbol: Resource; @Prop color: ResourceColor; @Prop name: ResourceStr; @Prop on: boolean; @Prop slim: boolean = false; tap: () => void = () => { };
  build() {
    Flex({ direction: this.slim ? FlexDirection.Column : FlexDirection.Row, alignItems: ItemAlign.Center, justifyContent: this.slim ? FlexAlign.Center : FlexAlign.Start, space: { main: LengthMetrics.vp(this.slim ? 4 : 12) } }) {
      SymbolGlyph(this.symbol).fontSize(this.slim ? 24 : 20).fontColor([this.on ? $r('app.color.accent') : this.color]).flexShrink(0)
      Text(this.name).fontSize(this.slim ? 11 : 15).fontWeight(this.on ? FontWeight.Medium : FontWeight.Regular).fontColor(this.on ? $r('app.color.accent') : $r('sys.color.font_primary')).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis })
    }.width('100%').height(this.slim ? 60 : 42).padding({ left: this.slim ? 4 : 14, right: this.slim ? 4 : 10 }).borderRadius(this.slim ? 18 : 14).backgroundColor(this.on ? $r('app.color.tint') : Color.Transparent).hoverEffect(HoverEffect.Highlight).accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON).onClick(() => this.tap())
  }
}
/** What stands beside the pages of a wide window: the pages alone on a foldable, on a tablet and a PC also the folders worth a direct way. */
@Component export struct Side {
  @StorageLink('page') page: number = 0; @StorageProp('wide') wide: number = 0; @StorageProp('top') top: number = 0; @StorageProp('below') below: number = 0; @StorageProp('marks') marks: string[] = []; @StorageProp('here') here: string = ''; @StorageLink('changes') changes: boolean = false; @StorageProp('known') known: number = 0;
  on(p: string): boolean { return this.page === 2 && !this.changes && this.here === p; }
  @Builder pages(slim: boolean) {
    SideLine({ symbol: $r('sys.symbol.house'), color: $r('sys.color.icon_primary'), name: $r('app.string.home'), on: this.page === 0, slim: slim, tap: () => { this.page = 0; } }); SideLine({ symbol: $r('sys.symbol.square_grid_2x2'), color: $r('sys.color.icon_primary'), name: $r('app.string.apps'), on: this.page === 1, slim: slim, tap: () => { this.page = 1; } })
    if (slim) { SideLine({ symbol: $r('sys.symbol.folder'), color: $r('sys.color.icon_primary'), name: $r('app.string.files'), on: this.page === 2, slim: true, tap: () => { this.page = 2; } }) }
  }
  @Builder group(n: Resource) { Text(n).fontSize(12).fontWeight(FontWeight.Medium).fontColor($r('sys.color.font_secondary')).width('100%').padding({ left: 14, top: 16, bottom: 6 }) }
  build() {
    Column() { Column() {
      if (this.wide === 1) { Column({ space: 6 }) { this.pages(true) }.width('100%').height('100%').justifyContent(FlexAlign.Center).padding(8) }
      else { Scroll() { Column({ space: 2 }) {
        Row({ space: 10 }) { Image($r('app.media.app_icon')).width(32).height(32).borderRadius(8).draggable(false); Text($r('app.string.label')).fontSize(17).fontWeight(FontWeight.Bold).maxLines(1) }.width('100%').height(52).padding({ left: 10 })
        this.pages(false)
        if (this.marks.length > 0) { this.group($r('app.string.marks')); ForEach(this.marks, (p: string) => { SideLine({ symbol: $r('sys.symbol.star_fill'), color: $r('app.color.k_pack'), name: leaf(p) ? (Known.of(leaf(p))?.name ?? leaf(p)) : '/', on: this.on(p), tap: () => visit(p, this.page) }) }, (p: string) => `${this.known}/${p}`) }
        this.group($r('app.string.files')); ForEach(PLACES, (p: Place) => { SideLine({ symbol: p.symbol, color: p.color, name: p.name, on: this.on(p.path), tap: () => visit(p.path, this.page) }) }, (p: Place) => p.path)
        SideLine({ symbol: $r('sys.symbol.arrow_counterclockwise_clock'), color: $r('app.color.k_table'), name: $r('app.string.changes'), on: this.page === 2 && this.changes, tap: () => { this.changes = true; this.page = 2; } })
      }.padding(8) }.width('100%').height('100%').align(Alignment.Top).scrollBar(BarState.Off).edgeEffect(EdgeEffect.Spring) }
    }.width('100%').layoutWeight(1).borderRadius(24).clip(true).backgroundColor($r('app.color.card')).systemMaterial(glass(uiMaterial.ImmersiveStyle.THICK))}.width(this.wide === 1 ? 96 : 256).height('100%').padding({ left: 12, top: this.getUIContext().px2vp(this.top) + 8, bottom: this.getUIContext().px2vp(this.below) + 12 })
  }
}
