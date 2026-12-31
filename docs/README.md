# ドキュメント案内

現在の開発は **1.0.1 / Minecraft 1.21.1 / NeoForge**。

| 目的 | 読むもの |
|---|---|
| 1.0.1の修正を確かめる | [消去を断る相手](1.0.1/README.md) |
| 1.0.0の変更を確かめる | [アンドロイドの装飾と服・装置の音・タービン・作業指令台・観戦モード](1.0.0/README.md) |
| RC3の描画を確かめる | [輸送ドローンの梱包箱と仮設ホログラム足場](1.0.0-rc3/README.md) |
| RC2の設備と動作を試す | [不具合の確認と負荷の測定](1.0.0-rc2/audit.md) · [修正とテストの対応表](1.0.0-rc2/audit-index.md) |
| RC2の見た目を確かめる | [モブの動きとブロックの描画](1.0.0-rc2/README.md) |
| RC1を遊んで確かめる | [変更一覧と確認手順](1.0.0-rc1/README.md) · [電力と原料の計算](1.0.0-rc1/power.md) · [レシピの見直し](1.0.0-rc1/recipes.md) |
| 遊び方 | [日本語](player/ja.md) · [English](player/en.md) · [简体中文](player/zh-cn.md) · [繁體中文](player/zh-tw.md) · [한국어](player/ko-kr.md) |
| 実際の材料・製作場所 | [生成されたレシピ一覧](recipes/README.md)。実効値はサーバー設定・データパックでも変わる |
| 機械性能・電力・ボスの難易度を変更する | [設定例・範囲・大量加工の仕組み](development/pack-balance.md) |
| Modパックのレシピを調整する | [材料・液体量・出来高・組立配置の変更とサンプル](development/recipe-packs.md) |
| コードを変更する | [開発ガイド](development/README.md) → [テスト手順](development/testing.md) |
| アドオンを作る | [環境設定・公開API・Javaコード例](development/addon-api.md) |
| 0.13.0の変更・根拠・検証 | [0.13.0資料の目次](0.13.0/README.md)。最新版は[バランス調整](0.13.0/balance-adjustment.md) |
| 残る課題と対応済み項目 | [issue.md](../issue.md) |
| 支援者の登録 | [支援者名簿](development/supporters.md) |
| 配布 | [公開手順](development/releasing.md)、[CurseForge説明](curseforge/description.md)、[登録情報](curseforge/listing.md) |
| 紹介動画（トレーラー） | [撮影・編集の手順](trailer/README.md)、[YouTubeのタイトル・説明・サムネイル・ショート](trailer/youtube.md)、[Xの文面](trailer/x.md) |
| 過去の経緯 | [履歴の要点](history.md)、[公開済み変更履歴](curseforge/) |

## 配置と維持

- `player/`: 現行のプレイヤー向け説明。機能変更時は5言語を同期する。
- `development/`: ビルド・生成・検査・運用の現行手順。
- `0.13.0/`: この版で作成した調査・修正・検証資料をすべて保存。変更前の資料と調整後の結果を区別する。
- `recipes/`: `tools/gen_data.py`から生成する一覧と画像。手で数値を修正しない。
- `trailer/`: 紹介動画の絵コンテ・自動撮影・編集の手順と、YouTubeに載せる文面。撮影の道具は`tools/trailer/`（通常のビルドに入らない）。
- `curseforge/`: 公開用説明と版ごとの正式な変更履歴。公開ワークフローがファイル名を参照するため、版別ファイルは保持する。
- `history.md`: 過去の設計・レビューから引き継ぐ要点。元の詳しい記録はGit履歴で確認できる。

古い全体設計・初期レシピ表・完了済みの過去レビューは履歴へ集約した。現行仕様の説明、現在の課題、検証時点の記録を同じ文書へ追記し続けない。

## 0.14.0

- [0.14.0資料の目次](0.14.0/README.md)・[変更履歴](curseforge/changelog-0.14.0.md)
- [ドローン輸送](0.14.0/drone-logistics.md)
- [アンドロイド連携・空き箱循環・検証](0.14.0/android-drone-integration.md)

## 0.14.1

- [Issue #52の照明互換性調査・修正](0.14.1/issue-52.md)・[変更履歴](curseforge/changelog-0.14.1.md)

## 0.15.0 / 0.15.1

- [0.15.0資料の目次](0.15.0/README.md)・[降着ジェット鍛造炉](0.15.0/accretion-jet-forge.md)
- [0.15.1の重力レンズ](0.15.1/lensing.md)
- 変更履歴: [0.15.0](curseforge/changelog-0.15.0.md)・[0.15.1](curseforge/changelog-0.15.1.md)

## 0.16.0

- [宇宙設備・ワームホール縫合の実装](0.16.0/implementation.md)・[液体パイプ](0.16.0/fluid-pipe.md)・[変更履歴](curseforge/changelog-0.16.0.md)

## 0.17.0

- [液体輸送とコラプサー材の使い道](0.17.0/README.md)・[変更履歴](curseforge/changelog-0.17.0.md)

## 0.17.1

- [鍛造炉のブラックホールがジェットの手前に出る](0.17.1/README.md)・[変更履歴](curseforge/changelog-0.17.1.md)

## 0.18.0

- [アンドロイドの装飾（5つの枠と10種類の追加）](0.18.0/README.md)・[変更履歴](curseforge/changelog-0.18.0.md)

## 0.19.0

- [アドオン連携 API](0.19.0/android-integration.md)・[独立したクラフト依頼](0.19.0/android-escrow.md)・[変更履歴](curseforge/changelog-0.19.0.md)

## 0.20.0

- [変更履歴](curseforge/changelog-0.20.0.md)

## 0.21.0 / 0.21.1

- [装置の様子・工場モニター・銀河のやりこみ](0.21.0/README.md)・[変更履歴](curseforge/changelog-0.21.0.md)
- [0.21.1の変更履歴](curseforge/changelog-0.21.1.md)

## 0.22.0

- [刀型アンドロイド「ルージュ」](0.22.0/README.md)・[変更履歴](curseforge/changelog-0.22.0.md)

## 0.23.0 / 0.23.2

- [地表観測拠点の地面・旧遺構の再構築・放電型アンドロイド「エクレール」・建材](0.23.0/README.md)・[変更履歴](curseforge/changelog-0.23.0.md)
- [0.23.2の変更履歴](curseforge/changelog-0.23.2.md)

## 0.24.0

- [ブラックホール爆弾のブラックホールの消去耐性](0.24.0/README.md)・[アンドロイドのプログラム](0.24.0/programming.md)・[機体格納庫と新ボス](0.24.0/hangar-boss.md)
- [効果音の変更一覧](0.24.0/sound-changes.md)・[変更履歴](curseforge/changelog-0.24.0.md)
- [0.24.1の変更履歴](curseforge/changelog-0.24.1.md)

## 0.25.0

- [拠点防衛戦の始め方、部隊、報酬と防衛設備](0.25.0/base-defense.md)
- [アンドロイド用のガラスの塀を重ねたときの境目](0.25.0/README.md)・[変更履歴](curseforge/changelog-0.25.0.md)
- [0.25.1：降着ジェット鍛造炉のジェットと雲の描画順](development/jet-cloud-ordering-0.25.1.md)

## 0.26.0

- [追加要素（Phase 1〜6）](0.26.0/README.md): 建て直しの注文、防衛記録、対空砲台、支援型アンドロイドほか。・[変更履歴](curseforge/changelog-0.26.0.md)
- [CurseForgeの自動審査に通る配布構成と、ドローン経路探索・ジェット鍛造炉のJava高速化](0.26.0/safe-distribution.md)

## 0.27.0

- [防衛戦の降下ポッド「装甲柩」、組立ステーションの装甲板の欄と外からの投入、砲台の動き、雲が光を貫通しない描き方、制御ターミナルの表示、施設転写機、防衛の演出](0.27.0/README.md)

## 0.28.0

- [建築スキャナーでの記録と再建、アンドロイドによる整地・地中掘削と自動建設、仮設ホログラム足場とドローンの空輸](0.28.0/README.md)・[変更履歴](curseforge/changelog-0.28.0.md)

## 0.29.0

- [アンドロイドによる露天採掘と、作業ステーションのモジュール](0.29.0/README.md)
- [ブラックホール爆弾のプラズマ](0.29.0/README.md#ブラックホール爆弾のプラズマ)
- [設置型ブラックホール爆弾](0.29.0/README.md#設置型ブラックホール爆弾)
- [変更履歴](curseforge/changelog-0.29.0.md)

## 0.30.0

- [封印コンテナの効果音](0.30.0/README.md#封印コンテナの効果音)
- [設置型ブラックホール爆弾が壊すブロック](0.30.0/README.md#設置型ブラックホール爆弾)
- [防音パネルと人工空パネル](0.30.0/README.md#防音パネルと人工空パネル)
- [監視カメラと全天球カメラ](0.30.0/README.md#監視カメラと全天球カメラ)

## 0.30.1

- [人工太陽光とサーバー負荷の対応](0.30.1/README.md)・[変更履歴](curseforge/changelog-0.30.1.md)

## 1.0.0-rc1

- [変更履歴](curseforge/changelog-1.0.0-rc1.md)
- [初めての工房から創世までの確認手順](1.0.0-rc1/README.md)
- [燃料供給、送電、並列鍛造と質量生成の計算](1.0.0-rc1/power.md)
- [終盤の装置の製作場所・段階・組み立て電力の見直し](1.0.0-rc1/recipes.md)

## 1.0.0-rc2

- [変更履歴](curseforge/changelog-1.0.0-rc2.md)
- [設備の動作確認、負荷の測定とテスト結果](1.0.0-rc2/audit.md)
- [修正・コミットと回帰テストの対応表](1.0.0-rc2/audit-index.md)
- [モブの動きとブロックの描画](1.0.0-rc2/README.md)

## 1.0.0-rc3

- [変更履歴](curseforge/changelog-1.0.0-rc3.md)
- [輸送ドローンの梱包箱と仮設ホログラム足場](1.0.0-rc3/README.md)

## 1.0.0（開発中）

- [変更履歴](curseforge/changelog-1.0.0.md)
- [アンドロイドの装飾と服・装置の音・タービン・作業指令台・観戦モード](1.0.0/README.md)
