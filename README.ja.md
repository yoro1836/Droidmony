<p align="center">
  <img src="docs/header.svg" alt="Droidmony" width="880">
</p>

<p align="center">
  HarmonyOSをAndroidスマホで動かすアプリです。rootも仮想マシンも使いません。
</p>

<p align="center">
  <a href="#はじめかた">はじめかた</a> ·
  <a href="#仕組み">仕組み</a> ·
  <a href="docs/building.md">ビルド</a> ·
  <a href="README.md">English</a> ·
  <a href="README.zh.md">简体中文</a>
</p>

---

Droidmonyは、HUAWEI純正のHarmonyOSをAndroidスマホで起動します。プログラムはスマホのCPUで直接動き、カーネルの役目はDroidmonyのランタイムが引き受けます。Pura 70 Pro+、MateBook Pro、MatePad Air、Mate X7のファームウェアを動かせます。

> **開発中です。** 動かない機能や表示の不具合が残っています。Snapdragon搭載スマホに対応しています。Mali・ImmortalisのGPUは試験中です（[一覧](docs/mali.md)）。

## できること

- **複数のコンテナ。** スマホ用とデスクトップ用のHarmonyOSを並べて、アプリもデータも別々に持てます。
- **GPU描画。** 画面、ガラス表現、WebGLをスマホのGPUで描きます。120Hzの画面にも対応しています。
- **音、カメラ、センサー、位置情報。** HarmonyOSから、Androidのスピーカー、マイク、カメラ、フラッシュライト、振動、モーションセンサー、位置情報を使えます。
- **Androidと連動。** ネットワーク、SIMの状態、電池、画面の明るさ、時計、タイムゾーンはAndroidに合わせて変わります。
- **`.hap` をインストール。** 未署名でも、Droidmonyがスマホ上で署名して入れます。
- **システムの編集。** 型番やシリアル番号を変えたり、rootシェルやログ、HUAWEI純正のリカバリーを開いたりできます。
- **3本指メニュー。** 上からスワイプすると、PC配列のキーボード、パフォーマンス表示、電源メニューが出ます。画面上のボタンでも開けます。

## 未対応・これから

これから取り組みたいものです。順番は決めていません。協力も歓迎します。

- **その他のGPU。** Xclipseは実験的対応で実機未検証です。PowerVRとG57・G68・G77・G78などの古いMaliは未対応です（[一覧](docs/mali.md)）。
- **AppGalleryからのダウンロード、Petal Maps、DroiTong（卓易通）。** AppGalleryやPetal Mapsのオンライン地図タイル・検索はHUAWEIの実機だけが持つハードウェア証明書を求められるため使えません（[理由](docs/appgallery.ja.md)）。HUAWEI IDのログインはでき、未暗号化の `.hap` ファイルはDroidmonyからインストール可能で、地図はWeb版やサードパーティ製アプリを利用できます。**DroiTong（卓易通）** は同じ検証に加えてHUAWEIカーネル級のAndroid互換コンテナ（`anco_hmos`）に依存しており、Android上のコンテナ内でさらにAndroidを入れ子起動することは非対応です（Droidmonyも体験の最適化に全力を尽くしましたが、APKはホスト側のAndroidに直接インストールしてください）。
- **通話とSMS。** SIMの状態は表示されますが、HarmonyOSから電話やSMSは使えません。
- **Bluetooth、NFC。**
- **指紋認証。**
- **USB。** USB端子につないだ機器は、HarmonyOSからは見えません。キーボードとマウスだけは、Android経由で使えます。デバッグはWi-Fi経由だけで、まだ十分に試していません。
- **スリープ中のアラーム。** HarmonyOSからAndroidのスリープを解除できません。
- **HarmonyOS内からのシステム更新。** 正しく更新できるかどうかは、まだ確認していません。
- **カメラの撮影モード。** ポートレート、夜景、プロの各モードで撮っても、通常の写真と同じ仕上がりになります。
- **HDR。** オンにできますが、まだ試験中です。
- **複数コンテナの同時起動。** コンテナはいくつでも作れますが、動かせるのは1つずつです。
- **ほかの機種のファームウェア。** Pura 70 Pro+、MateBook Pro、MatePad Air、Mate X7以外は試していません。

## 仕組み

HarmonyOSのプロセスは、1つずつがアプリの中の普通のLinuxプロセスとして動きます。Androidのカーネルに無い機能や、アプリには許されないシステムコールは、Droidmonyのランタイムが代わりに処理します。

描画はMesaのTurnip（Adreno）、PanVK（Mali）、または実験的なRADV（Xclipse）にHarmonyOS用の層を重ねて、スマホのGPUに渡します。画面、タッチ、音、動画、カメラ、センサー、振動、Wi-Fi、SIMは専用のドライバがAndroidにつなぎます。

詳しくは [docs/how-it-works.md](docs/how-it-works.md)（英語）へ。

## はじめかた

1. [リリース](https://github.com/NarYuki/Droidmony/releases/latest)からAPKをダウンロードして、インストールします。[自分でビルド](docs/building.md)することもできます。
2. Droidmonyを開き、初回セットアップで電池とプロセス数の制限を外します。HarmonyOSは100個以上のプロセスを使います。
3. コンテナを作ります。ファームウェアはアプリがHUAWEIのサーバーからダウンロードします（7GB、デスクトップは12GB）。手持ちのアップデートファイルも使えます。
4. 起動して、初期設定を進めます。

Android 12以降、カーネル4.19以上が必要です。コンテナの作成には13GB、デスクトップは22GBの空き容量が必要です。

## 参加する

不具合、要望、スマホでの動作報告は[issue](https://github.com/NarYuki/Droidmony/issues/new/choose)へ、質問は[Discussions](https://github.com/NarYuki/Droidmony/discussions)へお願いします。プルリクエストの送り方は[CONTRIBUTING.ja.md](CONTRIBUTING.ja.md)にあります。アプリの翻訳も受け付けています（[翻訳のしかた](docs/translating.ja.md)）。脆弱性は[非公開で報告](SECURITY.md#セキュリティ)してください。

## 権利表記

Droidmonyは独立したプロジェクトで、HuaweiやGoogleとは関係ありません。HarmonyOS、HUAWEI、Pura、MateBook、AppGalleryはHuaweiの商標、AndroidはGoogle LLCの商標です。このリポジトリにHUAWEIのファームウェアは含まれていません。

アイコンのドロイドは、Googleが作成・公開したAndroidロボットを改変したもので、[クリエイティブ・コモンズ 表示3.0](https://creativecommons.org/licenses/by/3.0/)に従って使っています。

## ライセンス

[AGPL-3.0](LICENSE)。他の人の成果物はそれぞれのライセンスに従います（[THIRD_PARTY.md](THIRD_PARTY.md)）。

## 謝辞

Droidmonyは[iDroid](https://github.com/tiann/iDroid)に着想を得ました。心から感謝いたします。

Mali GPUへの移植は[adamk324](https://github.com/adamk324)によるものです。MesaのPanVKと、Armのカーネルドライバ向けの[panvk-kbase-android](https://github.com/zenithblue-oss/panvk-kbase-android)のパッチを土台にしています。

オプションの特権ブリッジ（システムレベルのWLANスキャンや切り替えなど）はRikkaAppsの[Shizuku-API](https://github.com/RikkaApps/Shizuku-API)を使用し、[HSSkyBoy/Shizuku](https://github.com/HSSkyBoy/Shizuku)を設計基準および推奨バージョンとしています。

## スターの推移

<a href="https://www.star-history.com/?repos=NarYuki%2FDroidmony&type=date&legend=top-left">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=NarYuki/Droidmony&type=date&legend=top-left&theme=dark">
    <img alt="Droidmonyのスターの推移" src="https://api.star-history.com/chart?repos=NarYuki/Droidmony&type=date&legend=top-left" width="640">
  </picture>
</a>
