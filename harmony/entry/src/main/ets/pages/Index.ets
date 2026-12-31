import { common } from '@kit.AbilityKit';
import { HdsTabs, HdsTabsController, hdsMaterial } from '@kit.UIDesignKit';
import { Apps, Door, Hello } from '../parts/Door';
import { Known } from '../parts/Kinds';
import { Back, tab, Wide } from '../parts/Glass';
import { Overview } from '../parts/Overview';
import { AppsTab } from '../parts/AppsTab';
import { FilesTab } from '../parts/FilesTab';
import { Installing } from '../parts/Installing';
import { Side } from '../parts/Side';

PersistentStorage.persistProp<string[]>('marks', []); PersistentStorage.persistProp<string>('order', 'name'); PersistentStorage.persistProp<boolean>('down', false); PersistentStorage.persistProp<boolean>('hidden', true);

@Entry @Component struct Index {
  @State hello: Hello | null = null; @State failed: boolean = false; @StorageLink('page') page: number = 0; @StorageProp('top') top: number = 0;
  @StorageLink('wide') wide: number = 0; @StorageProp('full') full: boolean = false;
  private bar: HdsTabsController = new HdsTabsController();

  aboutToAppear(): void { Door.open(this.getUIContext().getHostContext() as common.UIAbilityContext); this.greet(); }
  greet(): void { this.failed = false; Door.ask<Hello>({ do: 'hello' }, 12).then((h) => { this.hello = h; Door.ask<Apps>({ do: 'apps' }, 60).then((a) => { Known.keep(a.apps); AppStorage.setOrCreate('known', a.apps.length); }).catch(() => { }); }).catch(() => { this.failed = true; }); }
  /** Without the bar below: beside the pages of a wide window stands one, and an opened file has the whole of a narrow one. */
  bare(): boolean { return this.wide > 0 || this.full; }
  onBackPress(): boolean { if (Back.go()) { return true; } if (this.page !== 0) { this.page = 0; return true; } return false; }

  build() {
    Stack() {
      if (this.hello) {
        Row() {
        if (this.wide > 0) { Side() }
        HdsTabs({ barPosition: BarPosition.End, controller: this.bar, index: this.page }) {
          TabContent() { Overview({ hello: this.hello }) }.tabBar(tab($r('sys.symbol.house'), $r('sys.symbol.house_fill'), $r('app.string.home')))
          TabContent() { AppsTab() }.tabBar(tab($r('sys.symbol.square_grid_2x2'), $r('sys.symbol.square_grid_2x2'), $r('app.string.apps')))
          TabContent() { FilesTab() }.tabBar(tab($r('sys.symbol.folder'), $r('sys.symbol.folder_fill'), $r('app.string.files')))
        }.layoutWeight(1).height('100%').scrollable(false).barOverlap(true).animationDuration(0).onChange((n: number) => { this.page = n; })
          .barFloatingStyle({ barBottomMargin: this.bare() ? -160 : 24, systemMaterialEffect: { materialType: hdsMaterial.MaterialType.IMMERSIVE, materialLevel: hdsMaterial.MaterialLevel.ADAPTIVE } })
        }.width('100%').height('100%')
        Installing()
      } else if (this.failed) {
        Column({ space: 14 }) {
          Image($r('app.media.app_icon')).width(88).height(88).borderRadius(22); Text($r('app.string.no_door')).fontSize(20).fontWeight(FontWeight.Bold).textAlign(TextAlign.Center); Text($r('app.string.no_door_note')).fontSize(14).fontColor($r('sys.color.font_secondary')).textAlign(TextAlign.Center)
          Wide({ text: $r('app.string.again'), symbol: $r('sys.symbol.arrow_clockwise'), strong: true, tap: () => this.greet() })
        }.padding(32).constraintSize({ maxWidth: 480 })
      } else { LoadingProgress().width(56).height(56).color($r('app.color.accent')) }
    }.width('100%').height('100%').backgroundColor($r('app.color.ground')).clip(true).onSizeChange((_: SizeOptions, s: SizeOptions) => { const w = s.width as number; if (w > 0) { this.wide = w < 600 ? 0 : w < 840 ? 1 : 2; } })
  }
}
