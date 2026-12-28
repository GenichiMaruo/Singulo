# GPU で形を作る描画

光の部品の形は、CPU で頂点を並べず、部品1つにつき1件の値だけを GPU へ送り、頂点シェーダーで形を作ります。画面に映る機械が増えたとき、先に頭打ちになるのは描画スレッド（CPU）だからです。

| 受け持ち | 描く物 | 形の決め方 |
| --- | --- | --- |
| [FxBatch](../../src/main/java/io/github/genichimaruo/singulo/client/FxBatch.java) | 輪、丸い光、光の帯、箱、ケーブルの光、ジェットの筒 | 1件96バイトのインスタンス描画。値はテクセルバッファーで渡す。`fx_batch.vsh` |
| [GalaxyMesh](../../src/main/java/io/github/genichimaruo/singulo/client/GalaxyMesh.java) | 銀河の雲と星 | 種ごとに固定の値。回転・またたき・誕生は `galaxy.vsh` |
| [HangingDrop](../../src/main/java/io/github/genichimaruo/singulo/client/HangingDrop.java) | 重力懸垂タンクの液体 | 頂点の番号から作る格子。膨らみと波は `hanging_drop.vsh` |

## 使い方

`FxDraw` の `ring`・`sector`・`billboard`・`beam`・`box`・`rod` は、渡された `VertexConsumer` が `FxBatch` なら自動で1件にまとめます。呼ぶ側は `GlowDepth.of` や `FxDraw.lateGlow` から受け取った入れ物へ、これまでどおり描きます。決まった部品でない形は4頂点ずつ受け取って面1枚を1件にするので、描画命令はまとまりますが、頂点を作る CPU の時間は減りません。

- 半透明の光は、件ごとに遠い順に並べます。足し合わせの光は並べません。
- 水平な輪は表と裏が同じ位置に重なるので、シェーダーが必ずカメラ側の面を上に重ねます。CPU の描き方では並べ替えの順が決まらず、輪の途中に明るさの継ぎ目が出ていました。
- 時刻から作る位相は、CPU で1周の余りにしてから渡します。長く動かしたワールドで float の細かさが足りなくなるためです。

## 記録してから描く

26.1.2 では、世界の値を読む時（extract）と描く時が分かれています。装置の描画（`SnapshotBlockRenderer`）は、頂点を `Mesh` に、光の件を `FxBatch.Parts` に記録し、描く位置が決まってから `FxBatch.add` が件ごとに動かして加えます。件の種類を増やすときは、`FxBatch.move` に位置と向きの動かし方を足します。

## 1.21.1版との違い

26.1.2 のバニラは、エンティティの描画を絵ごとにまとめてから描きます。そのため1.21.1版にある、アンドロイド・ボス・ドローンを絵ごとにまとめる処理（`EntityBatches`）と、不透明の白い箱・棒・球をGPUで作る処理は入れていません。

## 使わないとき

`FxBatch.available()` が false なら、頂点を CPU で作る描き方で描きます。シェーダーパックの使用中と、監視カメラの撮影中が当たります。GUI やワールドの外も CPU の描き方です。形を変えるときは、両方を直します。

テクセルバッファーの大きさには環境ごとの上限があります。`FxBatch` は、どの環境でも認められる 65536 テクセルずつに分けて送ります。銀河は1度に送るので、上限が足りない環境（`GalaxyMesh.available()` が false）では CPU の描き方になります。

## 検査

```sh
bash ./gradlew --no-configuration-cache -I tools/review/fx-batch.gradle runClient
```

部品と液体を、CPU と GPU の描き方で同じ場所に描いて画素を比べます。記録してから動かした件も、同じ絵になることを確かめます。並べ方と、またたきの周期も調べます。タイトル画面で動くのでワールドは要りません。成功ログは `SINGULO_FX_BATCH_REVIEW_COMPLETE`、絵は `build/fx-batch-review/screenshots/` に出ます。ケーブル、ジェットの筒、銀河は含まないので、変えたときはゲーム内で見比べます。
