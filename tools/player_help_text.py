"""Machine diagnostics, next steps and safety notices."""

UI = {
    'gui.singulo.curve.speed': (
        '処理速度 %s',
        'Speed %s'),
    'gui.singulo.curve.supply': (
        '供給率 %s',
        'Supply %s'),
    'gui.singulo.curve.efficiency': (
        '電力効率 %s',
        'Energy efficiency %s'),
    'gui.singulo.curve.paid': (
        '消費 %s/t',
        'Draw %s/t'),
    'gui.singulo.curve.rated': (
        '定格 %s/t',
        'Rated %s/t'),
    'gui.singulo.curve.eta': (
        '完成まで約 %s',
        'About %s left'),
    'gui.singulo.curve.life': (
        '完成時の寿命 %s',
        'Lifetime when ready %s'),
    'gui.singulo.curve.stopped': (
        '給電が止まっています。蓄電と配線を確認してください。',
        'No power. Check storage and wiring.'),
    'gui.singulo.thermo.layout': (
        '配置例',
        'Layout'),
    'gui.singulo.thermo.layout_tip': (
        '上から見た配置例。熱電発電機の両側に火のついた焚き火と水源を置き、手前に銅導線を1本、その先に焼成炉を置きます。',
        'Top view. Place a lit campfire and a water source on opposite sides of the generator. Run one Copper Wire from the front to the Kiln.'),
    'gui.singulo.thermo.kiln_risk': (
        '焼成炉を離す',
        'Move kiln'),
    'gui.singulo.thermo.kiln_tip': (
        '焼成炉が発電機に接していると、稼働時の熱で水源が蒸発します。間に銅導線を1本挟んでください。',
        'A running Kiln touching the generator can boil away the water source. Place one Copper Wire between them.'),
    'gui.singulo.genesis.screen.upkeep': (
        '定格 %s/t',
        'Rated %s/t'),
    'gui.singulo.genesis.screen.reserve': (
        '蓄えで補給中',
        'Using reserves'),
    'gui.singulo.genesis.screen.shortfall': (
        '蓄えが尽きると、電力不足で安定化が遅くなり、不安定度が上がります。給電がゼロなら進みません。送電を直す間は投入を止めましょう。',
        'Once reserves run out, low power slows stabilization and raises instability. Progress stops at zero power. Pause the feed while fixing supply.'),
    'gui.singulo.reactor.harvest.wait': (
        '回収運転では質量が%s以下になるまで燃料を待機させます。ペレット1個で質量が%s増え、上限は%sです。',
        'Harvest mode waits for mass %s or less before feeding. Each pellet adds %s mass. The limit is %s.'),
    'gui.singulo.reactor.harvest.next': (
        '次のペレット投入まで約%s秒',
        'Next pellet in about %s s'),
    'gui.singulo.catalyst.remaining': (
        '残り寿命\u3000%s',
        'Remaining lifetime · %s'),
    'tooltip.singulo.ticks': (
        '%s tick',
        '%s tick(s)'),
    'gui.singulo.thermo.regulated': (
        '水源を保つため、発電に使う温度差を %s K に制限',
        'Using only %s K of the difference to keep the water source'),
    'gui.singulo.thermo.remaining': (
        '低温源が変化するまで約 %s 秒（等速時）',
        'Cold source changes in about %s s at normal speed'),
    'gui.singulo.handbook.goal.ruin_observation': (
        '探索コンパスを持って空に向けて右クリックし、地表の遺構で保管庫を開けよう。観測ログと劣化した制御ユニットを持ち帰ろう。',
        'Right-click the sky with your exploration compass. Open the cache at the surface ruins and bring back an Observation Log and a Degraded Control Unit.'),
    'gui.singulo.handbook.goal.ruin_research': (
        '地表の保管庫で探索コンパスを調整し、浅い地下の遺構へ。保管庫から量子データ片と劣化した冷却原子トラップを持ち帰ろう。',
        'Tune the compass at the surface cache and search just underground. Bring back a Quantum Data Fragment and a Degraded Cold Atom Trap from the cache.'),
    'gui.singulo.handbook.goal.ruin_culture': (
        '浅い地下の保管庫で探索コンパスを調整し、さらに深い遺構で保管庫を開けよう。劣化した時間結晶の種を持ち帰ろう。',
        'Tune the compass at the shallow underground cache. Open the cache in the deeper ruins and bring back a Degraded Time Crystal Seed.'),
    'gui.singulo.handbook.goal.ruin_final': (
        '時間結晶の種を見つけた保管庫で探索コンパスを調整し、次の施設を攻略して保管庫を開けよう。',
        'Tune the compass at the cache where you found the seed for your time crystal. Clear the next facility and open its cache.'),
    'gui.singulo.handbook.goal.seed': (
        '保管庫から休眠した特異点の種を持ち帰り、特異点封入台で目覚めさせよう。',
        'Retrieve the Dormant Singularity Seed from the cache and awaken it in the Singularity Encapsulator.'),
    'gui.singulo.handbook.goal.ruin_sunken': (
        '特異点の種を見つけた保管庫で探索コンパスを調整し、最深部の遺構へ。渦の断章を手に入れ、保管庫を開けよう。',
        'Tune the compass at the cache where you found the Singularity Seed. In the deepest ruins, collect the Chapter of the Vortex and open the cache.'),
    'gui.singulo.handbook.goal.genesis_formed': (
        '特異点封入台で創世炉の核を作り、核にホロ投影機を使って枠と柱を組もう。',
        'Craft a Genesis Core in the Singularity Encapsulator. Use the Holo Projector on the core to place the frames and pylons.'),
    'gui.singulo.handbook.goal.genesis_birth': (
        '渦の断章から原初の種を作り、創世炉の核に使おう。電力を供給し、暴走の兆しに注意しながら宇宙を育てよう。',
        'Make a Primordial Seed from the Chapter of the Vortex and use it on the Genesis Core. Supply power and watch for runaway warnings as the universe grows.'),
    'gui.singulo.camera.wireless_cap': (
        '無線上限 %s m',
        'Limit %s m'),
    'gui.singulo.camera.wireless_default': (
        '初期送信距離 %s m',
        'Default range %s m'),
    'gui.singulo.camera.check_source': (
        '本体を右クリックして',
        'Right-click the camera'),
    'gui.singulo.camera.check_access': (
        '送信距離と権限を確認',
        'Check range and access'),
    'gui.singulo.camera.check_security': (
        '読み込み済みの監視カメラか動体検知カメラが必要です',
        'A security or motion camera must be loaded'),
    'gui.singulo.camera.check_panorama': (
        '読み込み済みの全天球カメラが必要です',
        'A panoramic camera must be loaded'),
    'gui.singulo.camera.signal_tip': (
        '閲覧と操作の両方の権限が必要です。無線が届かない場合は中継器か有線映像ケーブルを使えます。',
        'You need both viewing and control access. If the camera is out of range, try a repeater or video cable.'),
    'gui.singulo.camera.sky_power_tip': (
        '投影にはパネル受電器と1枚あたり%s FE/tが必要です。空の手でパネルを右クリックすると、空が切り替わり、必要な電力が表示されます。',
        'Projection needs a panel receiver and %s FE/t per panel. Right-click a panel with an empty hand to change the sky and see how much power it needs.'),
    'message.singulo.camera.public_notice': (
        'このカメラの映像は全員に公開中です。公開範囲を変えるには、空の手でカメラを右クリックし、閲覧権限を選んで「適用」を押してください。',
        'Anyone can view this camera. To restrict viewing, right-click it with an empty hand, change Viewing, then click Apply.'),
    'message.singulo.artificial_sky_panel.power': (
        '%s · %s/%s枚稼働 · 必要電力 %s FE/t',
        '%s · %s/%s active · Needs %s FE/t'),
    'message.singulo.artificial_sky_panel.receiver_hint': (
        'パネル受電器を確認',
        'Check panel receiver'),
    'gui.singulo.black_hole_charge.loss': (
        '警告！巻き込まれた機械やチェストは中身ごと消えます',
        'Warning! Destroyed machines and chests lose all contents.'),
}
