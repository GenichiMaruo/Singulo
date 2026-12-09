# 0.26.0 CurseForge の自動審査に通る配布構成

0.24.0 以降の配布 JAR は、CurseForge の自動解析で「failed processing, this could be caused due to obfuscated code or corrupt files」となり、手動審査に回っていた。ネイティブライブラリだけを抜いた 0.24.1（Java のみ）でも同じだった。0.26.0 では、原因の候補をすべて配布 JAR から取り除き、その状態を公開前の検査で保証する。Rust で処理していた 2 か所は Java で書き直し、性能の低下を抑えた。

## 原因の候補と対応

| 候補 | 0.25.x までの状態 | 0.26.0 |
| --- | --- | --- |
| ネイティブコードの読み込み | `NativeAcceleration` が JAR 内のライブラリを `.cache/singulo/native` に書き出して移動し、`System.load` で読み込む。`native` メソッド（`NativeAcceleration.abiVersion`・`NativeDroneSearch.find`・`JetTubeMesh.expandNative`）を宣言。0.24.1 でもクラスは残っていた | クラス・`native` 宣言・書き出し処理を削除。`native/`（Rust のソース）も削除し、git の履歴にだけ残す |
| ネイティブライブラリ | `META-INF/singulo/native/**` に Windows・Linux・macOS の 5 種 | 含めない。Cargo のビルド、`singuloNative`・`singuloReleaseFlavor`・`singuloNativeBundle` の切り替え、CI のネイティブジョブを削除 |
| クラスファイルの書き換え | `buildSrc` の `DistributionFiles` が全 `.class` を ASM で読み直し、`LocalVariableTable` を削って `ClassWriter(0)` で書き直す | 廃止。`javac` の出力をそのまま収める |
| PNG の再圧縮 | `LosslessPng.recompressScanlines` が `IDAT` を自前で圧縮し直す | 廃止。元の画像をそのまま収める |
| JSON の空白削除 | `DistributionFiles` が正規表現で空白を削る | 廃止（`prepareDistribution` ごと削除し、標準の `jar` タスクにした） |

JAR に入る `.class` と `.png` の 3,796 個は、`build/classes/java/main`・`build/resources/main` とバイト単位で一致することを確認した。高解像度リソースパック（`resourcepacks/singulo_hd/**`）を除く設定は変えていない。

古いタグ（ネイティブ同梱の 0.24.0〜0.25.x）を `verified_release_1211.py` で検証し直すときは、そのタグに `native/Cargo.toml` があればネイティブジョブを要求する。この分岐は残してある。

## JAR の大きさ

同じソース（0.26.0 開発版）を手元で `jar` タスクにかけた大きさ。手元に Cargo がないため、変更前の数字にもネイティブライブラリは入っていない（CI の配布 JAR には 5 種のライブラリが加わっていた）。

| | 変更前（書き換えあり） | 変更後（javac の出力そのまま） | 差 |
| --- | ---: | ---: | ---: |
| JAR 全体 | 9,786,151 バイト | 10,675,397 バイト | +889,246（+9.1%） |
| クラス 1,418 個 | 3,673,509 | 4,207,628 | +534,119（`LocalVariableTable` の分） |
| PNG 2,378 個 | 694,076 | 916,099 | +222,023 |
| JSON 2,810 個 | 1,141,453 | 1,273,477 | +132,024 |

## ドローン経路探索（`DroneGridSearch`）

Rust 版（`native/src/drone.rs`）の工夫を Java に移した。探索の半径（40）、調べるマスの上限（16,000）、床の空き（3 マス）とその遠回り（1 歩 0.35）、斜めの条件、コスト、経路の再現は変えていない。

- 通れるかどうかを、ワールドにそろった 4×4×4 マスごとに 1 回だけ調べ、64 ビットの `long` に入れる（ビットは `y*16 + z*4 + x`）。空気だけのセクションはブロックを読まない。直前のチャンクを覚えておく。
- マスごとのコストと、そのマスに来た向き（10 方向の番号）は、4×4×4 マスごとの配列に入れる。`BlockPos`・`Long`・`Double` の箱詰めやハッシュ表を使わない。
- 開いたマスの一覧は、プリミティブ配列の二分ヒープ。並べ替えの規則は `java.util.PriorityQueue` と同じなので、同じ優先度のマスが同じ順に出る（Rust 版と同じ考え方。広い部屋では同じ長さの道が多く、順が変わると、なめらかにした飛行経路が変わる）。
- 空へ出る道を探すときは、列ごとの高さを覚えておく。
- 表は探索するスレッドごとに持ち、次の探索で使い回す。どの値が今の探索のものかを世代番号で見分けるので、消去も確保もしない。表の大きさは、出発点の位置によらず半径から決まる最大の大きさにした（位置で大きさが変わると、作り直しが起きる）。探索ごとの確保は、返す道のリストだけになった。

以前の Java 実装（`PriorityQueue` と `Long2DoubleOpenHashMap` などのハッシュ表）は、GameTest の `DronePathGameTests.Reference` に参照実装として移した。

### 照合

- `tiledDroneSearchMatchesTheReferenceSearch`: 石・溶岩・水・上下のハーフブロック・葉・穴のある天井・高さの違う柱を置いた 15×15×13 の場所で、160 組（4 組に 1 組は空への出口を探す）の探索が、参照実装とマス単位で同じ道を返す。密閉した目的地でノード上限まで探す場合も、どちらも見つからない。
- 既存の `droneRouteRespectsClosedRoomsAndReopenedDoors`: 密閉した部屋、溶岩、開け直した戸口、空への出口で、参照実装と同じ結果。

### 測定（`-PtestBenchmarks=true`、手元の Windows、2 回の実行）

| 入力 | 以前の Java 実装 | `DroneGridSearch` |
| --- | --- | --- |
| 64 回の探索（照合と同じ場所） | 55〜75 ミリ秒、23.8 MB 確保 | 18 ミリ秒、43 KB 確保 |
| 密閉した目的地（ノード上限 16,000 まで） | 17〜20 ミリ秒、7.7 MB 確保 | 5 ミリ秒、0 KB 確保 |

Rust 版との直接の比較は、手元に Cargo がないため測っていない。

## ジェット鍛造炉の筒（`JetTubeMesh`）

直接バッファ（`ByteBuffer.allocateDirect`）は、Rust 版と同じ配置を共有するためのものだった。Java だけになったので、通常の配列に変えた。

- 横断面の向き（`cos`・`sin`）の表は辺の数ごとに 1 回、各輪の中心と 3 層の太さは 1 回の組み立てで 1 回だけ計算する。
- 頂点の座標は、使い回す `float[]` に 1 回の走査で続けて書く。組み立てごとの確保はない。
- 描画側（`JetForgeRenderer`）と cosmic レビューが使う `ringOffset`・`coordinate`・`shade`・`VERTEX_BYTES` は、バイト単位の位置のまま変えていない。

### 照合と測定

- `jetTubeMeshMatchesTheBufferExpansionBitForBit`: 無作為な 400 本の筒（輪 2〜61 個、辺 8・12、細かい層の有無、カメラが軸上にある場合を含む）で、頂点の全座標と陰影が、以前の直接バッファでの展開とビット単位で一致する。
- 輪 41 個・辺 12・3 層の筒を 64,000 回組み立てる測定: 以前 349〜353 ミリ秒、変更後 103〜107 ミリ秒。確保量は両方とも 1 回あたり約 80 バイト（入力の `Vec3` の計算）。

## 公開前の検査

`check_release_1211.py` は [`distribution_safety.py`](../../tools/distribution_safety.py) で製品 JAR を検査する。内容は [検査手順](../development/testing.md) の「全体の検証」に書いた。変更前の書き換えありの JAR は `Singulo.<init>` に `LocalVariableTable` がないとして拒否され、変更後の JAR は通る。単体テスト（`tools/test_distribution_safety.py`）は、手で組み立てたクラスファイルで、各検査が拒否する場合と通す場合を確かめる。

## 検証

2026-12-08、手元の Windows（JDK 21）での結果。

- `./gradlew build runGameTestServer` を 2 回: 2 回とも 1,216 件すべて成功。
- `check_release_1211.py --loader neoforge --build-dir build`: 1,216 件の結果と Java 21 の配布 JAR を確認して通過。
- `distribution_safety.py build/libs/Singulo-0.26.0-1.21.1N.jar`: クラス 1,418 個、ネイティブコードなし、`javac` のデバッグ情報あり。
- `tools/` の単体テスト（`review/requirements.txt` を入れた環境）: 198 件成功。

### 既存テストの不安定さ（`consoleReplacementDoesNotOwnOldEscrow`）

GameTest を 4 件足すと、`AndroidEscrowOrderGameTests.consoleReplacementDoesNotOwnOldEscrow` が全体の実行でだけ毎回失敗するようになった（単独では成功）。変更前のコミットに同じ名前の空のテストを 4 件足しただけでも同じように失敗したため、今回の変更ではなく、テストの並びで起きる既存の問題だった。

預かり注文は、指令台から 64 マス以内で操作できる最初のアンドロイドを雇う。持ち主のいないアンドロイドは誰でも操作できるので、テストが密に並ぶと、ほかのクラスのテストが置いた持ち主のいない護衛が先に選ばれ、テストは自分の作業員を見つけられなかった（`worker()` の `orElseThrow`）。`AndroidEscrowOrderGameTests` の 18 件を専用のバッチ（`android_escrow`）に分けた。このクラスの作業員は、テストごとの模擬プレイヤーが持ち主なので、互いに雇い合わない。本体の雇い方は変えていない。

## 残る確認

- 0.26.0 を CurseForge に送ったとき、自動審査で手動審査に回らないことを確かめる。
- 1.20.1・26.1.2 の 0.26.0 への移植で、同じ構成（ネイティブなし・書き換えなし・同じ検査）にする。
