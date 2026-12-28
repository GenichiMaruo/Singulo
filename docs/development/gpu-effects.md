# GPU で形を作る描画

光の部品や装備の形は、CPU で頂点を並べず、部品1つにつき1件の値だけを GPU へ送り、頂点シェーダーで形を作ります。画面に映る機械やアンドロイドが増えたとき、先に頭打ちになるのは描画スレッド（CPU）だからです。

| 受け持ち | 描く物 | 形の決め方 |
| --- | --- | --- |
| [FxBatch](../../src/main/java/io/github/genichimaruo/singulo/client/FxBatch.java) | 輪、丸い光、光の帯、箱、ケーブルの光、ジェットの筒、不透明の白い箱・棒・球 | 1件96バイトのインスタンス描画。`fx_batch.vsh`、`fx_solid.vsh` |
| [GalaxyMesh](../../src/main/java/io/github/genichimaruo/singulo/client/GalaxyMesh.java) | 銀河の雲と星 | 種ごとに固定の頂点。回転・またたき・誕生は `galaxy.vsh` |
| [HangingDrop](../../src/main/java/io/github/genichimaruo/singulo/client/HangingDrop.java) | 重力懸垂タンクの液体 | 決まった格子。膨らみと波は `hanging_drop.vsh` |
| [EntityBatches](../../src/main/java/io/github/genichimaruo/singulo/client/EntityBatches.java) | アンドロイド・ドローン・ボスなど、このMODのエンティティ | 形はバニラのモデルのまま。続けて描くエンティティを、絵ごとに1回の描画へまとめる |

## 使い方

`FxDraw` の `ring`・`sector`・`billboard`・`beam`・`box`・`rod`（不透明では `sphere` も）は、渡された `VertexConsumer` が `FxBatch` なら自動で1件にまとめます。呼ぶ側は `GlowDepth.of` や `FxDraw.lateGlow` から受け取った入れ物へ、これまでどおり描きます。決まった部品でない形は4頂点ずつ受け取って面1枚を1件にするので、描画命令はまとまりますが、頂点を作る CPU の時間は減りません。

- 半透明の光は、件ごとに遠い順に並べます。足し合わせの光と不透明の部品は並べません。
- 水平な輪は表と裏が同じ位置に重なるので、シェーダーが必ずカメラ側の面を上に重ねます。CPU の描き方では並べ替えの順が決まらず、輪の途中に明るさの継ぎ目が出ていました。
- 1.20.1の頂点はカメラの向きまで含む視点座標で届きます。箱や輪の姿勢も同じなので、位置だけを取り出すときは平行移動ではなく行列を掛けます。霧の距離は`IViewRotMat`でワールドの向きに戻してから測ります。
- 1.20.1の`ShaderInstance.apply()`はJSONの混ぜ方へ戻すことがあるので、`FxBatch.apply`が描き方の混ぜ方を掛け直します。
- 時刻から作る位相は、CPU で1周の余りにしてから渡します。長く動かしたワールドで float の細かさが足りなくなるためです。

## エンティティのまとめ描き

`EntityBatchMixin` が、`LevelRenderer.renderEntity` に渡る入れ物を `EntityBatches` のものへ差し替えます。描く側は、ふつうの `MultiBufferSource` として使うだけです。

- 不透明な絵を先に、透ける絵をあとに描きます。どちらに入るかは描き方の名前で決めます（`OPAQUE_NAMES`・`TRANSLUCENT_NAMES`）。一覧にない描き方が来ると、そこまでの分を描き切ってから、もとの入れ物へ渡します。新しい描き方を作ったら、一覧に足すとまとまります。
- 描き切ったあとは、前に引いた `VertexConsumer` は使えません。別の描き方を引いたら、引き直します。
- `entitySolid` の白い部品は、裏の面を描かずに出します。カメラが大きな球の中に入ったときに、外が見えるようにするためです。

## 使わないとき

`FxBatch.available()` が false なら、頂点を CPU で作る描き方で描きます。シェーダーパックの使用中、シェーダーを読めなかったとき、件ごとに値を進める命令（`glVertexAttribDivisor`）がない環境が当たります。GUI やワールドの外も CPU の描き方です。形を変えるときは、両方を直します。

Minecraft が求める OpenGL は 3.2 で、`glVertexAttribDivisor` は 3.3 からの機能です。拡張（`ARB_instanced_arrays`）として入っている環境では、`GL33` の関数を呼ぶと落ちるので、`FxBatch` は両方を調べます。

## 検査

```sh
bash ./gradlew -Ploader=forge --no-configuration-cache -I tools/review/fx-batch.gradle runClient
```

部品と液体を、CPU と GPU の描き方で同じ場所に描いて画素を比べます。並べ方、件の詰め方、またたきの周期も調べます。タイトル画面で動くのでワールドは要りません。成功ログは `SINGULO_FX_BATCH_REVIEW_COMPLETE`、絵は `build/<loader>/fx-batch-review/screenshots/` に出ます。ケーブル、ジェットの筒、銀河は含まないので、変えたときはゲーム内で見比べます。
