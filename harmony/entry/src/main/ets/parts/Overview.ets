import { LengthMetrics } from '@kit.ArkUI';
import { Changes, Door, Hello, size, why } from './Door';
import { Card, glass, Item, Tile } from './Glass';
import { Install } from './Installing';
import { visit } from './Kinds';

@Component export struct Overview {
  @Prop hello: Hello; @State changed: number = -1; @StorageProp('wide') wide: number = 0; @StorageProp('top') top: number = 0; @StorageLink('page') page: number = 0; @StorageLink('changes') list: boolean = false; @StorageProp('touched') @Watch('look') touched: number = 0;
  aboutToAppear(): void { this.look(); }
  look(): void { Door.ask<Changes>({ do: 'changes' }).then((c) => { this.changed = c.files.length; }).catch(() => { }); }
  restart(): void {
    this.getUIContext().showAlertDialog({ title: $r('app.string.restart'), message: $r('app.string.restart_ask'), autoCancel: true, systemMaterial: glass(),
      primaryButton: { value: $r('app.string.cancel'), action: () => { } }, secondaryButton: { value: $r('app.string.restart'), fontColor: $r('app.color.warn'), action: () => { Door.ask<Object>({ do: 'restart' }).catch((e: Error) => { this.getUIContext().getPromptAction().showToast({ message: why(e) }); }); } } });
  }
  build() {
    Scroll() {
      Column({ space: 14 }) {
        Row({ space: 16 }) {
          Image($r('app.media.app_icon')).width(64).height(64).borderRadius(16).draggable(false)
          Column({ space: 2 }) { Text(this.hello.container).fontSize(26).fontWeight(FontWeight.Bold).fontColor($r('sys.color.font_primary')).maxLines(2); Text($r('app.string.running_in', this.hello.droidmony)).fontSize(13).fontColor($r('sys.color.font_secondary')) }.alignItems(HorizontalAlign.Start).layoutWeight(1)
        }.width('100%').padding({ left: 8, right: 8, top: 16, bottom: 8 })
        Flex({ wrap: FlexWrap.NoWrap, direction: this.wide > 0 ? FlexDirection.Row : FlexDirection.Column, space: { main: LengthMetrics.vp(12) } }) {
          Row({ space: 12 }) {
            Tile({ symbol: $r('sys.symbol.cube_and_arrow_down'), color: $r('app.color.k_pack'), title: $r('app.string.install'), note: 'HAP / HSP / APP', tap: () => { Install.pick(this.getUIContext()); } })
            Tile({ symbol: $r('sys.symbol.folder_fill'), color: $r('app.color.k_folder'), title: $r('app.string.p_data'), tap: () => visit('data/app/el2/100/base', 0) })
          }.flexGrow(1).flexBasis(this.wide > 0 ? 0 : 'auto')
          Row({ space: 12 }) {
            Tile({ symbol: $r('sys.symbol.gearshape'), color: $r('app.color.k_text'), title: $r('app.string.browse'), tap: () => visit('system', 0) })
            Tile({ symbol: $r('sys.symbol.arrow_counterclockwise_clock'), color: $r('app.color.k_table'), title: $r('app.string.changes'), note: this.changed > 0 ? $r('app.string.changes_some', this.changed) : this.changed === 0 ? $r('app.string.changes_none') : '…', tap: () => { if (this.changed > 0) { this.list = true; this.page = 2; } } })
          }.flexGrow(1).flexBasis(this.wide > 0 ? 0 : 'auto')
        }.width('100%')
        Flex({ direction: this.wide > 0 ? FlexDirection.Row : FlexDirection.Column, space: { main: LengthMetrics.vp(14) } }) {
          Column() { Card() { Column() { this.fact($r('app.string.system'), this.hello.system || '-', false); this.fact($r('app.string.android'), this.hello.android, false); this.fact($r('app.string.free'), size(this.hello.free), true) }.padding({ left: 16, right: 16 }) } }.flexGrow(1).flexBasis(this.wide > 0 ? 0 : 'auto')
          Column() { Card() { Item({ symbol: $r('sys.symbol.power'), title: $r('app.string.restart'), note: $r('app.string.restart_note'), color: $r('app.color.warn'), tap: () => this.restart() }) } }.flexGrow(1).flexBasis(this.wide > 0 ? 0 : 'auto')
        }.width('100%')
      }.padding({ left: 16, right: 16, bottom: 140 }).constraintSize({ maxWidth: this.wide > 0 ? 1080 : 640 })
    }.width('100%').height('100%').align(Alignment.Top).scrollBar(BarState.Off).edgeEffect(EdgeEffect.Spring).padding({ top: this.getUIContext().px2vp(this.top) })
  }
  @Builder fact(name: Resource, value: string, last: boolean) { Row({ space: 16 }) { Text(name).fontSize(15).fontColor($r('sys.color.font_primary')); Text(value).fontSize(14).fontColor($r('sys.color.font_secondary')).textAlign(TextAlign.End).layoutWeight(1) }.width('100%').constraintSize({ minHeight: 48 }).padding({ top: 8, bottom: 8 }); if (!last) { Divider().color($r('app.color.line')) } }
}
