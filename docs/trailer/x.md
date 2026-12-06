# X（Twitter）に載せるときの文面

公開したトレーラー: https://youtu.be/F83NHp4LqJU

- 動画: `build/trailer/video/singulo-trailer-x-1080p.mp4`（1920×1080・60fps・95 秒・約 224 MB）。4K の本編（約 911 MB）は X の上限（512 MB・2 分 20 秒）を超えるので、1080p に縮めた物を付ける。
- リンクは本文に入れず、自分への返信に書く（リンクのある投稿は表示が減りやすい）。
- 文字数は X の数え方（日本語は 1 字を 2、URL は長さによらず 23）で 280 まで。下の数はその数え方。

1080p の動画は、本編から作り直せる（`build/trailer/video` で）:

```sh
ffmpeg -y -i singulo-trailer.mp4 -vf scale=1920:1080:flags=lanczos -c:v h264_nvenc -preset p7 -tune hq -profile:v high -rc vbr -b:v 20M -maxrate 25M -bufsize 40M -pix_fmt yuv420p -c:a aac -b:a 192k -movflags +faststart singulo-trailer-x-1080p.mp4
```

## 日本語

本文（動画を付ける。228/280）:

```
温度差で電気を起こすところから、ブラックホールの炉まで。
技術MOD「Singulo」のトレーラーを作りました🎬

工場、働くアンドロイド、遺跡の番人、そしてブラックホール。
Minecraft 26.1.2 / 1.21.1 / 1.20.1 対応

#Minecraft #マイクラ #MOD
```

返信（109/280）:

```
フル画質（4K 60fps）はYouTubeで
https://youtu.be/F83NHp4LqJU

ダウンロードはCurseForgeから
https://www.curseforge.com/minecraft/mc-mods/singulo
```

## 英語

本文（動画を付ける。261/280）:

```
From a single temperature difference to a black hole reactor.
Here's the trailer for Singulo, my Minecraft tech mod 🎬

Factories, working androids, guarded ruins and real-time gravitational lensing.
Minecraft 26.1.2 / 1.21.1 / 1.20.1

#Minecraft #MinecraftMods
```

返信（105/280）:

```
Watch it in 4K 60fps on YouTube:
https://youtu.be/F83NHp4LqJU

Download on CurseForge:
https://www.curseforge.com/minecraft/mc-mods/singulo
```
