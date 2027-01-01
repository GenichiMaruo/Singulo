# Singulo 1.0.1（Minecraft 26.1.2）

1.0.0 の修正版。セーブデータ・レシピ・設定は 1.0.0 のまま。

- 消去を断る相手: 1.20.1・1.21.1・26.1.2 のすべてに入る。
- 移植漏れ: 1.21.1 の動きが 26.1.2 に入っていなかった所。26.1.2 だけの不具合。
- 1.20.1 には、カメラの向きによる描画の修正も入る。26.1.2 にその不具合はない。

## 移植漏れ

1.21.1 のコードと1つずつ比べて見つけた。どれも 1.21.1 の動きにそろえた。

| 場面 | 1.0.0 | 原因と直し方 |
|---|---|---|
| 襲撃の警備ドローン | 読み直すと襲撃を忘れ、普通のドローンとして残る | `raid` を保存して読み込む |
| `/singulo ruin hangar` | 候補に出るのに「知らない遺構」で失敗する | 機体格納庫は前室つきの型紙だけなので、それを使う（`SinguloCommands.ruinTemplate`） |

### 確認方法

GameTest: `raidDronesKeepTheirRaidAfterReload`、`everyRuinOfTheCommandHasItsTemplate`、`archivistForgetsAConsoleOutsideItsRoom`、`impactPanelCapacityCoversItsCharge`。

## 消去を断る相手

ほかの MOD には、ダメージ・死亡に加えて、削除（`remove`・`setRemoved`）とその通知（`onRemove`）まで取り消す実体がある。1.0.0 では2つの問題があった。

| 場面 | 1.0.0 | 1.0.1 |
|---|---|---|
| ブラックホールに触れた | 登録を直接外すのは、爆弾が敵対モブを消すときだけ。敵対しないモブ・弾・アイテムと、Pリアクター・はぐれブラックホール・ジェット鍛造炉に触れた相手はそのまま残る | どの飲み込みでも、断られたら登録を直接外す（`EventHorizon.force`） |
| チャンクの読み込みが終わった | 本体は削除の結果を確かめずに実体との連絡を切るので、登録だけが残る。あとで消えても外せず、近づくたびに `Fetching packet for removed entity`、読み込み直すと `UUID of added entity already exists` が出る | 断られて残った登録を外す（`RefusedUnloadMixin`）。断らない実体には何もしない |

登録の外し方は `EntityRegistration.release` にまとめてあり、本体が削除のときに行う後始末と同じ順にしてある。ほかの MOD のクラスや名前は使わない。

- プレイヤー、エンダードラゴン、Singulo の実体、中身を持つ相手（`Container`）は、断られたら従う。
- MOD が別に持っている本体から実体を作り直す相手は、消してもまた現れる。ブラックホールが開いている間は、現れるたびに消える。

GameTest は `RefusedRemovalGameTests`（断る実体のまね）。実物での確認は 1.20.1 で行った。The Trial Monolith 1.4.10（Forge）を開発用サーバーに入れて試した。2種類のモノリスと、消去耐性を付けた弾・モブ・アイテムは、4通りの消し方（`erase`・`consume`・投げた爆弾・設置型の爆弾）のどれでも消え、読み込み直しても戻らない。Tesseract Beast は作り直されるので残る。
