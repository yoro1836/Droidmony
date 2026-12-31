import { SymbolGlyphModifier, uiMaterial } from '@kit.ArkUI';

/** HarmonyOS' immersive material. Where a device has none, the plain colour below it stays. */
export function glass(style: uiMaterial.ImmersiveStyle = uiMaterial.ImmersiveStyle.THIN, touch: boolean = false, color?: ResourceColor): uiMaterial.Material | undefined {
  return uiMaterial.isImmersiveMaterialSupported() ? new uiMaterial.ImmersiveMaterial({ style: style, interactive: touch, applyShadow: touch, materialColor: color, lightEffect: touch ? {} : null }) : undefined;
}

@Component export struct Card {
  @BuilderParam content: () => void;
  build() { Column() { this.content() }.width('100%').borderRadius(24).clip(true).backgroundColor($r('app.color.card')) }
}

/** A picture on a coloured square. */
@Component export struct Sign {
  @Prop symbol: Resource = $r('sys.symbol.folder'); @Prop color: ResourceColor = $r('app.color.accent'); @Prop side: number = 40;
  build() { Stack() { SymbolGlyph(this.symbol).fontSize(this.side * .55).fontColor([$r('app.color.on_badge')]) }.width(this.side).height(this.side).borderRadius(this.side * .3).backgroundColor(this.color) }
}
/** A field of the first page. */
@Component export struct Tile {
  @Prop symbol: Resource = $r('sys.symbol.folder'); @Prop color: ResourceColor = $r('app.color.accent'); @Prop title: ResourceStr = ''; @Prop note: ResourceStr = ''; tap: () => void = () => { };
  build() {
    Column({ space: 4 }) {
      Sign({ symbol: this.symbol, color: this.color }); Blank()
      Text(this.title).fontSize(16).fontWeight(FontWeight.Medium).fontColor($r('sys.color.font_primary')).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis })
      if (this.note) { Text(this.note).fontSize(12).fontColor($r('sys.color.font_secondary')).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis }) }
    }.alignItems(HorizontalAlign.Start).layoutWeight(1).height(148).padding(16).borderRadius(24).backgroundColor($r('app.color.card')).clickEffect({ level: ClickEffectLevel.MIDDLE }).accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON).onClick(() => this.tap())
  }
}
/** What a page shows when it has nothing to list. */
@Component export struct Empty {
  @Prop symbol: Resource = $r('sys.symbol.folder'); @Prop text: ResourceStr = '';
  build() { Column({ space: 14 }) { SymbolGlyph(this.symbol).fontSize(56).fontColor([$r('sys.color.icon_tertiary')]); Text(this.text).fontSize(15).fontColor($r('sys.color.font_secondary')).textAlign(TextAlign.Center) }.width('100%').padding({ left: 32, right: 32, top: 96 }) }
}
/** A button of the bar for several files. */
@Component export struct Tool {
  @Prop symbol: Resource = $r('sys.symbol.folder'); @Prop name: ResourceStr = ''; @Prop on: boolean = true; @Prop bad: boolean = false; tap: () => void = () => { };
  build() { Column({ space: 3 }) { SymbolGlyph(this.symbol).fontSize(24).fontColor([this.bad ? $r('app.color.warn') : $r('sys.color.icon_primary')]); Text(this.name).fontSize(11).fontColor(this.bad ? $r('app.color.warn') : $r('sys.color.font_primary')).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }) }.layoutWeight(1).height(52).justifyContent(FlexAlign.Center).opacity(this.on ? 1 : .35).clickEffect({ level: ClickEffectLevel.LIGHT }).accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON).onClick(() => { if (this.on) { this.tap(); } }) }
}

/** A line of a card. */
@Component export struct Item {
  @Prop symbol: Resource = $r('sys.symbol.folder'); @Prop picture: string = ''; @Prop title: ResourceStr = ''; @Prop note: ResourceStr = ''; @Prop mark: ResourceStr = ''; @Prop more: boolean = false; @Prop last: boolean = true; @Prop color: ResourceColor = $r('app.color.accent');
  tap?: () => void; hold?: () => void;
  build() {
    Column() {
      Row({ space: 14 }) {
        if (this.picture) { Image(this.picture).width(40).height(40).borderRadius(10).draggable(false) }
        else { Sign({ symbol: this.symbol, color: this.color }) }
        Column({ space: 2 }) {
          Text(this.title).fontSize(16).fontWeight(FontWeight.Medium).fontColor($r('sys.color.font_primary')).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis }).wordBreak(WordBreak.BREAK_ALL)
          if (this.note) { Text(this.note).fontSize(13).fontColor($r('sys.color.font_secondary')).maxLines(4).textOverflow({ overflow: TextOverflow.Ellipsis }) }
        }.alignItems(HorizontalAlign.Start).layoutWeight(1)
        if (this.mark) { Text(this.mark).fontSize(11).fontWeight(FontWeight.Medium).fontColor($r('app.color.accent')).padding({ left: 8, right: 8, top: 3, bottom: 3 }).borderRadius(10).backgroundColor($r('app.color.tint')) }
        if (this.more) { SymbolGlyph($r('sys.symbol.chevron_right')).fontSize(18).fontColor([$r('sys.color.icon_tertiary')]) }
      }.width('100%').constraintSize({ minHeight: 64 }).padding({ left: 16, right: 16, top: 10, bottom: 10 })
      if (!this.last) { Divider().color($r('app.color.line')).margin({ left: 70, right: 16 }) }
    }.width('100%').stateStyles({ pressed: { .backgroundColor($r('app.color.line')) }, normal: { .backgroundColor(Color.Transparent) } })
      .onClick(() => { if (this.tap) { this.tap(); } }).gesture(LongPressGesture().onAction(() => { if (this.hold) { this.hold(); } })).accessibilityRole(this.tap ? AccessibilityRoleType.BUTTON : AccessibilityRoleType.ROLE_NONE)
  }
}

/** A round button of glass. */
@Component export struct Round {
  @Prop symbol: Resource = $r('sys.symbol.plus'); say: ResourceStr = ''; @Prop on: boolean = true; tap: () => void = () => { };
  build() {
    Button({ type: ButtonType.Circle, stateEffect: true }) { SymbolGlyph(this.symbol).fontSize(22).fontColor([this.on ? $r('sys.color.icon_primary') : $r('sys.color.icon_tertiary')]) }.width(44).height(44)
      .backgroundColor($r('app.color.card')).systemMaterial(glass(uiMaterial.ImmersiveStyle.REGULAR, true)).accessibilityText(this.say as string).onClick(() => { if (this.on) { this.tap(); } })
  }
}
/** A wide one. `strong`: the one that does what the page is for. */
@Component export struct Wide {
  @Prop text: ResourceStr = ''; @Prop symbol: Resource | undefined = undefined; @Prop strong: boolean = false; @Prop on: boolean = true; @Prop bad: boolean = false; @Prop full: boolean = false; tap: () => void = () => { };
  build() {
    Button({ type: ButtonType.Capsule, stateEffect: true }) { Row({ space: 8 }) { if (this.symbol) { SymbolGlyph(this.symbol).fontSize(20).fontColor([this.ink()]) } Text(this.text).fontSize(16).fontWeight(FontWeight.Medium).fontColor(this.ink()).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis }) }.padding({ left: 16, right: 16 }) }
      .height(48).width(this.full ? '100%' : 'auto').opacity(this.on ? 1 : .5).backgroundColor(this.strong ? $r('app.color.accent') : $r('app.color.card')).systemMaterial(glass(uiMaterial.ImmersiveStyle.REGULAR, true, this.strong ? $r('app.color.accent') : undefined)).onClick(() => { if (this.on) { this.tap(); } })
  }
  ink(): ResourceColor { return this.strong ? $r('app.color.on_accent') : this.bad ? $r('app.color.warn') : $r('sys.color.font_primary'); }
}
@Component export struct Head {
  @Prop title: ResourceStr = ''; @Prop note: ResourceStr = '';
  build() { Column({ space: 2 }) { Text(this.title).fontSize(30).fontWeight(FontWeight.Bold).fontColor($r('sys.color.font_primary')); if (this.note) { Text(this.note).fontSize(14).fontColor($r('sys.color.font_secondary')) } }.alignItems(HorizontalAlign.Start).width('100%').padding({ left: 8, right: 8, top: 12, bottom: 4 }) }
}
export function tab(of: Resource, on: Resource, name: Resource): BottomTabBarStyle { return new BottomTabBarStyle({ normal: new SymbolGlyphModifier(of), selected: new SymbolGlyphModifier(on) }, name); }
/** What the back gesture does first, the last one first. False: nothing to do. */
export class Back { private static all: (() => boolean)[] = []; /** Gives what takes it away again. */ static add(f: () => boolean): () => void { Back.all.push(f); return () => { Back.all = Back.all.filter((x) => x !== f); }; } static go(): boolean { for (let i = Back.all.length - 1; i >= 0; i--) { if (Back.all[i]()) { return true; } } return false; } }
