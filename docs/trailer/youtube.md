# YouTube に載せるときの入力内容

公開した物: https://youtu.be/F83NHp4LqJU

- 動画: `build/trailer/video/singulo-trailer.mp4`（3840×2160・60fps・95 秒）
- サムネイル: `build/trailer/video/thumbnail.jpg`（1280×720・2 MB 未満。作り方は下の「サムネイル」）
- 区切り（チャプター）は、[cuts.json](../../tools/trailer/cuts.json) の並びから決めた。YouTube の決まり（最初が 0:00、3 つ以上、どれも 10 秒以上）を満たす。場面を入れ替えたら直す。

## タイトル

```
Singulo – From a Thermocouple to a Black Hole | Minecraft Tech Mod Trailer
```

日本語にするなら:

```
Singulo – 熱電対からブラックホールへ｜Minecraft 技術MOD トレーラー
```

## 説明

```
Start with a single temperature difference. End up running a black hole.

Singulo is a tech mod for Minecraft 26.1.2 / 1.21.1 (NeoForge) and 1.20.1 (Forge / NeoForge).

- Build animated multiblock machines and grow your factory
- Let androids craft, haul and guard your base
- Explore ruins of a lost civilization and fight their guardians
- Watch light bend around a black hole of your own

Download: https://www.curseforge.com/minecraft/mc-mods/singulo
GitHub: https://github.com/GenichiMaruo/Singulo
Support: https://ko-fi.com/graycat9

0:00 Penrose reactor
0:15 Workshop and androids
0:39 Heavy machinery
0:49 Sky room
1:00 Control room and ruins
1:10 Genesis Engine

Recorded in-game at 4K 60fps, no shader packs. Original music.

―――

温度差で電気を起こすところから、ブラックホールの炉まで。
Minecraft 26.1.2 / 1.21.1（NeoForge）と 1.20.1（Forge / NeoForge）向けの技術MODです。

・動く大型機械を組み立てて、工場を広げる
・アンドロイドに作業や運搬、警備をまかせる
・失われた文明の遺跡を探り、番人に挑む
・自分のブラックホールのまわりで、景色がゆがむ

ダウンロード: https://www.curseforge.com/minecraft/mc-mods/singulo

#Minecraft #MinecraftMods #NeoForge
```

## サムネイル

[thumbnail.py](../../tools/trailer/thumbnail.py) で作る。炉の場面（`base_reactor.mp4` の 3.5 秒目）の 4K の絵を、ブラックホールが右寄りに来るよう切り出し、左を暗くして文字を載せる。

- 題名: `SINGULO`（Segoe UI Black。横 640 ピクセルに収まる大きさ）
- 黄色の 2 行: `FROM A THERMOCOUPLE / TO A BLACK HOLE`（Bahnschrift SemiBold。長い方の行が横 520 ピクセルに収まる大きさ）
- いちばん下の行: `Minecraft 26.1.2 / 1.21.1 / 1.20.1  Tech Mod`（Bahnschrift）

```sh
uv run --no-project --python 3.12 --with pillow python -I tools/trailer/thumbnail.py --ffmpeg <ffmpeg.exe のパス>     [--font impact.ttf] [--font-style Bold] [--sub-font AGENCYB.TTF] [--sub-font-style SemiBold]     [--at 3.5] [--out build/trailer/video/thumbnail.jpg]
```

`--font` は題名の字体（`C:/Windows/Fonts` の中の名前かパス）、`--font-style` は可変字体の太さの名前（`bahnschrift.ttf` の `Bold` など）。`--sub-font`・`--sub-font-style` は黄色の 2 行の字体（可変でない字体を使うときは `--sub-font-style none`）。既定は、見比べて選んだ組み合わせ（題名 Segoe UI Black・黄色の行 Bahnschrift SemiBold）。見比べ用に作った物は `build/trailer/video/thumbnails/` にある。題名の 7 つは `compare.jpg`、黄色の行の 8 つ（題名は既定の字体）は `compare-sub.jpg` に並べてある。

| ファイル | 字体（`--font`） |
| --- | --- |
| 1-segoe-ui-black | `seguibl.ttf`（既定） |
| 2-impact | `impact.ttf` |
| 3-agency-fb | `AGENCYB.TTF` |
| 4-eras-bold | `ERASBD.TTF` |
| 5-copperplate | `COPRGTB.TTF` |
| 6-century-gothic | `GOTHICB.TTF` |
| 7-bahnschrift | `bahnschrift.ttf` と `--font-style Bold` |

| ファイル | 黄色の行の字体（`--sub-font`） |
| --- | --- |
| sub-1-bahnschrift | `bahnschrift.ttf` と `--sub-font-style Regular` |
| sub-2-bahnschrift-semibold | `bahnschrift.ttf`（既定） |
| sub-3-agency-fb | `AGENCYB.TTF` と `--sub-font-style none` |
| sub-4-eras-demi | `ERASDEMI.TTF` と `--sub-font-style none` |
| sub-5-century-gothic | `GOTHICB.TTF` と `--sub-font-style none` |
| sub-6-copperplate | `COPRGTL.TTF` と `--sub-font-style none` |
| sub-7-franklin-demi | `FRADM.TTF` と `--sub-font-style none` |
| sub-8-ocr-a | `OCRAEXT.TTF` と `--sub-font-style none` |

対応する版を増やしたら、`thumbnail.py` の版の行、`cuts-shorts.json` の最後の文字、説明・タグの版を直す。

## タグ

```
Minecraft, Minecraft mod, tech mod, NeoForge, Forge, Minecraft 26.1.2, Minecraft 1.21.1, Minecraft 1.20.1, black hole, Penrose reactor, gravitational lensing, multiblock, androids, Singulo, マイクラ, MOD
```

## ショート

- 動画: `build/trailer/video/singulo-short.mp4`（1080×1920・60fps・55.5 秒。最後のロゴに題名・対応する版・CurseForge の文字が出る。作り方は [README.md](README.md) の「ショート動画（縦）」）
- サムネイル: `build/trailer/video/thumbnail-short.jpg`（1080×1920）。上げる画面にサムネイルを選ぶ欄があれば、これを使う。動画の中の 1 コマしか選べないときは、炉の場面の最初の 1 秒あたりを選ぶ。
- 本編を上げてから上げ、「関連動画」に本編を選ぶ（ショートの説明欄のリンクは押せないので、本編へはここから飛ばす）。
- タイトルは 100 字まで。本編と同じ「名前 – … | Minecraft Tech Mod」の形にして、何ができるかは書かない（映像で見せる）。`#Shorts` はなくてもショートになるが、付けておく。最後の結末（創世炉の銀河）はタイトルにも説明にも書かない。

タイトル:

```
Singulo – Official Trailer | Minecraft Tech Mod #Shorts
```

日本語にするなら:

```
【マイクラMOD】Singulo 公式トレーラー #Shorts
```

説明:

```
Start with a single temperature difference. End up running a black hole.
Singulo is a tech mod for Minecraft 26.1.2 / 1.21.1 (NeoForge) and 1.20.1 (Forge / NeoForge).
Factories, working androids and ruins with guardians.

Full trailer in 4K 60fps: tap the related video.
Download: search "Singulo" on CurseForge

温度差で電気を起こすところから、ブラックホールの炉まで。
工場、働くアンドロイド、番人のいる遺跡。フルのトレーラー（4K）は関連動画から。

#Minecraft #MinecraftMods #マイクラ #Shorts
```

## そのほかの設定

- カテゴリ: ゲーム（ゲームのタイトルは Minecraft）
- 子ども向けではない
- 言語: 英語（日本語の説明は説明欄の後半）
