# Singulo 0.27.2 (Minecraft 1.21.1 / NeoForge)

## Sodium 0.8との互換性

0.27.0では、Sodium 0.8.13を入れるとワールド参加時にクラッシュした。Sodium 0.6系向けのチャンク再描画補助が、0.8系で廃止された `ChunkUpdateType` を参照していたためである。

旧方式のクラスとメソッドがある場合だけ、この補助を適用する。Sodium 0.8系では、実行中の処理が終わった後に保留中のチャンクを再確認する処理がSodium自身にあるため、旧版向けの補助は適用しない。Rayleighパネル用の照明や他の描画処理は無効にしない。

参考: [Sodium 0.8.13 のチャンク再描画処理](https://github.com/CaffeineMC/sodium/blob/mc1.21.1-0.8.13/common/src/main/java/net/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager.java#L180-L189)
