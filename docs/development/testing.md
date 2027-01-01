# テストの実行と追加

## 全体の検証

Minecraft 1.20.1 / Java 17 / Forge・NeoForge。各ローダーで全 GameTest と配布 JAR の確認を行う。共有の互換テストは Forge で行う。

CIの実クライアントの確認は、`pr-validation.yml` の `client-review` で組に分けて同時に走らせる。組ごとに `singulo_rayleigh` のGameTestで小さなワールドを作り、それを使って起動する。確認を追加するときは、`if: contains(matrix.reviews, '…')` を付けた手順を足し、いちばん短い組の `reviews` に入れる。組を増やすときは [`verified_release.py`](../../tools/verified_release.py) のジョブ一覧にも加える（食い違いは `test_actions_safety.py` が見つける）。PRの題名や本文を直しても、CIは走らない。

テスト名と名前空間の一覧は `tools/gametest-inventory.txt` に固定する。テストを追加・統合・削除したときだけ `python3 tools/check_gametests.py --write-manifest` を実行し、一覧の差分をレビューする。件数は一覧と照合した宣言から求める。同じ件数でも名前の入れ替え・欠落は検出する。

```sh
python3 -m unittest discover -s tools -p 'test_*.py'
python3 tools/check_gametests.py --inventory
bash ./gradlew -Ploader=forge build runGameTestServer
bash ./gradlew -Ploader=neoforge build runGameTestServer
python3 tools/check_release_1201.py --loader neoforge --build-dir build/neoforge
```

`check_release_1201.py`は、完了件数、ソースから列挙した全テスト名、登録されたテスト名、各成功結果の一致を確認する。結果の不足・重複・余分な結果・途中終了は失敗。製品JARのJavaバージョン・メタデータ・テストコード混入も検査する。部分実行の結果は公開用として受理しない。

製品JARはさらに[`distribution_safety.py`](../../tools/distribution_safety.py)で検査する。単体でも実行できる（`python3 tools/distribution_safety.py build/libs/<JAR>`）。

- ZIPの整合性: 重複エントリ、CRCの不一致、格納・deflate以外の圧縮、絶対パス・`..`を含むパスがない。
- ネイティブコード: `.dll`・`.so`・`.dylib`・`.jnilib`・`.exe`がなく、名前によらずELF・PE・Mach-Oの内容がない。入れ子のJARも調べる。
- クラスファイル: すべて最後まで解析でき、`System`・`Runtime`の`load`・`loadLibrary`の参照、`"loadLibrary"`の文字列定数、`native`メソッドがない。
- `javac`のデバッグ情報: 主要クラス（`Singulo`・`DroneRoute`・`DroneGridSearch`・`JetTubeMesh`）の局所変数のあるメソッドがすべて`LocalVariableTable`と`LineNumberTable`を持ち、JAR全体でも95%以上が`LocalVariableTable`を持つ。配布後の書き換えで消えるため、加工されていないことの確認になる。

テスト中の画面には、失敗したテストの名前と理由（`failed at`の行）、警告、最後の結果だけを出す。参加・進捗・テスト群の開始などの記録は`build/gametest/logs/latest.log`に残る。Minecraft本体が1件1文字で並べる進み具合の行は、どちらにも出さない（`test/harness/QuietLog`）。

GameTestは毎回ワールドと結果JSONを消してから始める。同じ作業ツリーでGameTestを並行起動しない。別実行の結果を残す場合は、次の起動前にログとJSONを別の場所へコピーする。

## 修正中の短い再検証

### GameTestの選択

```sh
bash ./gradlew -Ploader=forge runGameTestServer -PtestClasses=SupplyPortGameTests,CatalystPersistenceGameTests
python3 tools/check_gametests.py --build-dir build/forge --classes SupplyPortGameTests,CatalystPersistenceGameTests
```

`testClasses`はカンマ区切りのクラス名。存在しない名前は起動前に失敗する。指定したクラスと共通ヘルパーだけをコンパイル・登録する。最後にはフィルターなしの全体実行を行う。

従来の `AndroidGameTests` は、分割した `test/android/` 配下の全クラスを一緒に選ぶ。作業台のテストだけを実行するときは、Gradle の `testClasses` と結果照合ツールの `--classes` に `AndroidWorkshopGameTests` を指定する。

名前空間による従来の選択も使える。任意連携は実際のmodを入れた別実行を保つ。

```sh
bash ./gradlew -Ploader=forge runGameTestServer -PwithMekanism -PtestNamespace=singulo_mekanism
python3 tools/check_gametests.py --namespaces singulo_mekanism
```

通常の実行は200 TPSを指定する。`-PtestTickRate=20`で標準速度の検査もできる。ただしGameTestサーバー自体も通常サーバーと異なる実行ループを持つため、実時間やTPSを実プレイの性能保証として扱わない。

比較用の大量ループは通常実行から分離している。

```sh
bash ./gradlew -Ploader=forge runGameTestServer -PtestNamespace=singulo_scaling -PtestBenchmarks=true
bash ./gradlew -Ploader=forge runGameTestServer -PtestClasses=RecipeIndexGameTests -PtestBenchmarks=true
```

実行時間の大小は合否条件にしない。キャッシュの再利用、読み取り回数、同じ結果、即時の無効化といった安定した条件を通常の回帰検査に残す。

## ドローン経路探索とジェット鍛造炉の高速化

0.25.xまでRustで処理していた2か所は、0.26.0からJavaだけで処理する（[設計と測定](../0.26.0/safe-distribution.md)）。以前のJava実装はGameTestに参照実装として残し、新しい実装と照合する。

```sh
./gradlew runGameTestServer -PtestClasses=DronePathGameTests,JetTubeMeshGameTests
./gradlew runGameTestServer -PtestClasses=DronePathGameTests,JetTubeMeshGameTests -PtestBenchmarks=true
```

- 経路: 石・溶岩・水・ハーフブロック・穴のある天井・高さの違う柱を置いた場所で、160組の探索（4組に1組は空への出口）と、密閉した目的地でノード上限まで探す場合が、参照実装とマス単位で同じ道を返す。密閉した部屋、開け直した戸口、溶岩の検査も参照実装と照合する。
- 描画: 無作為な400本の筒で、頂点の全座標と陰影が参照実装（直接バッファでの展開）とビット単位で一致する。cosmicレビューは従来どおり、昔の輸送フレームの結果と照合する。
- `-PtestBenchmarks=true`では、同じ入力で両実装の所要時間とスレッドの確保量を`SINGULO_BENCH`の行に出す。合否条件にはしない。

## 実クライアントの検査

```sh
python3 -m pip install -r tools/review/requirements.txt
python3 tools/review/prepare_gui.py
xvfb-run -a -s '-screen 0 1280x800x24' timeout 300s bash ./gradlew --no-configuration-cache -I tools/review/gui.gradle runClient -PmachineGuiReview
python3 tools/review/check_gui_png.py
```

GUIの自動操作は`tools/review/`に置く。機械の固定データによる画面は、画面切替後に実際の描画が2フレーム完了してから撮影する。単にtickが一定回数過ぎるのを待たない。撮影用クライアントでは、装置の状態アイコンに重なる進捗の達成通知だけを `ToastAddEvent` で除外する。撮影を始める前に、試験用の進捗通知が表示待ちの列に入らないことも確かめる。全250枚について、画像の存在・寸法・黒画面でないことを検査し、文字と状態表示、インベントリ、資材口のツールチップは追加の画素検査を行う。

PNGはPillowで読み取る。旧デコーダーとの全RGB値の一致を確認している。撮影数や検査範囲を変更するときは、CI、画素検証、公開用の証跡確認、その単体テストを一緒に更新する。

### 監視カメラと全天球カメラ

Fabulous で検査するには、下記のコマンドに `-PcameraFabulous` を付ける。青色の色付きガラスのドロップがある場合とない場合で監視カメラの映像を比較し、半透明アイテムが映ることと、撮影後に描画モードが元に戻ることを確認する。

1.20.1 では `camera.gradle` はまだ動かない（1.21.1 でだけ使える）。撮影できることは下の負荷測定で確かめる。GameTest で `build/gametest/world/level.dat` を用意してから、`bash ./gradlew --no-configuration-cache -I tools/review/camera.gradle runClient` を実行する。`build/camera-smoke/client` に毎回新しい平坦なワールドを作り、映像テクスチャの画素から壁の色の変化、監視カメラの90°旋回、全天球カメラの視野220°と黒い背面、投影の180°回転を検査する。モニターとケーブルの接続、両制御盤の1°刻みの操作とキャンセル、カメラ撤去後の黒画面も確認して自動終了する。`build/camera-smoke/client/logs/latest.log` に今回の `CAMERA_SMOKE PASS` が残らない場合や検査中に描画スレッドで警告・エラーが出た場合は失敗になる。

カメラとパネルの描画負荷は `bash ./gradlew -Ploader=forge --no-configuration-cache -I tools/review/camera-load.gradle runClient` で測る。枚数と画質ごとの描画時間を `build/<loader>/camera-load/result.tsv` に、画面と映像を同じ場所のPNGに書き出す。`-PloadScenes=facing` では大鎌型とすべての生き物を1体ずつ撮り、描画が失敗しないことと、プレイヤーが向きを変えても映像の光が変わらないことを確かめる。`-PloadScenes=monitor,dome` で名前の先頭が合う場面だけに絞り、`-PwithEmbeddium -PwithOculus` で実物の Oculus と最小のシェーダーパックを使う（`-PshaderPack=<zip>` を足すと手元のパックに替わる）。平均fpsには一瞬の停止が表れないので、`max` と `>12ms/s`（12 msを超えたコマの毎秒の数）を見る。

両方の制御盤でスライダーをドラッグし、マウスを離す前にサーバーとクライアントの角度が一致することを検査する。監視モニターでは正面の赤いブロックから側面の黄緑色のブロックへの切り替わり、人工空パネルでは赤いブロックと黒い視野外の位置の反転を画素で確認する。ドラッグ中とキャンセル後は保存値が変わらず、適用後だけ新しい角度が保存されることも確認する。

5方向の面と各面の上下左右を色分けした画像をGPUで投影し、制御盤の小窓と回転させた人工空パネルをCPUでの計算結果と比較する。監視モニターは上下の反転とアルファ値も検査する。

100 FPS相当の撮影時刻で9台分の地形を更新し、途中で置いたモニターがすべての描画対象に入ることを確認する。20×205枚の連結画面は、どちらの端から調べても同じ制御盤と画面全体の寸法が得られることを検査する。さらに、画角外のガーディアンが撃つビームによる画素の変化と、投影シェーダーが使えなくなったときに最高画質の映像が維持されることを確認する。

歩行の4つのタイミングと視点の揺れを無効にした状態で、人工空パネルの各頂点のUVがバニラの歩行変換を含めた視線方向に対応することを検査する。上下半球の境界で画像が混ざらず、表示面積や監視モニターの頂点とUVが変わらないことも比較する。

エンチャント本と、光沢のあるダイヤモンドのヘルメットを着けた防具立てを用意し、監視カメラと全天球カメラでそれぞれ2回連続撮影する。本体と光沢を同時に描くときに `Not building!` が発生しないことを確認する。さらに全天球カメラの撤去中に正面に赤いブロックを置き、同じ座標に再設置したカメラの最初の映像で赤が見えることを確認する。

北向きで点灯中の人工空パネルの南隣に上向きのパネルを置き、北向きのパネルを撤去して古い描画対象を再度描画処理に渡す。撤去済みのパネルと監視モニターが描画を要求しないこと、同一ティックに同じ座標で両者を入れ替えても新しい画面の接続と映像が正しいことを確認する。再設置したパネルで全種類の空に切り替え、各天球テクスチャが読み込まれ、描画に使われることも検査する。

プレイヤーに背を向けた5×3枚の監視モニターを、監視カメラと全天球カメラの両方で撮影する。モニターの接続元はテストから直接更新せず、赤と青の壁を入れ替えて両カメラの映像内で左右の色が変わることを確かめる。監視カメラ自身の映像に切り替えて直前の映像が映ること、画面を見ていない間の撮影停止と再開、再接続後に接続元を撤去すると黒くなることも検査する。

同じコマンドに `-PcameraBenchmark` を追加すると、地形の再構築、監視モニター、全天球の小窓、標準画質の人工空パネル、同時投影の所要時間を `CAMERA_BENCH` として記録する。各項目で3回の準備計測後に9回測り、GPUの処理完了までを含めた1更新あたりの中央値をミリ秒で出す。ゲーム全体のFPSは測っていない。

3段階の解像度とCPU投影の上下半球を照合する。別の監視カメラを全天球カメラの前に置いて、正面のレンズ、90°旋回後の側面、真下へ傾けたときの輪郭を比較する。映像の表示要求を10フレーム止めてから再開し、再表示の最初に黒画面を挟まないことも検査する。撤去と再設置を含む各フレームで、撮影処理の前後のビューポートと読み書き両方のフレームバッファを比較する。

携帯監視端末で監視カメラと全天球カメラを切り替え、全天球の視野外の黒と、分割監視モニターの9枠の描画を検査する。統合サーバーでは別の所有者のカメラに対し、閲覧者の登録前・登録後・取り消し後に、直接表示と映り込み用の映像がそれぞれ鍵・映像・鍵に変わることを確認する。

権限、許可証のコピー、無線・有線の経路、動体検知、分割表示の保存については `./gradlew.bat runGameTestServer -PtestClasses=CameraGameTests,CameraAccessGameTests,CameraTransportGameTests,SplitMonitorGameTests` で検査する。

有線映像ケーブルにガラス、人工空パネル接続ケーブルにオークの板材をはめ込み、クライアントが描画に使う面のテクスチャを調べる。中身を外した後はどちらも枠とケーブルの表示に戻る。`ConduitCoverGameTests` では、枠とケーブルの両方の設置順、保存・復元、映像・給電・景色の共有と取り外しを検査する。

制御盤と分割監視モニターの「権限設定」を開き、キャンセルで元の画面に戻れることを確認する。許可証の編集画面では、コピー先を選ぶ前後とも操作部が176×190に収まり、互いに重ならないことを確認する。コピー先をオフハンドから持ち物に選び直して保存する。

原本に7人を登録し、ページを往復して1ページ目に5人、2ページ目に2人表示されることを確認する。名簿の先頭行でホイールを回すとページが変わり、コピー欄では変わらないことを確認する。名前で検索して登録を解除した後、キャンセルで7人のまま残ることを検査する。

コピー先と登録元の選択画面では、全37枠が18×18のまま176×166に収まり、ボタンと重ならないことを確認する。

カメラ本体では、設定画面と権限一覧の操作部が176×174に収まり、互いに重ならないことを確認する。7人の名簿を前後にページ送りし、選択を矢印で取り消して別の許可証に変更する。最後に選んだ名簿がカメラの閲覧権限に適用され、操作権限が設置者のまま残ることを検査する。

### 描画Modとの互換性

`rayleigh.gradle` のSodium検査では、標準シェーダーとSinguloが補正したシェーダーの両方をGPU上でリンクする。`SINGULO_SODIUM_LIGHTMAP_BIND_COMPLETE 256` は、前者に渡した16×16の全画素が自然光と一致し、後者は16×512の拡張照明を使い、外部テクスチャはどちらにもそのまま渡ったことを示す。地形の再構築を要求した直後にもパネルを4回切り替え、静止したカメラで床の画素が毎回基準の明るさに戻ることを検査する。

`occlusion.gradle` は、FancyとFabulousで重力レンズの手前を壁が覆う9場面を検査する。発光とレンズの描画中に他の描画バッチを保留したまま、読み取り先と書き込み先を別々に設定し、描画後の状態を照合する。

`plasma.gradle` は、ブラックホール爆弾の立体のプラズマが爆弾のある所にだけ出ることと、カメラの向きを使うほかの描画を、画面と監視カメラの映像の両方で調べる。撮ったあとに `$PY tools/review/check_plasma.py build/forge/plasma-review/screenshots` を実行する。

`boss-clouds.gradle` は、空を背にしたボスの光の上に奥の雲が描かれないことを、3つの画質とレンズの有無で調べる。撮ったあとに `$PY tools/review/check_boss_clouds.py build/forge/boss-clouds-review/screenshots`（NeoForge なら `build/neoforge/…`）を実行する。

`fx-batch.gradle` は、GPUで形を作る光・箱・液体を、頂点をCPUで作る描き方と画素で比べる。ワールドは要らない。[GPUで形を作る描画](gpu-effects.md)を参照する。

### アンドロイドのアニメーション

新しい動作は `AndroidModel` が渡す動作開始からの時間 `t` で姿勢を決める。装備の描画レイヤーには同じフレームの `partialTick` が届く。行動に付随する動きには `android.stateTime(partialTick)`、行動をまたぐ周期運動には `android.animationAge(partialTick)` を使う。座標や向きがサーバーから tick ごとに届く場合は、クライアント側で前回値と今回値を保持し、その間の姿勢を描く。

`AndroidRenderer` と `AndroidModel` がワールドと装備画面の時刻、行動切り替え時の姿勢の補間を担当する。共通の描画テストは `AndroidKind.values()` から対象を列挙し、新しく登録した型も検査する。

```sh
bash ./gradlew --no-configuration-cache -I tools/review/android-weapon.gradle runClient
```

一人称の腕は、どのアンドロイドが画面にいても描かれなければならない（Fast/Fancy の武器の層は半透明の地形のまわりで別の描き先を使うため、描き先を戻し忘れると、そのあとの粒子・雲・天気・腕が見えない描き先へ描かれる）。次の検査は、全種類のアンドロイドを1体ずつ視界の左に立たせ、空の手の腕が右下に描かれた完成した画面を、アンドロイドのいない画面と比べる（Fancy と Fabulous。`-PhandGraphics=fancy` で絞れる）。成功ログは `SINGULO_HAND_REVIEW_COMPLETE`、画像は `build/hand-review/screenshots/`。

```sh
bash ./gradlew --no-configuration-cache -I tools/review/hand.gradle runClient
```

## 見本ワールド（手で確かめる）

0.30.0 はスーパーフラットワールド `run/saves/Singulo-0.30.0-Showcase` を使う。生成前に GameTest を一度実行し、地形設定の元になる `build/gametest/world/level.dat` を作っておく。生成後は通常の開発クライアントのワールド一覧からも開ける。

- 最初はクリエイティブで中央の監視モニターの前に立つ。画質比較と防音実験は南側にある。[各展示の操作と座標](../0.30.0/README.md#展示ワールドでの確認) を参照。
- 初回建設でカメラと制御盤の接続、画質、モニター28枚と発光中の人工空パネル364枚を検査し、`CAMERA_SHOWCASE_READY` を出す。各区画の印は `singulo_showcase_0_30_0_*.txt`。既存の展示は再建しない。
- 次のコマンドで作成または起動する。専用サーバーを使う場合は同意済みの `eula.txt` がサーバーの作業ディレクトリに必要。新規ワールドはクライアントで直接作成することもできる。

```sh
bash ./gradlew --no-configuration-cache -I tools/review/showcase.gradle runServer -PserverDir=build/showcase-server
bash ./gradlew --no-configuration-cache -I tools/review/showcase.gradle runClient
```

### 0.29.0 の見本ワールド

建設・採掘用の `run/saves/Singulo-0.29.0-Showcase` を開くときは `-Pshowcase029` を付ける。

- 出発点の西に設計図台・装置の自動建設・ドローンの空輸、東に建築スキャナーと東屋の再建、北に地中の掘削、南に水槽の記録と建設がある。西端の32×32生成場では模様入りの床と最大サイズの粒子加速器を試せる。[操作手順と座標](../0.28.0/README.md#展示ワールドでの確認) を参照。
- 東の階段の上に地形入りの露天採掘、その南に足場で地面まで削る小山、北に鉱石の抽出が断面で見える崖と岩を質量ペレットに変える岩山、さらに東の平地に上限の80×80の採掘場がある。[操作手順と座標](../0.29.0/README.md#展示ワールドでの確認) を参照。
- `runServer` で事前に作ると、開発プレイヤー `Dev` のオフライン UUID が各区画の所有者になる。200 tick 動かしてから保存して止まる。事前に作らずに `runClient` で開いた場合は、最初に入ったプレイヤーが所有者になる。
- 初回はクリエイティブで案内板の前に立つ。通路・各展示・初回移動にはそれぞれ `singulo_showcase_0_29_0*.txt` の印があり、再入場しても進捗や持ち物は維持される。やり直す場合はゲームを閉じ、専用ワールドのフォルダーを `run/saves` の外へ移してから再生成する。

```sh
# 作るだけ（画面を開かない）
bash ./gradlew --no-configuration-cache -I tools/review/showcase.gradle runServer -PserverDir=build/showcase-server -Pshowcase029
# 開く
bash ./gradlew --no-configuration-cache -I tools/review/showcase.gradle runClient -Pshowcase029
```

## JEIの配置・素材転送の検査

対象ローダーで GameTest を実行した後、次の手順で検証用ワールドを作る。NeoForge で試す場合は両方のコマンドの `forge` を `neoforge` に置き換える。準備スクリプトは検証用のコピーだけ `machines.stockUpgradeLimit` を 2,147,483,647 に設定する。実行中には設定を変えない。

```sh
python3 tools/review/prepare_jei.py --loader forge
bash ./gradlew -Ploader=forge --no-configuration-cache -I tools/review/jei.gradle runClient
```

最初に、隠しレシピ（`SecretRecipes`）がほかの素材を渡しても出ず、鍵の素材（記録者の光輪）を渡すと出ることを確かめる（`SINGULO_JEI_SECRET_RECIPE_COMPLETE`）。続いて、圧縮機（通常・質量）・ペルチェ冷却器・精密組立台を5言語で描画し、枠の重なりと範囲を検査する。`build/forge/jei-review/screenshots/` に画像を保存する。登録済みJEIハンドラから素材転送パケットを送り、精密組立台の通常転送でワームホール生成器コアの材料が1回分、Shift転送でタンクアップグレードの材料が8回分、それぞれ正しいマスに入ることを確認する。組立盤拡張アップグレードの装着時には、作業コンソール256回分を一括配置し、各マスの合計数がサーバーと画面で一致することも確認する。極端な設定の焼成炉では21億個の材料・製品を枠内に描画し、実機の精密組立台では拡張アップグレードと各材料を上限まで挿入し、全21マスの個数が画面と一致することを確認して撮影する（`SINGULO_EXTREME_STOCK_COMPLETE`）。成功ログは`SINGULO_JEI_LAYOUT_COMPLETE`（5言語）と`SINGULO_JEI_TRANSFER_COMPLETE`。さらに、移動したレシピ選択・入出力設定ポップアップ越しにJEIの矢印を操作できないこと、閉じると操作が戻ること、面設定の初期表示で正面を選べて回転後は裏面も選べることを検査する（`SINGULO_POPUP_INPUT_COMPLETE`）。検証後は通常の`build`を実行し、検証コードを製品JARから除外する。

精密組立台のクライアント検査では、無給電で完成見本が出ることと、組立台のレシピ一覧で製品にカーソルを合わせると配置図が出ることも確認する。`screenshots/assembly-selector-ja_jp-*.png`に日本語の配置図を保存し、材料アイコンが表示された位置を全21マスで照合する。残り寿命750のBE凝縮触媒を使うケースでは、給電後の完成品4個と失活触媒1個がそれぞれ専用枠に入った画面を`screenshots/assembly-spent-catalyst.png`に保存する。

## テストの追加・保守方針

- 新しいGameTestは`src/gameTest/java/`内の`*GameTests.java`へ置く。既存の`src/main/java/**/GameTests.java`もGradleの`gameTest`ソースセットに振り分け、製品JARには含めない。
- `@GameTestHolder`と`@PrefixGameTestTemplate(false)`を付け、メソッド名は全クラスで重複させない。新しい名前空間を作るときは、Gradleと検査ツールの既定一覧を更新する。
- 期待する件数を変更するときは、追加・削除した検証内容をレビューする。件数だけ合わせて成功扱いにしない。
- 試行回数を増やして失敗を隠さない。乱数は固定する。世界の時刻、設定、レシピを一時変更したら、失敗時にも復元する。
- ログインするテスト用プレイヤーは`TestScope.player`または`TestScope.ownPlayer`で管理する。`discard()`だけでは参加者一覧から消えない。
- 非同期の失敗・タイムアウトでも後始末する資源は`TestScope`で管理する。完了リスナーの前にバッチランナーが次のテストを準備することがあるため、完了リスナーから共有の強制読み込みチケットを解除しない。バッチが管理するチケットはバッチランナーに任せる。
- エンティティが実際に動く範囲をテンプレート内に収める。範囲外への移動が検証対象なら、読み込み完了を明示的に確認してから動かす。時間切れを伸ばすだけで済ませない。
- 長時間の数値積算は実際のコントローラー処理を直接呼び出す検査にできる。ただし、時間・電源網・移動・チャンク状態そのものを検証するテストは通常のワールドtickで行う。
- 在庫を使う処理は不足・満杯・部分完了・保存復元・素材や完成品の総数を確認する。シミュレーションが在庫を変更しないことも確認する。満杯のときに地面へ捨ててよい前提を置かない。

詳細な結果と所要時間は`build/reports/gametest/results.json`に出力する。チャンク待ちでは標準のテスト時間切れが始まらないことがあるため、120秒間どのテストも完了しない場合は検査サーバーを異常終了させる。これは成功条件の緩和ではなく、無期限の停止を検出するための監視である。

CIはForge・NeoForgeの通常／GUI各1、共通の描画連携1、Mekanism1の計4ジョブを並列に走らせる。描画連携のジョブは、専用ワールドの作成と実行環境の検証を兼ねて、通常ジョブに含まれる `singulo_rayleigh` のGameTestを再実行する。対象は [テスト名の一覧](../../tools/gametest-inventory.txt) で確認できる。

## 0.14.0のJEI 15検査

Forgeの既存CIジョブで全レシピ配置・実転送・ポップアップ操作・5言語×容量3段階を確認する。手順と互換性は[移植記録](../0.14.0/port-1.20.1.md)を参照。

## Create/Ponderの照明互換性

`python3 tools/review/prepare_ponder.py --loader forge`の後、`bash gradlew -Ploader=forge --no-configuration-cache -I tools/review/ponder.gradle -PwithEmbeddium -PwithOculus -PwithAlexsCaves runClient`で実際のCreate 6.0.8 / Ponder 1.0.91を起動する。NeoForgeは`--loader neoforge`と`-Ploader=neoforge`を指定する。Create単体は3つの追加modフラグを外す。

同じクライアントの`latest.log`に`AndroidWeaponTerrainMixin applied: terrain draws in LevelRenderer.renderLevel are wrapped`があることも確認する（ワールドの最初の描画で1回出る。Android武器の描画検査でも同じ行を確認する）。このMixinは`require = 0`で、他modが`LevelRenderer.renderLevel`を変えて包めなかった場合も起動を止めない。その場合は`AndroidWeaponTerrainMixin is not active`の警告を1回出し、Fast/Fancyの武器透過だけを無効にして通常のバッファで描く。描画の終了時にフレームの状態を初期化するため，空の描画が省略される場合も前フレームの状態を持ち越さない。適用の有無はMixinExtrasが設定プラグインの`postApply`より後に注入するため、実行時に包んだ地形描画が呼ばれたかで判定する。開発クライアントでは開発名のまま一致し、refmapの欠落（0.23.0の起動クラッシュ）を検出できないため、本番名（`m_109599_`・`m_172993_`）の対応は`tools/check_release_1201.py`の配布JAR検査で確認する。

プレスとシュートの各画面について、自然光0・パネル光15の実ワールドを準備してから、通常サイズのライトマップ、全256画素のプレビューとNoonバンクの一致、GPU補間、仮想Levelの分離、入れ子・例外時の状態復元を確認する。`SINGULO_PONDER_LIGHTING_COMPLETE`は2回、`SINGULO_PONDER_CAPTURE_COMPLETE`は各アイテム1回が必要。`check_ponder_png.py`で台座の画素も検査する。CIはForgeの既存ジョブ内でシェーダーパックなしの検査を行い、ジョブ数を増やさない。

Alex’s Cavesの更新置換との競合は、`rayleigh.gradle`の`-PwithEmbeddium -PwithAlexsCaves`でも検査する。このケースではDistant Horizonsを入れない（ACが同modの存在時に独自ライトマップ処理を無効化するため）。夜間・雨天・電源切替の4枚を`check_rayleigh_png.py`で比較する。

Validation client options generated by `tools/review/prepare_*.py` set only
`soundCategory_music:0.0`. Sound effects/master volume and personal game profiles are unchanged.
`tools/test_review_audio.py` verifies the disposable review configurations.
