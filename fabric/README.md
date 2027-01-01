# Singulo for Fabric 1.21.1

通常のビルドは NeoForge 1.21.1 の 1.0.0（`84f97c76`）を基にした Fabric 移植版。
[1.0.0 で増えた内容と検証結果](PORT_1.0.0.md)、[RC2 での再比較](RC2_AUDIT.md)、[初回の比較と移植範囲](RC2_PORT.md)、
[旧実験版からの機械データ移行](LEGACY_MACHINES.md) を参照。

**新規ワールドを利用してください。** 旧 Fabric 実験版と NeoForge 版は保存形式に差がある。
これまでに作ったワールドは別のプロファイルに保管する。ベータ版で始めたワールドは、以後の Fabric 版でも使えるように保つ。

## 版番号

`<内容が同じ NeoForge 版>-beta.<回数>`。1.0.0 の内容の最初のベータ版は `1.0.0-beta.1`、Fabric 側だけを直したら `1.0.0-beta.2`、
1.0.1 を取り込んだら `1.0.1-beta.1` にする。正式版にするときは `-beta.N` を外す。
`beta` と数字の間の点は必須。Fabric Loader が `beta.2` と `beta.10` を数として比べられる。
公開の手順は [リリースの手引き](../docs/development/releasing.md#minecraft-1211-fabric-の公開手順) を参照。

## 導入

- Minecraft Java Edition 1.21.1、Java 21、Fabric Loader 0.16.14 以上、Fabric API 0.116.19+1.21.1 以上（1.21.1 用）。
- `build/libs/Singulo-<版>-1.21.1-Fabric.jar` と Fabric API を `mods` に置く。サーバーとクライアントには同じ版を入れる。
  Team Reborn Energy 4.1.0 と Night Config 3.8.1 は同梱。ライセンスは JAR 内の `THIRD_PARTY_LICENSES.txt`。
- 接続時に「Install the matching Singulo Fabric build for Minecraft 1.21.1.」と表示されたら、
  Singulo の JAR をサーバーと同じ版に交換する。通信の内容を変えたときは `ConfigFiles.CHANNEL` の番号を上げる。
- JEI（19.52 以降を推奨）、Jade、WTHIT、Sodium は任意。Jade と WTHIT はどちらか一方を使う。
  WTHIT 12.10.2 には Bad Packets 0.8.2 を追加する。
- 設定は `config/singulo-client.toml` と `config/singulo-server.toml`。
  ワールドごとの `serverconfig/singulo-server.toml` があれば優先する。
  ファイルを保存して内容が安定すると、ゲーム内に反映する。サーバー設定は起動時と `/reload` 成功時にも
  読み込み、接続中のプレイヤーに配信する。
  旧 Fabric ワールドに `singulo-cables.properties`、`singulo-transport.properties`、
  `singulo-ruins.properties` の設定があるときはワールド専用の TOML に引き継ぐ。

### オプションのパック

`build/distributions/` の ZIP は用途ごとに導入する。どちらも展開せずに使える。

- **Singulo HD**　`Singulo-HD-32x-1.21.1.zip` をクライアントの `resourcepacks/` に置き、
  リソースパック画面で選ぶ。`runClient` では同じパックが選択肢に表示される。
- **レシピ調整の例**　`Singulo-recipe-pack-example.zip` をサーバーの `config/singulo/datapacks/`
  または対象ワールドの `datapacks/` に置く。`/reload` の後、必要に応じて `/datapack enable` で有効にする。
  `/singulo recipe show singulo:kiln/steel_ingot_from_oxygen` で重ねた変更を確認できる。

## ビルド

Git、JDK 21、Python 3.10 以上（標準ライブラリのみ）を使用する。
以下のコマンドはリポジトリの **`fabric/` 内** で実行する。ルートの Gradle は NeoForge 用。

```sh
git cat-file -e '84f97c76d50e9779e515b5256d8733457fd6b23d^{commit}' || \
  git fetch --no-tags origin 84f97c76d50e9779e515b5256d8733457fd6b23d
bash ./gradlew build
bash ./gradlew runClient
```

配布物のハッシュを別の環境と比較するときは、両方で同じ JDK を使い、
`bash ./gradlew --rerun-tasks --no-build-cache build` で一括コンパイルする。
差分コンパイルでは無名クラスのコンストラクタに記録される引数名が変わる場合がある。

`runClient` のプロファイルは `run-rc2-client/`。開発用クライアントを閉じてから次の Gradle コマンドを実行する。
Windows では Git Bash のほか `gradlew.bat` も利用できる。
`python3` がない環境では、`uv python find 3.12` 等で取得した実行ファイルの絶対パスを
`-PportPython=/path/to/python` で指定し、以下の Python コマンドにも同じ環境を使う。
依存 MOD の追加起動には `-PwithJade`、`-PwithWthit`、`-PwithSodium` が使える。
JEI 19.57.0.451 の製品 JAR はこのブランチより新しい Loom で作られている。
開発ビルドは JEI の公開 API を参照する。`runClientProbe -PwithJei` は JEI の JAR を試験用プロファイルの
`mods/` に置き、Fabric Loader に読み込ませる。自分で操作するときは、配布用の Singulo JAR と JEI の
Fabric 版を通常の Fabric Loader 環境の `mods/` に入れる。

## 検証

```sh
bash ./gradlew validateAccessWidener build runGameTest
python3 -B tools/rc2/verify.py --jar build/libs/*-1.21.1-Fabric.jar \
  --live build/reports/rc2/registry.tsv --test build/reports/rc2/gametest.xml
python3 -B -m unittest discover -s tools/legacy -p 'test_*.py'
```

- `runGameTest` は Fabric の実機試験。登録 ID と通常レシピ、トランザクション、機器、遺構、建設などを検査する。
- `runParity` は移植元の GameTest。全件実行と、`-PtestClasses=クラス名,クラス名` による限定実行が可能。
  `--full` は全件実行の結果にだけ使う。
- `runReopen` は専用ディレクトリに通常地形のワールドを作成して別プロセスで再開する。
  初回は `build/run-rc2-reopen/world` が存在しない状態で実行する。既存ワールドは上書きしない。
  通常は地表観測拠点と周辺の機械を検査する。作成時に `-PprobeStructures` を加えると自然生成する全 9 種を
  探索し、隕石の核、保管庫、封印設備、研究所の施設範囲を記録する。再開時は記録した対象を自動で照合する。
  全種類の検査は新規チャンクの生成に時間がかかる。
- `runClientProbe` は新しい試験用プロファイルでクライアントを起動し、リソース・画面・通信を検証して終了する。
  狭い画面の端で長い説明文が折り返され、画面に収まることも調べる（`SINGULO_RC2_TOOLTIP_OK`）。
  最後にブロックエンティティ・エンティティ・アンドロイドの装飾をすべて並べ、描画品質 3 種類と 9 方向から描いて、
  例外と GL エラーがないことを確かめる。見た目の正しさは判定しない。
  Linux でディスプレイがない場合は `xvfb-run -a` を先頭に付ける。完了マーカーは `SINGULO_RC2_CLIENT_OK`。
  `-PprobeHdZip` を追加すると配布用 HD パックを試験環境に配置し、実際の描画用アトラスで 32×32 のテクスチャを確認する。
- `runClientProbe -PprobeCamera` は監視カメラ専用の試験。ブロックの設置、所有者・アクセス設定、携帯モニターを順に操作する。
  撮影対象を赤から青へ変更し、映像と画面の両方から 8×8 ピクセルの平均色を読み取る。
  画像は保存しない。カメラ撤去時のテクスチャ解放と終了時の GL エラーも検査する。完了マーカーは `SINGULO_RC2_CAMERA_OK`。
  CI のカメラ試験は `-PwithSodium` を付けて実行する。

```sh
bash ./gradlew runParity -PtestClasses=ConduitBoundaryGameTests,AndroidProgramGameTests
python3 -B tools/rc2/verify.py --parity build/reports/rc2/parity.json
bash ./gradlew runParity
python3 -B tools/rc2/verify.py --parity build/reports/rc2/parity.json --full

bash ./gradlew runReopen -PpersistencePhase=seed
bash ./gradlew runReopen -PpersistencePhase=reopen
python3 -B tools/rc2/verify.py --test build/reports/rc2/seed.xml --test build/reports/rc2/reopen.xml
bash ./gradlew runClientProbe
bash ./gradlew runClientProbe -PprobeCamera
bash ./gradlew runClientProbe -PprobeCamera -PwithSodium
```

## 移植コードの保守

`settings.gradle` は既定で [rc2.gradle](rc2.gradle) を使う。
`tools/rc2/stage.py` が固定コミットの Java とリソースを `git archive` で取得し、
共通の API 変換と [パッケージごとのパッチ](src/rc2/patches) を適用する。
シャロークローンでは最初に上記の `git fetch` が必要。Git 履歴のないソース ZIP には対応しない。
ローカルの NeoForge ソースや `src/generated/` は変更しない。

- Fabric 固有のコードは [src/rc2/java](src/rc2/java)、メタデータと Mixin 一覧は [src/rc2/resources](src/rc2/resources)。
- 共通 Java を変更する場合は下記の順に作業する。一時出力への変更は再生成で消えるため、必ず `save` で差分を保存する。
  新規クラスは `src/rc2/java` に置く。`save` は移植元にあるファイルのみ扱う。
- 移植元のテストは `stageParityJava`、`build/generated/rc2Parity/java`、`tools/rc2/gametests.py save` の同じ手順を使う。
  Fabric 固有のテストは `src/rc2Test`、`src/rc2Reopen`、`src/rc2ClientProbe` に分ける。
- [従来の実験版](LEGACY.md) はルートの 0.28.0 のソースを読むため、このブランチではビルドできない。
  必要なときは `experiment/fabric-1.21.1` のコミット `bc5806632` で `bash ./gradlew -PlegacyExperiment build` を実行する。出力は `build/legacy/`。
  旧版と現在の版の両方を同じ `mods` に入れない。

```sh
bash ./gradlew stageRc2Java
# build/generated/rc2/java 内で対象クラスを編集する
python3 -B tools/rc2/stage.py save build/generated/rc2/java
git diff -- src/rc2/patches
bash ./gradlew build runGameTest
```

### 新しい版の NeoForge を取り込む

`tools/rc2/rebase.py` が、今の固定コミットと新しいコミットの変換後のソースを比べ、Fabric の差分を三方向で統合する。
競合した所には印が残るので、手で直してから保存する。フォルダー名などの `rc2` は、既定のビルドを指す名前として残している。

```sh
python3 -B tools/rc2/rebase.py java <新しいコミット> build/rebase/java
python3 -B tools/rc2/rebase.py parity <新しいコミット> build/rebase/parity
# build/rebase/*/merged の競合を直し、tools/rc2/sources.py の REVISION を新しいコミットに変える
python3 -B tools/rc2/stage.py save build/rebase/java/merged
python3 -B tools/rc2/gametests.py save build/rebase/parity/merged
```
