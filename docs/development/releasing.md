# CurseForge ファイルのアップロード

Actionsを利用できない場合の、同じ成功CI成果物と来歴検証を使う経路は
[ローカルCurseForge公開](local-curseforge.md)を参照。アップロードには別途の明示承認と作者画面での全状態確認が必要。

## Minecraft 1.21.1 Fabric の公開手順

`1.21.1-fabric` ブランチの [公開ワークフロー](../../.github/workflows/publish-curseforge.yml) は Fabric 版だけを公開する。**手動実行のみ**で、タグの push では公開しない。
以降の節は、移植元の NeoForge 版の手順（`1.21.1` ブランチで行う）。

1. `fabric/gradle.properties` の `mod_version` と、変更履歴 `docs/curseforge/changelog-<版>-fabric.md` を更新した PR を `1.21.1-fabric` に出す。版の付け方は [fabric/README.md](../../fabric/README.md#版番号)。
2. PR validation の全ジョブ（ビルドと Fabric の試験、移植元の試験 2,116 件、実クライアント 3 種）を通す。PR はマージ先の最新を取り込んだ状態にする。
3. PR をマージし、**マージコミット**に `v<版>-1.21.1-Fabric`（例: `v1.0.0-beta.1-1.21.1-Fabric`）のタグを付ける。既存のタグは動かさない。
4. Actions の Publish CurseForge を `1.21.1-fabric` から実行する。`verified_run_id` は成功した PR validation の実行 ID、`release_tag` は上のタグ、`release_type` は通常 `auto`（`-beta.N` は Beta、`X.Y.Z` は Release）。

   ```sh
   gh workflow run publish-curseforge.yml --ref 1.21.1-fabric -f verified_run_id=<ID> -f release_tag=v<版>-1.21.1-Fabric -f release_type=auto
   ```
5. ワークフローは、タグ・PR・CI が試験したソースの一致と試験の結果を `verified_release_fabric.py` で確かめ、CI が作った JAR を作り直さずに送る。送信前に `verified_release_fabric.py check` を手元で実行すると、書き込みなしで同じ照合ができる。
6. 送信後に、CurseForge のファイルの状態と、依存関係（Fabric API は必須、JEI は任意）を確かめる。失敗したときは再実行せず、先に CurseForge の登録状態を調べる。

- 配布ファイルは `Singulo-<版>-1.21.1-Fabric.jar`。HD パックとレシピの例は CI の成果物にだけ入る。
- Modrinth への公開は Fabric 版では用意していない。`publish-modrinth.yml` は NeoForge 版用で、このブランチからは動かない。
- [ローカル公開](local-curseforge.md)も NeoForge 版と 1.20.1 用。
- CurseForge の説明文は全ローダーで共通。[description.md](../curseforge/description.md) を作者画面に貼る。

## 対象と配布ファイル

Minecraft 1.21.1は0.9.0以降NeoForgeのみ。Forge版の最終版は0.8.1。1.20.1のForge / NeoForge版は`1.20.1`ブランチで扱う。

| Minecraft / ローダー | ブランチ | 手元でのビルド | 配布ファイル |
| --- | --- | --- | --- |
| 1.21.1 / NeoForge | `1.21.1` | `./gradlew build` | `build/libs/Singulo-<版>-1.21.1N.jar` |
| 1.21.1 / Fabric | `1.21.1-fabric` | `fabric/` で `./gradlew build` | `fabric/build/libs/Singulo-<版>-1.21.1-Fabric.jar` |
| 1.20.1 / Forge | `1.20.1` | `./gradlew -Ploader=forge build` | `build/forge/libs/Singulo-<版>-1.20.1F.jar` |
| 1.20.1 / NeoForge | `1.20.1` | `./gradlew -Ploader=neoforge build` | `build/neoforge/libs/Singulo-<版>-1.20.1N.jar` |

`<版>`は対象ブランチの`gradle.properties`の`mod_version`。`N`はNeoForge、`F`はForge。

### JAR命名と配布区分

- 0.26.0以降の配布JARはJavaのみで、Minecraft版・ローダーごとに1本とする。ファイル名は `Singulo-<版>-<Minecraft><ローダー>.jar`。ネイティブライブラリ・JNI・`System.load`は含めない。0.24.0以降のJARがCurseForgeの自動審査で「failed processing, this could be caused due to obfuscated code or corrupt files」となり手動審査に回ったため（経緯と検証は[0.26.0の安全な配布構成](../0.26.0/safe-distribution.md)）。
- JARは`javac`のクラスファイルと元のリソースをそのまま収める。クラスの書き換え（`LocalVariableTable`の削除・ASMでの再構築）やPNGの再圧縮はしない。
- `check_release_1211.py`は[`distribution_safety.py`](../../tools/distribution_safety.py)でZIPの整合性、ネイティブコードとその読み込みがないこと、主要クラスの`LocalVariableTable`を検査し、満たさないJARを拒否する。
- 表示名は原則としてJAR名から `.jar` を除いたものとし、Beta / Releaseは名前に含めない。送信済みの0.24.0（表示名のみ `-native`）、0.24.1（Javaのみ）、0.25.x（Rust同梱）は改名・再送しない。
- 1.20.1・26.1.2のブランチは、それぞれの0.26.0への移植で同じ構成にする。

手元のビルドは確認用。正式な送信には、下記の成功済みCI成果物を使用し、公開直前に再ビルドしない。

## Minecraft 1.21.1の公開手順

[公開ワークフロー](../../.github/workflows/publish-curseforge.yml)は**手動実行のみ**。タグのpushだけでは公開しない。

1. `mod_version`と対象版の[変更履歴](../curseforge)を更新したPRで、PR validationを成功させる。[現行の検査手順](testing.md)とPR validationの必須ジョブを通過させる。過去版のテスト件数を使わない。
2. PRを`1.21.1`へマージし、マージ後のソースが成功CIの検証対象ツリーと一致することを確認する。
3. マージコミットに`v<mod_version>`タグを作成する。既存タグは移動しない。
4. ActionsのPublish CurseForgeを`1.21.1`から実行する。`verified_run_id`に成功したPR validationの実行ID、`release_tag`に上記タグ、`release_type`に通常`auto`を指定する。
5. タグ・PR・実際のCI検証ツリー・JARの版とローダー・GameTestとGUI完了を検証してから、そのCIのJARをCurseForgeへ送信する。

`curseforge`環境の`CURSEFORGE_PROJECT_ID`（SecretまたはVariable）と`CURSEFORGE_TOKEN`（Secret）を使う。トークンをファイルへ記載しない。

版番号は`X.Y.Z`形式。公開候補は`X.Y.Z-rcN`（Nは1以上。例: `1.0.0-rc1`）で、タグは`v1.0.0-rc1`、変更履歴は`changelog-1.0.0-rc1.md`。`auto`では0.x.yと`-rcN`をBeta、1.0.0以降の正式版をReleaseとする。手動で`beta`・`release`・`alpha`も指定できる。

1.20.1の公開は[そのブランチのワークフロー](https://github.com/GenichiMaruo/Singulo/blob/1.20.1/.github/workflows/publish-curseforge.yml)に従う。1.21.1の実行ID・タグ・JARを転用しない。

## CurseForgeでの登録内容

| Minecraft | ローダー | Java |
| --- | --- | --- |
| 1.21.1 | NeoForge | 21 |
| 1.20.1 | Forge / NeoForge（ファイル別） | 17 |

- Environment: Client / Server。
- Related projects: JEIとMekanismはOptional Dependency。
- Changelog: 対象版の`docs/curseforge/changelog-<版>.md`（Markdown）。
- Description: [description.md](../curseforge/description.md)。
- License: `gradle.properties`の`mod_license`に合わせる。

## 送信後

GitHub Releaseには変更履歴とCurseForgeの案内だけを掲載し、配布JARを添付しない。

正式版（Release）の公開が終わると、GitHub Releaseに「Latest」が付く。BetaとAlphaはPre-releaseのままで、「Latest」は付かない。

公開処理は送信前に添付ファイルのないdraftを予約する。失敗時はCurseForgeの登録状態とdraftを確認し、成功済みの送信を再実行しない。送信成功とCurseForgeの審査・一般公開は別なので、公開一覧と配布ファイルも確認する。


## Modrinth publishing

Modrinth distribution is supported alongside CurseForge. GitHub Releases still contain no distribution JARs.

- Environment `modrinth`: secret `MODRINTH_TOKEN` with **Create versions** only, and secret or variable `MODRINTH_PROJECT_ID=8KO6x1Ol`.
- The project must first be approved and publicly readable. The workflow stops while it is under review.
- Run **Publish Modrinth** manually from this Minecraft branch, using the same successful PR validation `verified_run_id` and immutable `release_tag` as CurseForge. On 1.20.1, use the F or N tag for the corresponding loader and dispatch once for each loader.
- Existing provenance, exact source-tree, GameTest and GUI checks promote the tested CI JAR without rebuilding. Tags and versions are not changed. CurseForge publication does not automatically trigger Modrinth.
- Versions use `<mod_version>-<minecraft><F|N>`; both sides are required, JEI and Mekanism are optional. `release_type=auto` selects Beta for 0.x and release candidates (`X.Y.Z-rcN`, e.g. `1.0.0-rc1`) and Release for stable 1.0.0 and later, or select a channel explicitly.
- All Modrinth publications are serialized across branches. An existing version with exactly matching filename, SHA-512, Minecraft version, loader and channel is skipped. Any collision stops for manual inspection. The already uploaded 0.14.1 files must not be duplicated.
- A failed/uncertain upload is never automatically retried. Inspect Modrinth and the `modrinth-receipt-*` workflow artifact before rerunning; the receipt records whether a POST began. Do not overwrite existing files. Publication does not create or alter GitHub Releases or submit the project for moderation.
- Run `python3 -m unittest discover -s tools -p test_publish_modrinth.py` to check upload safety without uploading.
