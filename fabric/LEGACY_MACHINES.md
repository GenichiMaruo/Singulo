# Fabric 実験版の機械データを引き継ぐ

比較元は `experiment/fabric-1.21.1` の `e41a7f12` 通常 JAR、比較先は NeoForge 1.21.1 RC2 `349fc2c3` を基にした Fabric 版。両方とも Java Edition 1.21.1。以下では ID の先頭の `singulo:` を省略する。

**旧ワールドを直接新しい JAR で開かないこと。** 旧版には専用 ID の機械、ドロップレット単位の液量、別の組立スロット配置がある。変換せずに開いて保存すると、データが読めず失われる可能性がある。新規ワールドには以下の操作は不要。

## 変換手順

1. 旧版で加工を完了し、圧縮機を通常モードに戻す。触媒反応器の水と液体窒素は一方を空にする。ポンプを止め、受電器を放電する。ゲームとサーバーを終了し、元ワールドをバックアップする。
2. リポジトリ直下で検査を実行する。Python 3.10 以上の標準ライブラリのみ使用する。Windows では `python3` を `uv run --no-project --python 3.12 python` に置き換えられる。

   ```sh
   python3 -B fabric/tools/legacy/migrate.py /saves/old
   ```

3. 対象機械の件数、変換対象外のブロックエンティティ、異常箇所を確認する。検査が通った場合だけ、未作成の別フォルダーを指定して複製を作る。

   ```sh
   python3 -B fabric/tools/legacy/migrate.py /saves/old --output /saves/rc2-copy
   ```

4. 新版で複製を開き、残量・組立盤・搬入出面・触媒・隣接機器を確認する。元ワールドとバックアップは残す。

指定なしは読み取り専用。複製時も全ディメンションの `region/*.mca` を先に検査し、作業用の複製に対して再検査・変換する。既存の出力先、元ワールド配下、ロック中のセーブ、作業中の元ワールドのファイル変更、破損したリージョンヘッダーや変換対象の NBT、LZ4、外部 `.mcc`、未知の在庫配置を検出すると出力しない。変換済みフォルダーには `singulo-machine-migration.txt` を作り、同じフォルダーを再変換しない。gzip・zlib・非圧縮のリージョンに対応する。

変換前にアイテム ID の書式・個数・コンポーネントの NBT 型を検査する。外部 MOD の登録内容や個別コンポーネントの意味までは検証できない。複製を開く環境にも、保存したアイテムを提供する MOD が必要。

## 加工機械の対応表

旧 `ProcessingStation`・`ProcessingMachine` と RC2 の `MachineType`・`MachineBlockEntity` を照合した。表のスロット数は機械本体の合計で、増設分は空。旧入力、出力、強化枠の順序は精密組立機以外で共通。通常のブロック ID はすべて同じ。

| ブロック | 旧 BE → 新 BE | 旧枠 → 新枠 | 新タンクの順序 |
| --- | --- | --- | --- |
| `kiln` | `machine` 維持 | 4 → 5 | 酸素 |
| `compressor` | `machine` 維持 | 4 → 4 | ヘリウム |
| `peltier_cooler` | `machine` 維持 | 2 → 3 | 水 |
| `electrolyzer` | `machine` 維持 | 1 → 2 | 水、水素、酸素 |
| `archive_terminal` | `machine` 維持 | 6 → 7 | なし |
| `precision_assembler` | `machine` 維持 | 26 → 本体 6 ＋ 盤 21 | なし |
| `catalytic_reactor` | `machine` 維持 | 8 → 9 | 水または液体窒素の 1 本 |
| `cooling_tower_controller` | 同名の専用 BE 維持 | 7 → 8 | ヘリウム・水・溶岩のいずれか、液体窒素、液体ヘリウム |
| `laser_cooler` | `laser_cooler` → `machine` | 8 → 8 | 液体窒素、液体ヘリウム |
| `entanglement_synthesizer` | `entanglement_synthesizer` → `machine` | 8 → 8 | 液体窒素 |

精密組立機の旧 0–20 は同じ順序で `assembly_grid` 0–20 に移す。旧 21、24、22、23、25 を順に本体 0–4（製品・触媒・速度・容量・失活触媒）へ割り当てる。本体 5 は新しい在庫拡張用。旧 `pending_returns` は `assembly_returns` へ移し、触媒マガジンの `loaded` と `returns`、各スタックのコンポーネントは保持する。

液量は 81 droplets = 1 mB。各タンクは空か `Fluid` 内に `id`・`amount` を持つ形式に変換する。1 mB 未満の余り、同じタンクに入る複数の液体、未知の液体欄、範囲外・重複したスロット、読み込めない個数や形式のアイテム、上限を超える蓄電、支払い済みの進行中レシピ、選択中の質量レシピは自動変換しない。旧版で解消し再検査する。エネルギー、通常の質量蓄積・素材記録、有効状態は維持する。旧圧縮機の再読込で書き出される空パス `minecraft:` はレシピ未選択として扱う。

## 発電・貯蔵・配線・配管と周辺機器

| 旧通常版の機器 | BE ID と保存データ |
| --- | --- |
| `thermoelectric_generator` | 同名。FE・発電端数・融解進捗を維持。`fabric_cold_source` を `meltSource` へ移す。 |
| `hydrogen_fuel_cell` | 同名。水素 16,000 mB、酸素 8,000 mB。旧 `generation_fraction_units` は 135 で割って発電端数へ変換し待機状態を維持。 |
| `smes_cell`・`smes_module` | 同名。`energy` と `charge` の 2 枠を維持。 |
| `copper_wire`・`superconducting_cable`・`topological_wire`・`horizon_bus` | 共通 `cable`。`pending_power` を維持。経路と可視化は再計算。 |
| `fluid_pipe`・`vacuum_jacketed_pipe`・`superfluid_conduit`・`horizon_duct` | 共通 `fluid_pipe`。独立の液量を保存しない。 |
| `fluid_pump` | 同名。閉止面・次の出口・残 FE を維持。旧液量と支払い端数は 81 で割り切れる場合のみ変換。`tickCredit` の未使用値 −1 は維持。 |
| `cover_frame`・`video_cable` | 旧版の枠はブロック状態。新版の信号線は被覆用の `signal_cable` BE を使用する。旧版に挿入ブロック用の BE データはない。 |
| `fluid_canister` | アイテムの `canister_fluid` は既存の `fluid` と `droplets` を読み書きできる。1 mB に満たない分も丸めず、分数で表示する。 |
| `cosmic_muon_collector`・`void_collector`・`deep_sea_collector` | 各同名。出力 1 枠と進捗を維持。 |
| `food_printer` | 同名。素材・カートリッジ・製品の計 7 枠、選択・進捗・FE を維持。 |
| `gravity_lift`・`gravity_panel_receiver` | 同名。リフトの長さ・制限・速度・見た目・FEを維持。受電器の `SkyPendingFe` が残る場合は中断。 |

## 旧通常版と移植版の登録 ID の比較

同じ 1.21.1 の専用サーバーで、通常版の起動後に `singulo` 名前空間を列挙した。レシピと進捗は標準データの読込結果を含む。テスト専用・開発用の機械は旧版の通常登録に含めない。別名を除いた登録 ID の全件は [rc2-registry.tsv](rc2-registry.tsv) を参照。

| 種類 | 旧通常版 | 移植版 | 共通 ID | 旧版のみ |
| --- | ---: | ---: | ---: | ---: |
| `advancement` | 9 | 80 | 9 | 0 |
| `armor_material` | 0 | 2 | 0 | 0 |
| `block` | 138 | 343 | 138 | 0 |
| `block_entity_type` | 30 | 101 | 28 | 2 |
| `creative_mode_tab` | 1 | 1 | 0 | 1 |
| `data_component_type` | 16 | 34 | 16 | 0 |
| `entity_type` | 7 | 34 | 7 | 0 |
| `fluid` | 5 | 14 | 5 | 0 |
| `item` | 234 | 638 | 234 | 0 |
| `menu` | 12 | 31 | 10 | 2 |
| `recipe` | 235 | 633 | 235 | 0 |
| `recipe_serializer` | 2 | 4 | 2 | 0 |
| `recipe_type` | 1 | 1 | 1 | 0 |
| `sound_event` | 17 | 307 | 17 | 0 |
| `trigger_type` | 1 | 1 | 1 | 0 |
| `worldgen/structure_piece` | 2 | 9 | 2 | 0 |
| `worldgen/structure_type` | 3 | 5 | 3 | 0 |

- 旧版の `entanglement_synthesizer` と `laser_cooler` のブロックエンティティは、在庫とタンクを変換してから `machine` に変更する。対応するブロックとアイテムの ID は同じ。
- クリエイティブタブは `singulo` から `main` へ移り、`cosmic_muon_collector` と `fluid_pump` は共通の `device` メニューを開く。これら 3 件の旧 ID は別名として使える。タブやメニューはセーブの機械データに含まれない。
- ID が同じでも在庫の配列や量の単位は異なる場合がある。比較表だけではセーブを直接読めるとは限らない。

## 対象範囲と検証

対象は上表の旧通常版の機械。試験用・開発用の機械、NeoForge ワールドからの移行、他 MOD、プレイヤー・エンティティのデータ、外部設定、データパック、機械以外の専用データは変換しない。対象外の Singulo の BE は件数を報告し、複製に元データを残す。検査成功はそれらの動作保証を含まない。

旧通常 JAR の資産と RC2 の生成資産をパスで比較した結果、ブロック状態 147 件とアイテムモデル 299 件（派生モデルを含む）は全件対応する。資産の件数と登録されたゲーム要素の数は別に集計する。

旧通常版の専用サーバーで上記の 29 種を配置し、保存後に停止した検証ワールドでも変換を実施した。8 リージョン・1,597 チャンクを検査し、機械を含む 2 チャンクだけを更新した。出力を再読込し、対象の 29 台のデータがそれぞれ変換結果と一致し、チャンク内の機械以外の値が変わらないことを確認した。

別途、旧版で各機械を設置した直後と、公開 API から搬入を試した後の計 58 件の NBT を採取した。変換後、移植版の専用サーバーで各ブロックに対応するエンティティを NBT から生成して再保存した。アイテム 14 個、4,173 FE、10,530 droplets（130 mB）を含む保存内容を照合し、燃料電池の発電端数 0 は移植版の保存形式に合わせて省略した。

合成した Java 版の NBT と Anvil リージョンによる自動試験を次のコマンドで実行できる。

```sh
python3 -B -m unittest discover -s fabric/tools/legacy
```
