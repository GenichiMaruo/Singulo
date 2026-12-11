# テストの実行と追加

## 全体の検証

Minecraft 1.20.1 / Java 17 / Forge・NeoForge。各ローダーで全 GameTest と配布 JAR の確認を行う。共有の互換テストは Forge で行う。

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

GUIの自動操作は`tools/review/`に置く。機械の固定データによる画面は、画面切替後に実際の描画が2フレーム完了してから撮影する。単にtickが一定回数過ぎるのを待たない。全250枚について、画像の存在・寸法・黒画面でないことを検査し、文字と状態表示、インベントリ、資材口のツールチップは追加の画素検査を行う。

PNGはPillowで読み取る。旧デコーダーとの全RGB値の一致を確認している。撮影数や検査範囲を変更するときは、CI、画素検証、公開用の証跡確認、その単体テストを一緒に更新する。

### 描画Modとの互換性

`rayleigh.gradle` のSodium検査では、標準シェーダーとSinguloが補正したシェーダーの両方をGPU上でリンクする。`SINGULO_SODIUM_LIGHTMAP_BIND_COMPLETE 256` は、前者に渡した16×16の全画素が自然光と一致し、後者は16×512の拡張照明を使い、外部テクスチャはどちらにもそのまま渡ったことを示す。地形の再構築を要求した直後にもパネルを4回切り替え、静止したカメラで床の画素が毎回基準の明るさに戻ることを検査する。

`occlusion.gradle` は、FancyとFabulousで重力レンズの手前を壁が覆う9場面を検査する。発光とレンズの描画中に他の描画バッチを保留したまま、読み取り先と書き込み先を別々に設定し、描画後の状態を照合する。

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

その版の追加を、動いている状態で並べたスーパーフラットのワールドを作って開く（GameTest を先に一度実行して `build/gametest/world/level.dat` を作っておく）。版ごとに作り直し、前の版で確かめた展示は片付ける（前の版の展示は git の履歴にある）。今は 0.27.0 で、ワールドは通常の `run/` の `saves/Singulo-0.27.0-Showcase`。ワールドに印のファイル（`singulo_showcase_0_27_0.txt`）を残すので、2回目からは組み立てない。作り直すときはフォルダーを消す。

- 画面を開かずに作る: 専用サーバー（`runServer`。サーバーのファイルは `-PserverDir` のフォルダーに置き、`run/` を汚さない）が `run/saves` のワールドを直接開き、開発用のプレイヤー「Dev」（オフラインの UUID）を持ち主にして組み立て（`SINGULO_SHOWCASE_BUILT`）、200 tick 動かしてから保存して止まる（`SINGULO_SHOWCASE_SAVED`）。
- 作っていなければ、`runClient` で初めて入ったときに組み立てる。どちらでも、初めて入ったときにクリエイティブにして測量メガネを渡し、出発点へ運ぶ。

出発点から東へ通路が伸びる。出発点の箱に 0.27.0 で足した物が入っている。

- 南側: 制御ターミナルの表示（プログラムが2秒ごとに、装置のない状態表示灯3つと看板2枚を `set_lamp`・`set_sign` で書く。看板1は「名前だけ」の表示、看板2は色なしの行と色つきの行を交互に出す）、組立ステーション（しゃがんで右クリックで入れられる物の箱）、施設転写機（4段階のアイコンを額縁に。平らなワールドに本来の遺構の所はないので、探すと「見つからない」）、降下ポッド（7秒ごとに落とす）。
- 北側: 待ち伏せジャマー塔（届く所の遺構のアンドロイドに8秒ごとに妨害の波）、重力井戸の罠と破砕型（11秒ごとに罠が働き、そのたびに破砕型が振り切りの構えになる。左の罠は働かせない比べる用）、防衛戦の舞台、砲台の射撃場（東の端。歩くハスクと空に浮かぶブレイズを5秒ごとに補って撃たせる）。
- 防衛戦の舞台: 誘引ビーコンを「波の来ない防衛戦」（段階5）にし、落ちる場所の予告（指揮官1つ・ふつう4つ）を、ポッドが出る前に書き直し続ける（ポッドも部隊も降りない）。奥にシールドの塔（電力と触媒つき）があり、ドームの縁のすぐ外の指揮官が吸い取りの線を出す。もう1体の指揮官は8秒ごとに増援の合図をする。範囲にいると、ボスバーの下に戦況の知らせを5秒ごとに組で出す（波と指揮官・合図と増援・吸い取りとシールド停止・合図を止めた）。矢印は予告の柱と指揮官を指す。
- 展示のアンドロイドは動かない（AI なし）。印（エンティティのタグ `singulo_showcase_*`）で探し、いなければ出し直すので、倒しても戻る。防衛戦の印（破砕型・吸い取り・合図）は保存しないので、毎秒付け直す。

```sh
# 作るだけ（画面を開かない）
bash ./gradlew --no-configuration-cache -I tools/review/showcase.gradle runServer -PserverDir=build/showcase-server
# 開く
bash ./gradlew --no-configuration-cache -I tools/review/showcase.gradle runClient
```

## JEIの配置・素材転送の検査

JEIの配置・素材転送だけを確認する場合は、`prepare_gui.py`と同様に`build/gametest/world`を`build/jei-review/saves/Review`へ複製し、`build/jei-review/options.txt`に`guiScale:2`を指定して、次を実行する。

```sh
bash ./gradlew -Ploader=forge --no-configuration-cache -I tools/review/jei.gradle runClient
```

圧縮機（通常・質量）・ペルチェ冷却器・精密組立台を5言語で描画し、枠の重なりと範囲を検査する。`build/jei-review/screenshots/`に画像を保存する。登録済みJEIハンドラから素材転送パケットを送り、精密組立台の通常転送でワームホール生成器コアの材料が1回分、Shift転送でタンクアップグレードの材料が8回分、それぞれ正しいマスに入ることを確認する。組立盤拡張アップグレードの装着時には、作業コンソール256回分を一括配置し、各マスの合計数がサーバーと画面で一致することも確認する。極端な設定の焼成炉では21億個の材料・製品を枠内に描画し、実機の精密組立台でも21億個を同期して撮影する（`SINGULO_EXTREME_STOCK_COMPLETE`）。成功ログは`SINGULO_JEI_LAYOUT_COMPLETE`（5言語）と`SINGULO_JEI_TRANSFER_COMPLETE`。さらに、移動したレシピ選択・入出力設定ポップアップ越しにJEIの矢印を操作できないこと、閉じると操作が戻ること、面設定の初期表示で正面を選べて回転後は裏面も選べることを検査する（`SINGULO_POPUP_INPUT_COMPLETE`）。検証後は通常の`build`を実行し、検証コードを製品JARから除外する。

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

CIはForge・NeoForgeの通常／GUI各1、共通の描画連携1、Mekanism1の計4ジョブを並列に走らせる。描画連携ジョブの9件は、専用ワールドの作成と独立した実行環境の検証も兼ねるため、通常ジョブとの重複を意図して残している。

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
