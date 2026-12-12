# Singulo 0.27.1（Minecraft 1.20.1）

## 描画の互換性

Project Infinity 0.1 などで，Xenon と Collections Of Optimizations の地形シェーダーキャッシュを併用したときに，草ブロックや葉が黒く描画される問題に対応する．シェーダーをファイルから読んだ場合とキャッシュから取得した場合の双方で，Singulo の光源補正を適用する．キャッシュを無効にする必要はない．

## 確認方法

Project Infinity 0.1 の 0.0.53.2（Minecraft 1.20.1，Forge 47.4.29，Xenon 0.3.31，Collections Of Optimizations 6.0.16）に，Singulo だけを追加し，同じ開始島で草ブロック・土・葉の表示を比較する．`cacheShaderSources` は配布設定のまま有効とする．アンドロイドの武器描画処理の有無では黒化が解消しなかったため，武器の描画経路は変更しない．
