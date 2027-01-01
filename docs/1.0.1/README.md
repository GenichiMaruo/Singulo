# Singulo 1.0.1（Minecraft 1.20.1）

1.0.0 の修正版。セーブデータ・レシピ・設定は 1.0.0 のまま。

- カメラの向き: 1.20.1（Forge・NeoForge）だけの不具合。1.21.1 と 26.1.2 にはない。
- 消去を断る相手: 1.20.1・1.21.1・26.1.2 のすべてに入る。
- 移植漏れ: 1.21.1 の動きが 1.20.1 に入っていなかった所。1.20.1 だけの不具合。

## カメラの向き

1.20.1 のカメラの向き（`Camera.rotation()`・`cameraOrientation()`）は、+X が画面の左、+Z が画面の奥。1.21.1 では +X が右、+Z が手前で、Y 軸で半回転ずれている。1.21.1 の書き方のまま残っていた所が5つあった。

| 描画 | 1.0.0 での見え方 | 直し方 |
|---|---|---|
| 立体のプラズマ（投げたブラックホール爆弾、開いたブラックホール、閉じたあとの爆発、設置型の爆弾） | 爆弾の所には出ず、カメラをはさんだ反対側に浮いて見える | レンズと同じ、そのフレームの視点の行列（`GravitationalLensing.view()`）を使う |
| 昼寝中のアンドロイドの「Z」 | 文字が裏返しになり、描かれない | `FxDraw.screen` で向きをそろえる |
| ルージュの記憶を残すエコーセンチネルの、最後の斬撃 | 傾きが逆で、体の奥に隠れる | 同上 |
| 人工の空のパネル | 歩いたときの画面の揺れを、打ち消さずに倍にする | 同上 |
| カメラブロックの映像 | 生き物の名札が映らない | 撮影の向きも `FxDraw.screen` を通してから描画側へ渡す（`CameraCapture`）。渡さないと、「Z」と斬撃も映像でだけ逆を向く |

丸い光や輪（`FxDraw.billboard`・`flare`）は左右と前後がないので、カメラの向きをそのまま渡してよい。`tools/check_port_1201.py` が、`Camera.rotation()` をそのまま使う所、カメラの向きのまま文字を描く所、自前の視点をそのまま `overrideCameraOrientation` に渡す所を見つける。

### 確認方法

GameTest を1度流してから、`plasma.gradle` で同じ景色を爆弾の有無の組で撮り、増えた光の位置を、本体のカメラの向きと視野角だけから求めた爆弾の位置と比べる。爆弾を真後ろにした景色には、何も増えないことを確かめる。「Z」・斬撃・名札は、監視カメラの映像でも撮って調べる。

```sh
bash ./gradlew -Ploader=forge --no-configuration-cache -I tools/review/plasma.gradle runClient
$PY tools/review/check_plasma.py build/forge/plasma-review/screenshots
```

ゲームでは、次を見る。

1. ブラックホール爆弾を投げる: 青い放電の球が爆弾を包んで飛ぶ。
2. 開いたブラックホールのまわりを歩く: 青い渦と上下のジェットがブラックホールから離れない。振り返っても、何もない所に光が出ない。
3. 閉じたあと: 青い爆発の光が、光の輪の中心から広がる。
4. 設置型の爆弾でも、同じことを確かめる。
5. 名札を付けた生き物と昼寝中のアンドロイドを監視カメラで映す: モニターで名札と「Z」が読める。

## 移植漏れ

1.21.1 のコードと1つずつ比べて見つけた。どれも 1.21.1 の動きにそろえた。

| 場面 | 1.0.0 | 原因と直し方 |
|---|---|---|
| 九尾の重力井戸・3連射・重力鈴 | 走っている挑戦者の足が止まる、走る先を狙わない | 1.21.1 の `getKnownMovement()` にあたるものがなく、歩きの入らない `getDeltaMovement()` を使っていた。手元から届いた移動を `KnownMovementMixin` で覚え、`KnownMovement.of` で読む |

`tools/check_port_1201.py` が、環境音があるのに `BossSounds` に声のないボスを見つける。

### 確認方法

GameTest: `NineTailsGameTests`（`…RunningPlayer…`・`knownMovement…`・`eyesSit…`）、`WeaponModuleGameTests`、`AndroidUpgradeGameTests`、`RaidRecoveryGameTests`、`AndroidEscrowOrderGameTests`。

## 消去を断る相手

ほかの MOD には、ダメージ・死亡に加えて、削除（`remove`・`setRemoved`）とその通知（`onRemove`）まで取り消す実体がある。1.0.0 では2つの問題があった。

| 場面 | 1.0.0 | 1.0.1 |
|---|---|---|
| ブラックホールに触れた | 登録を直接外すのは、爆弾が敵対モブを消すときだけ。敵対しないモブ・弾・アイテムと、Pリアクター・はぐれブラックホール・ジェット鍛造炉に触れた相手はそのまま残る | どの飲み込みでも、断られたら登録を直接外す（`EventHorizon.force`） |
| チャンクの読み込みが終わった | 本体は削除の結果を確かめずに実体との連絡を切るので、登録だけが残る。あとで消えても外せず、近づくたびに `Fetching packet for removed entity`、読み込み直すと `UUID of added entity already exists` が出る | 断られて残った登録を外す（`RefusedUnloadMixin`）。断らない実体には何もしない |

登録の外し方は `EntityRegistration.release` にまとめてあり、本体が削除のときに行う後始末と同じ順にしてある。ほかの MOD のクラスや名前は使わない。

- プレイヤー、エンダードラゴン、Singulo の実体、中身を持つ相手（`Container`）は、断られたら従う。
- MOD が別に持っている本体から実体を作り直す相手は、消してもまた現れる。ブラックホールが開いている間は、現れるたびに消える。

GameTest は `RefusedRemovalGameTests`（断る実体のまね）。実物では The Trial Monolith 1.4.10（Forge）を開発用サーバーに入れて確かめた。2種類のモノリスと、消去耐性を付けた弾・モブ・アイテムは、4通りの消し方（`erase`・`consume`・投げた爆弾・設置型の爆弾）のどれでも消え、読み込み直しても戻らない。Tesseract Beast は作り直されるので残る。
