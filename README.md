# Singulo

> **このブランチは Fabric 1.21.1 版です。**　ビルドと導入は [fabric/](fabric/README.md) を参照してください。
> ベータ版のため、新しいワールドで遊び、こまめにバックアップしてください。
> ルートの `src/` と Gradle は、移植元の NeoForge 版です。

[日本語](docs/player/ja.md) · [English](docs/player/en.md) · [简体中文](docs/player/zh-cn.md) · [繁體中文](docs/player/zh-tw.md) · [한국어](docs/player/ko-kr.md) · [レシピ一覧](docs/recipes/README.md)

**熱電発電から始めて、回転ブラックホールを運用し、最後は宇宙をひとつ生み出す工業modです。**
Minecraft 1.21.1（NeoForge、Fabric はベータ版）、1.20.1（Forge / NeoForge）、26.1.2（NeoForge）向け。旧文明の遺構で記録や部品を回収し、工場で復元・加工して、極低温・量子・時間・特異点の技術へ進みます。物理学を題材にしたゲームで、現実の物理を完全に再現するシミュレーターではありません。

## 対応バージョン / Minecraft versions

Minecraft と MOD ローダーに合うファイルのうち、いちばん新しい版を選んでください。

Choose the newest file that matches your Minecraft version and mod loader.

| Minecraft | ローダー / Loader | Java | ソース / Source | ダウンロード / Download |
| --- | --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.256+ | 21 | [1.21.1](https://github.com/GenichiMaruo/Singulo/tree/1.21.1) | [1.21.1N](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.21.1&gameVersionTypeId=6) |
| 1.21.1 | Fabric Loader 0.16.14+ / Fabric API（ベータ版 / Beta） | 21 | [1.21.1-fabric](https://github.com/GenichiMaruo/Singulo/tree/1.21.1-fabric) | [1.21.1-Fabric](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.21.1&gameVersionTypeId=4) |
| 1.20.1 | Forge 47.4.26+ | 17 | [1.20.1](https://github.com/GenichiMaruo/Singulo/tree/1.20.1) | [1.20.1F](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.20.1&gameVersionTypeId=1) |
| 1.20.1 | NeoForge 47.1.106+ | 17 | [1.20.1](https://github.com/GenichiMaruo/Singulo/tree/1.20.1) | [1.20.1N](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.20.1&gameVersionTypeId=6) |
| 26.1.2 | NeoForge 26.1.2.126+ | 25 | [26.1.2](https://github.com/GenichiMaruo/Singulo/tree/26.1.2) | [26.1.2N](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=26.1.2&gameVersionTypeId=6) |

1.21.1 の Forge 版は [0.8.1](https://github.com/GenichiMaruo/Singulo/tree/v0.8.1) が最終版です。[旧版のダウンロード](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.21.1&gameVersionTypeId=1)（Forge 52.1.20+ / Java 21）。

Forge support for Minecraft 1.21.1 ended with 0.8.1. Minecraft 1.20.1 still supports both Forge and NeoForge.

配布JARは、Minecraft版・ローダーごとに1本のファイル `Singulo-<版>-<Minecraft><ローダー>.jar` です。0.26.0からはJavaだけで動作し、ネイティブライブラリを含みません（0.24.0〜0.25.xはRustによる高速化を同梱していました）。ローダーの記号は `N = NeoForge`、`F = Forge`、`-Fabric = Fabric` です。通常のアップデートには、使用中のMinecraftとローダーに合うファイルを選んでください。送信済みの0.24.0はCurseForgeの表示名にのみ `-native` が付く例外です。配布JARは [CurseForgeの全配布ファイル / All files](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all) からダウンロードしてください。[GitHub Releases](https://github.com/GenichiMaruo/Singulo/releases) では変更履歴を確認できます。

## 何ができる？

- **工場を育てる** — 温度差で発電し、素材の焼成・圧縮・電解から超伝導や量子部品の生産へ進む、5段階の技術体系。
- **大型装置を組む** — 冷却塔、粒子加速器、縮退圧縮炉などを専用部品で建造。ホロ投影機が形と不足する部品を案内します。
- **工場と拠点の間を運ぶ** — 4段階の液体パイプで液体や気体を配管できます。離れた拠点にはドローンで梱包箱や液体カプセルを送り、ワームホールの両端に航路標識を置けば次元をまたいで中継できます。
- **遺構を探索する** — 7種類の遺構があります。地表観測拠点で記録を回収し、研究棟で探索コンパスを調整すると、封鎖培養施設と地下アンドロイド研究所を探せます。研究所では統括AI「ファウンドリ」、最終実験施設ではホライズン・ウォーデン、最深部の沈んだ炉心区画ではエルゴ球の大蛇、研究所の奥の機体格納庫では九尾が待ち受けます。6体の番人には覚醒した姿で再挑戦できます。
- **ブラックホールを運用する** — Pリアクターの点火、燃料供給、質量・スピンの管理で発電し、副産物を回収。
- **重力と時空を使う** — 重力操作の道具、拠点を守るシールド、対応装置の時間加速、チャンクローダー、遠隔拠点間で電力・アイテム・液体をつなぐワームホール。
- **宇宙を生む** — 最終目標の「創世炉」で、ブラックホールの電力から宇宙をひとつ生み出します。生まれた銀河は夜空に昇り、炉はその後、電力から物を作り出す質量生成ができるようになります。
- **アンドロイドと戦い、仲間にする** — 遺構のアンドロイドやボスを倒して設計メモリを集め、組立ステーションで自分のアンドロイドを印刷。近接・射撃・放電・支援など、戦い方の違う11種類がいます。迎撃・徘徊・追従を選び、装備や名前も付けられます。
- **アンドロイドに作業を頼む** — 作業指令台で製作・加工・採掘を注文し、手順カードで農作業や装置の操作も任せられます。プログラムカードに Python に似た書き方で動きを書くこともできます。在庫やレッドストーンで注文を自動化でき、流体搬送用のタンクや装飾も付けられます。
- **建築と採掘を任せる** — 作った建物を建築スキャナーで記録し、アンドロイドに整地から再建まで任せられます。露天採掘ステーションは、広い範囲を段々に掘り下げます。
- **拠点を守る** — 誘引ビーコンで遺構の部隊を呼び、アンドロイドと砲台で波を防いで報酬を得ます。始めるかどうかは自分で決められます。
- **見張りと空を作る** — 監視カメラの映像をモニターや携帯端末で確認。人工空パネルを並べると、地下にも空や全天球カメラの景色を広げられます。
- **みんなで挑む** — ボスは挑戦者の人数に合わせて強くなり、全員の攻撃がそれぞれ通ります。報酬は戦いが始まったときの人数ぶん。

**Singulo** is a technology mod for Minecraft 1.21.1 (NeoForge, and Fabric in beta), 1.20.1 (Forge or NeoForge), and 26.1.2 (NeoForge). Build a factory, recover lost technology from guarded ruins, and progress from thermoelectric generators to a rotating black hole reactor. Late-game tools add gravity control, shields, time fields and wormhole logistics, ruin androids can be defeated and rebuilt as your own to craft, build, mine and defend your base, and the final goal, the Genesis Engine, uses a black hole's power to create a universe. Start with the [English manual](docs/player/en.md).

## ドキュメント

- [遊び方・開発資料の入口](docs/README.md)
- [日本語](docs/player/ja.md) · [English](docs/player/en.md) · [简体中文](docs/player/zh-cn.md) · [繁體中文](docs/player/zh-tw.md) · [한국어](docs/player/ko-kr.md)
- [画像付きレシピ](docs/recipes/README.md)
- [Modパック向けの機械性能・電力・ボス難易度の設定](docs/development/pack-balance.md)
- [Modパック向けのレシピ調整とサンプル](docs/development/recipe-packs.md)
- [1.0.0の変更と確認](docs/1.0.0/README.md) · [過去の版の資料](docs/README.md) · [課題](issue.md)

## 作者を支援する

Singulo を気に入ってもらえたら、[Ko-fi](https://ko-fi.com/graycat9) から支援できます。ゲーム内では、ハンドブックの右上の「作者を支援」から開けます。

## 開発するには

Java 21を用意し、対象ブランチを確認してください。Minecraft 1.20.1は別ブランチ`1.20.1`で管理します。

```sh
bash ./gradlew build
bash ./gradlew runClient
```

生成元・実装時の条件は[開発ガイド](docs/development/README.md)、短い再検証と全体検査は[テスト手順](docs/development/testing.md)、配布は[公開手順](docs/development/releasing.md)を参照してください。

独自の触媒・機械やアンドロイドの連携端末を追加する方法は、[アドオン開発ガイド](docs/development/addon-api.md)にまとめています。
