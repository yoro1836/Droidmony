import { UIAbility } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';

/** The window reaches under the system's bars; how much they cover is kept for the pages. */
export default class EntryAbility extends UIAbility {
  onWindowStageCreate(stage: window.WindowStage): void {
    const w = stage.getMainWindowSync();
    const keep = (): void => {
      const top = w.getWindowAvoidArea(window.AvoidAreaType.TYPE_SYSTEM).topRect.height;
      const below = w.getWindowAvoidArea(window.AvoidAreaType.TYPE_NAVIGATION_INDICATOR).bottomRect.height;
      AppStorage.setOrCreate('top', top); AppStorage.setOrCreate('below', below); AppStorage.setOrCreate('tall', w.getWindowProperties().windowRect.height);
    };
    stage.loadContent('pages/Index', () => { w.setWindowLayoutFullScreen(true).then(keep, keep); });
    w.on('avoidAreaChange', keep); w.on('windowSizeChange', keep);
  }
}
