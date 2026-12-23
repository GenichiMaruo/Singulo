# Singulo

[日本語](docs/player/ja.md) · [English](docs/player/en.md) · [简体中文](docs/player/zh-cn.md) · [繁體中文](docs/player/zh-tw.md) · [한국어](docs/player/ko-kr.md) · [レシピ一覧](docs/recipes/README.md)

**熱電発電から始めて、回転ブラックホールを運用し、最後は宇宙をひとつ生み出す工業modです。**
Minecraft 1.21.1（NeoForge）と 1.20.1（Forge / NeoForge）向け。旧文明の遺構で記録や部品を回収し、工場で復元・加工して、極低温・量子・時間・特異点の技術へ進みます。物理学を題材にしたゲームで、現実の物理を完全に再現するシミュレーターではありません。

## 対応バージョン / Minecraft versions

Minecraft と MOD ローダーに合うファイルのうち、いちばん新しい版を選んでください。

Choose the newest file that matches your Minecraft version and mod loader.

| Minecraft | ローダー / Loader | Java | ソース / Source | ダウンロード / Download |
| --- | --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.256+ | 21 | [1.21.1](https://github.com/GenichiMaruo/Singulo/tree/1.21.1) | [1.21.1N](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.21.1&gameVersionTypeId=6) |
| 1.20.1 | Forge 47.4.26+ | 17 | [1.20.1](https://github.com/GenichiMaruo/Singulo/tree/1.20.1) | [1.20.1F](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.20.1&gameVersionTypeId=1) |
| 1.20.1 | NeoForge 47.1.106+ | 17 | [1.20.1](https://github.com/GenichiMaruo/Singulo/tree/1.20.1) | [1.20.1N](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.20.1&gameVersionTypeId=6) |
| 26.1.2 | NeoForge 26.1.2.126+ | 25 | [26.1.2](https://github.com/GenichiMaruo/Singulo/tree/26.1.2) | [26.1.2N](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=26.1.2&gameVersionTypeId=6) |

1.21.1 の Forge 版は [0.8.1](https://github.com/GenichiMaruo/Singulo/tree/v0.8.1) が最終版です。[旧版のダウンロード](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all?version=1.21.1&gameVersionTypeId=1)（Forge 52.1.20+ / Java 21）。

ファイル名は `Singulo-<版>-<Minecraft><ローダー>` で、末尾は `N = NeoForge`、`F = Forge` です。[全配布ファイル / All files](https://www.curseforge.com/minecraft/mc-mods/singulo/files/all) からも選べます。配布用JARはCurseForgeからダウンロードしてください。GitHub Releasesには変更履歴と配布先へのリンクのみを掲載します。
Download mod JARs from CurseForge. GitHub Releases contain release notes and a link to CurseForge only.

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

**Singulo** is a technology mod for Minecraft 1.21.1 (NeoForge), 1.20.1 (Forge or NeoForge), and 26.1.2 (NeoForge). Build a factory, recover lost technology from guarded ruins, and progress from thermoelectric generators to a rotating black hole reactor. Late-game tools add gravity control, shields, time fields and wormhole logistics, ruin androids can be defeated and rebuilt as your own to craft, build, mine and defend your base, and the final goal, the Genesis Engine, uses a black hole's power to create a universe. Start with the [English manual](docs/player/en.md).

- [日本語の説明書](docs/player/ja.md) — 初期手順、進行、装置、探索、危険とよくあるつまずき。
- [English manual](docs/player/en.md) — The same player guide in English.
- [简体中文](docs/player/zh-cn.md) / [繁體中文](docs/player/zh-tw.md) / [한국어](docs/player/ko-kr.md) — ゲーム内翻訳と各言語の説明書。
- [画像付きレシピ一覧](docs/recipes/README.md) — 材料や製作工程を調べるときに。
- [説明と実装の照合記録](docs/0.13.0/README.md) — 修正したずれと、確認に使った実装。

- [遊び方・開発資料の入口](docs/README.md)
- [日本語](docs/player/ja.md) · [English](docs/player/en.md) · [简体中文](docs/player/zh-cn.md) · [繁體中文](docs/player/zh-tw.md) · [한국어](docs/player/ko-kr.md)
- [画像付きレシピ](docs/recipes/README.md)
- [Modパック向けの機械性能・電力・ボス難易度の設定](docs/development/pack-balance.md)
- [Modパック向けのレシピ調整とサンプル](docs/development/recipe-packs.md)
- [1.0.0-rc1の変更と確認](docs/1.0.0-rc1/README.md) · [過去の版の資料](docs/README.md) · [課題](issue.md)

## 作者を支援する

Singulo を気に入ってもらえたら、[Ko-fi](https://ko-fi.com/graycat9) から支援できます。ゲーム内では、ハンドブックの右上の「作者を支援」から開けます。

## 開発するには

この `1.20.1` ブランチは Forge / NeoForge の共通ソースです。Gradleの実行にはJDK 21、Minecraftのコンパイル・実行にはJDK 17を使用します。JDK 17はGradleのツールチェーンでも取得できます。

```sh
# Forge
./gradlew -Ploader=forge build
./gradlew -Ploader=forge runClient
./gradlew -Ploader=forge runGameTestServer

# NeoForge（-Ploaderを省略した場合の既定値）
./gradlew -Ploader=neoforge build
./gradlew -Ploader=neoforge runClient
./gradlew -Ploader=neoforge runGameTestServer
```

WindowsのPowerShellでは `./gradlew.bat` を使います。JARは `build/forge/libs/*F.jar` と `build/neoforge/libs/*N.jar`、テスト結果は各 `build/<loader>/gametest/` に出力します。開発用ワールドは `run/<loader>/` に分離しています。

両ローダーの依存バージョンは `gradle.properties` の `forge_version` / `neoforge_version` で管理します。共通ソース・レシピ・翻訳への変更は、両ローダーでCIを通してから統合してください。[統合構成・検証・公開手順](docs/0.13.0/port-1.20.1.md)も参照してください。

| 場所 | 内容 |
| --- | --- |
| `src/main/java/` | mod本体とGameTest |
| `tools/recipes.py`, `tools/config_spec.py`, `tools/ids.py` | レシピ・設定・登録名の生成元 |
| `tools/guide.py`, `tools/descriptions.py` | ゲーム内ハンドブックとアイテム説明の生成元 |
| `tools/gen_data.py` | 検証後に `src/generated/` とレシピ画像を再生成 |
| `src/generated/` | 生成物。変更は生成元で行う |
| `docs/player/ja.md`, `docs/player/en.md` | 日本語・英語のプレイヤー向け説明書 |

```sh
uv run --no-project --python 3.12 --with pillow tools/gen_data.py
uv run --no-project --python 3.12 tools/check_models.py
```

`gen_data.py` は生成ディレクトリを作り直します。生成物への手修正は残りません。レシピと設定はサーバー設定・データパックによって変わるため、説明書の数値は既定値です。

生成元・実装時の条件は[開発ガイド](docs/development/README.md)、短い再検証と全体検査は[テスト手順](docs/development/testing.md)、配布は[公開手順](docs/development/releasing.md)を参照してください。

独自の触媒・機械やアンドロイドの連携端末を追加する方法は、[アドオン開発ガイド](docs/development/addon-api.md)にまとめています。
