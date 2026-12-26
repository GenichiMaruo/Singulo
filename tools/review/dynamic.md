# ブロックエンティティの実機撮影

NeoForge の開発クライアントで、機械の外装と追加描画を同時に確認する。
JDK 21 と OpenGL の使える画面が必要。通常のビルドではこの撮影用コードを読み込まない。

```sh
bash ./gradlew runGameTestServer
bash ./gradlew -I tools/review/dynamic.gradle runClient --no-configuration-cache
```

GameTest ワールドを `build/dynamic-review/client/saves/Review` にコピーして使う。
ここは自動で時刻・天候と観戦モードを変更する使い捨てワールド。プレイ中のセーブは使わない。
ワールドに入ると自動撮影し、終了時に `SINGULO_DYNAMIC PASS` と件数をログに出す。
`SINGULO_DYNAMIC INCOMPLETE` なら `failed` のシーンを確認する。

`build/dynamic-review/frames` に、装置名・状態・視点番号を付けた PNG を保存する。
出力先を変えるには `-PdynamicOutput=...` を指定する。同名の画像は上書きする。
対象は大文字の定数名と小文字の状態をコロンで結んだ文字列に正規表現で絞れる。

```sh
bash ./gradlew -I tools/review/dynamic.gradle runClient --no-configuration-cache \
    '-PdynamicFilter=(ANDROID_WORKBENCH|DRONE_PORT|FLUID_DRONE_PORT):edge'
bash ./gradlew -I tools/review/dynamic.gradle runClient --no-configuration-cache \
    '-PdynamicFilter=(KERAUNOS_TOWER|SHIELD_TOWER):.*'
bash ./gradlew -I tools/review/dynamic.gradle runClient --no-configuration-cache \
    -PdynamicTime=24000000 '-PdynamicFilter=(GRAVITY_LIFT|STANDBY_DOCK|HOLO_SIGN):active'
bash ./gradlew -I tools/review/dynamic.gradle runClient --no-configuration-cache \
    '-PdynamicFilter=(SUSPENSION_RESERVOIR|PASTA_ACCUMULATOR|TIDAL_SPINDLE):.*'
```

正の整数を `-PdynamicTime` に指定すると、撮影前に専用ワールドの経過時間をその tick に変更する。
通常は指定不要。時刻を変えた場合も昼夜は固定し、実際の各条件の開始時刻をログの `tick` に記録する。

## 判定の範囲

- `Blueprints.layout` の既定寸法で組んだ設備を含め、通常は斜め前・高所・斜め後ろ・側面の4方向。
  天井パネルは下からも、加速器は軌道の見える高い位置からも撮る。
- `idle` と `active` は通電・開閉・内容物・接続など、表示を変えるための代表条件。
  クライアント上の実ブロックと描画器を使い、サーバーから同期される表示値を直接設定する。
  生産レシピ・起動手順・通信や消費量は別途 GameTest で確認する。
- `edge` は本体の1ブロックだけを画面外に置き、上に出た受取品や梱包箱が消えないことを4方向から確認する。
  視錐台による本体の除外・上側の可視・NeoForge による描画許可の3点を同時に検査する。
- ケラウノス放電塔とシールド発生塔は、ゲーム内時刻24,000と24,000,000 tick から充電を始めた場合の描画も比較する。
  充電中の同じ瞬間から1/8 tick で動いた頂点の距離をログに出し、光の輪が飛ぶ場合と静止する場合を検出する。
- 砲台・ジャマー・重力井戸・ブラックホール爆弾は、描画時刻が1/8 tick 間隔を保てるか検査する。爆弾では二重の輪の4軸が回転の折り返しで跳ばないことも確認する。
- 撮影開始時に `AnimationTimeCheck` で 24,000、1,850,000、24,000,000、1,000,000,000 tick の時計を検査する。
  Pリアクターの点火・加速・炉心形成について、同じ時間差で速度の変化が同じ角度に反映されることと、形成時の演出が重複しないことを確かめる。
- 重力懸垂タンク、核パスタ積層蓄電庫、潮汐紡糸機の `active` では、液体・押し板・スプールの描画頂点から天空光を読み取る。
  晴天の屋外で、槽内またはスプールの中心に届く天空光と頂点の最小値が一致することを確認する。
  ログの `SINGULO_DYNAMIC light` に制御卓・中心・頂点の順で明るさが出る。
