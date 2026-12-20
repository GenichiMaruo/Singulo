"""Handbook pages for material processing, power storage and ruin finds."""

PAGES = {
    'ruins': [
        ('recovery', '制御ユニットの復元とログの複写',
         '地上の遺構から戻ったら、アーカイブ端末で2つの作業を別々に行います。\n'
         '劣化した制御ユニットに基礎回路1個、セラミック基板1枚、銅インゴット2個を加えて復元します。冷却塔でコイルを作るたびに、制御ユニットの残り回数が1回減ります。\n'
         '観測ログは白紙データカードに写して、触媒反応器にはカードを渡します。原本を修復できるのは残り回数が0になってからです。修復できなくなったら新しい原本を探しましょう。',
         'Restoring a Control Unit and copying a log',
         'After exploring the ruins on the surface, run two separate jobs at the Archive Terminal.\n'
         'Restore the Degraded Control Unit with 1 Basic Circuit, 1 Ceramic Substrate and 2 copper ingots. '
         'Each coil batch in the cooling tower costs one use of the unit.\n'
         'Copy the Observation Log onto a Blank Data Card. Send the card to the Catalytic Reactor. The '
         'original can only be repaired when it has no uses left. Once you have exhausted all repairs and '
         'uses, look for another log.'),
    ],
    'stage2': [
        ('muon', '水素からミュオン触媒を作る',
         '電解槽で水200 mBを分けると、水素200 mBと酸素100 mBができます。水素を粒子加速器に送れば、50 mBずつ4回でミュオン束4個になります。'
         '酸素も焼成炉やタンクへ送り、次の電解に備えましょう。\n'
         '触媒反応器でミュオン触媒1個を作るには、ミュオン束2個、セラミック基板1枚、銅インゴット2個、レッドストーン1個、データカード（観測ログ）1枚、液体窒素20 mBを入れます。',
         'From hydrogen to a Muon Catalyst',
         'The Electrolyzer splits 200 mB of water into 200 mB of hydrogen and 100 mB of oxygen. Send the '
         'hydrogen to the Particle Accelerator for four batches of 50 mB, giving 4 Muon Bundles. Route oxygen '
         'to a kiln or tank to make room for the next batch.\n'
         'For one Muon Catalyst, feed the Catalytic Reactor 2 Muon Bundles, 1 Ceramic Substrate, 2 copper '
         'ingots, 1 redstone dust, 1 Data Card (Observation Log) and 20 mB of liquid nitrogen.'),
        ('fusion', 'ミュオン触媒核融合炉が止まったら',
         'ミュオン触媒核融合炉の運転にはミュオン触媒と水が必要です。水バケツで炉を右クリックするか、パイプで水を送ります。次の触媒を装填するには失活触媒の出口に空きが必要です。\n'
         '蓄電が98%以上になると待機し、75%を下回ると発電を再開します。待機中は水も触媒も減りません。失活したミュオン触媒は4個まとめて触媒反応器に戻すと、ミュオン束2個を回収できます。',
         'When the fusion reactor stops',
         'The Muon-Catalyzed Fusion Reactor needs a Muon Catalyst and water. Right-click it with a water '
         'bucket or pipe water in. Leave space for a spent catalyst in the output so the reactor can load the '
         'next one.\n'
         'At 98% charge the reactor goes on standby, saving water and catalyst. It resumes below 75%. Put 4 '
         'Spent Muon Catalysts in a Catalytic Reactor to recover 2 Muon Bundles.'),
    ],
    'power': [
        ('smes', 'SMESセルの配線と自動充電',
         'SMESセルの正面は電力の出口、ほかの5面は入口です。発電機を背面に、動かしたい装置を正面につないで、セルの画面で受け取りと送り出しを確認しましょう。\n'
         '充電できる道具をホッパーで入れると、満充電になったものを別のホッパーで取り出せます。正面への送電が優先されます。蓄電があるのに充電が進まなければ、正面の装置を一度止めてみてください。',
         'Wiring an SMES Cell and charging items',
         'A SMES Cell sends power through its front and accepts it on the other five faces. Wire a generator '
         'to the back and a machine to the front. Check both rates in the cell screen.\n'
         'Feed rechargeable tools in with a hopper. Another hopper can take them out once fully charged. The '
         'front output gets power first. If a tool is waiting despite stored energy, try pausing the machine '
         'in front.'),
    ],
    'stage3': [
        ('parts', '量子演算モジュール1個の材料',
         '地下の浅い場所で回収した量子データ片を、アーカイブ端末で白紙データカード2枚に1回ずつ写します。\n'
         '量子もつれ合成器に毎回、カード1枚、ネザー水晶2個、アメジストの欠片2個、ダイヤモンド1個、超伝導線材1本、液体窒素10 mBを入れます。2回で量子もつれ素子が4個そろいます。\n'
         '精密組立台で素子4個に基礎回路1個と冷媒カートリッジ1本を組み合わせます。カートリッジには先に液体窒素を詰めておきましょう。',
         'Parts for one Quantum Computing Module',
         'At the Archive Terminal, copy the Quantum Data Fragment found just below the surface onto two Blank '
         'Data Cards, one at a time.\n'
         'For each batch in the Entanglement Synthesizer, add 1 copied card, 2 nether quartz, 2 amethyst '
         'shards, 1 diamond, 1 Superconducting Wire and 10 mB of liquid nitrogen. Two batches yield 4 '
         'Entangled Elements.\n'
         'In the Precision Assembler, combine all 4 with 1 Basic Circuit and 1 Coolant Cartridge filled with '
         'liquid nitrogen.'),
        ('helium', '液体ヘリウムを100 mB作る',
         '圧縮機を「通常加工」にして、深層岩、深層岩の丸石、玄武岩、滑らかな玄武岩のどれかを16個入れると、気体のヘリウムが20 mB出ます。石80個で5回分です。\n'
         '高さ10以上の冷却塔へ気体を100 mB送ると、同量の液体ヘリウムができます。気体を送るにも液体パイプが使えます。塔の入力タンクに水や溶岩が残っていないか確かめてください。\n'
         '塔で空の冷媒カートリッジに直接詰めるレシピは、気体のヘリウムが250 mBたまってから動きます。',
         'Making 100 mB of liquid helium',
         'Set the Compressor to Normal processing. Feed it 16 deepslate, cobbled deepslate, basalt or smooth '
         'basalt for 20 mB of helium gas. Five batches take 80 blocks.\n'
         'Use a fluid pipe to send 100 mB of gas to a cooling tower at least 10 blocks tall. You get 100 mB '
         'of liquid helium. If gas cannot enter, check the tower input tank for leftover water or lava.\n'
         'The tower recipe that fills an Empty Coolant Cartridge directly needs 250 mB of helium gas.'),
        ('atoms', 'トラップの復元からBE凝縮触媒まで',
         '最初のBE凝縮触媒1個には、トラップの復元を含めて液体ヘリウム95 mBと液体窒素20 mBを用意します。すべてレーザー冷却器で加工できます。\n'
         '1. 劣化した冷却原子トラップに鋼板2枚、ダイヤモンド1個、液体ヘリウム50 mBを加えて復元。\n'
         '2. トラップを使い、星屑1個、ネザー水晶1個、液体ヘリウム10 mBを2回加工して冷却原子4個を集めます。\n'
         '3. トラップを取り出し、冷却原子4個、超伝導線材2本、ミュオン触媒1個、液体窒素20 mB、液体ヘリウム25 mBで仕上げます。',
         'From a damaged trap to a BE catalyst',
         'Allow 95 mB of liquid helium and 20 mB of liquid nitrogen for the first BE Condensate Catalyst, '
         'including trap repairs. Use the Laser Cooler throughout.\n'
         '1. Restore the Degraded Cold Atom Trap with 2 Steel Plates, 1 diamond and 50 mB of liquid helium.\n'
         '2. Use the trap twice. Each batch takes 1 Stardust, 1 nether quartz and 10 mB of liquid helium, '
         'yielding 2 Cold Atoms.\n'
         '3. Remove the trap. Combine 4 Cold Atoms, 2 Superconducting Wires, 1 Muon Catalyst, 20 mB of liquid '
         'nitrogen and 25 mB of liquid helium.'),
        ('nihonium', '亜鉛とビスマスからニホニウム板へ',
         '亜鉛は圧縮機の通常加工で凝灰岩8個を亜鉛の粉1個にし、焼成炉で焼きます。ビスマスは触媒反応器で銅の原石8個と水250 mBから銅インゴット6個を作ると、副産物としてインゴット1個が出ます。'
         '銅の出口も空けてください。\n'
         '一辺16以上の粒子加速器に亜鉛とビスマスのインゴットを1個ずつ入れると、ニホニウムが1個できます。2回分を焼成炉でインゴット1個にまとめ、圧縮機で板1枚にします。ニホニウム筐体には板が2枚必要です。',
         'From zinc and bismuth to a Nihonium Plate',
         'In Normal processing, compress 8 tuff into 1 Zinc Dust and fire it in the Kiln. For bismuth, put 8 '
         'raw copper and 250 mB of water into the Catalytic Reactor. Leave room for both 6 copper ingots and '
         '1 Bismuth Ingot.\n'
         'Use a Particle Accelerator with sides at least 16 blocks long. One ingot each of zinc and bismuth '
         'yields 1 Nihonium. Fire 2 Nihonium in the Kiln for 1 ingot, then press it into 1 plate in the '
         'Compressor. A Nihonium Frame needs 2 plates.'),
    ],
    'stage4': [
        ('growth', '時間結晶の種を復元して育てる',
         '地下深くの遺構で見つけた劣化した時間結晶の種を、時間結晶育成槽で復元します。触媒枠にはBE凝縮触媒、材料枠には種、アメジストの欠片4個、量子もつれ素子1個を入れます。'
         '復元も育成も、給電が少ないほど時間がかかります。停電で止まったら給電を戻すと続きから進みます。\n'
         '次に、復元した種を材料枠に戻し、残響の欠片1個、量子もつれ素子2個、位相同期板1枚を加えます。育成にもBE凝縮触媒が必要です。育てるたびに種の残り回数が1回減ります。',
         'Restoring and growing a Time Crystal Seed',
         'Restore the Degraded Time Crystal Seed found deep underground in a Time Crystal Incubator. Put a BE '
         'Condensate Catalyst in the catalyst slot. Add the seed, 4 amethyst shards and 1 Entangled Element '
         'to the material slots. Both restoration and growth slow down on low power. After an outage, restore power to resume.\n'
         'Return the restored seed to the input with 1 echo shard, 2 Entangled Elements and 1 Phase Sync '
         'Plate. Growth also needs a BE Condensate Catalyst and costs one use of the seed.'),
    ],
    'stage5': [
        ('seed', '休眠した特異点の種を目覚めさせる',
         '地下深くの遺構で休眠した特異点の種を見つけたら、忘れずに持ち帰りましょう。保管庫の中身が再生しても、種は補充されません。\n'
         '特異点封入台に休眠した種、エキゾチック物質4個、縮退物質殻1個、磁気閉じ込め環1個、縮退核1個を入れます。完成した特異点の種を炉心制御装置の種の枠へ移し、点火が終わるまで入れておきます。\n'
         '点火が時間切れになった場合、注いだ電力は失われますが、種は残ります。送電経路を確認し、再び蓄電してから点火しましょう。',
         'Awakening a Dormant Singularity Seed',
         'If you find a Dormant Singularity Seed in a cache deep underground, take it with you. The seed only '
         'appears on the first opening and never restocks.\n'
         'Put the dormant seed in a Singularity Encapsulator with 4 Exotic Matter, 1 Degenerate Matter Shell, '
         '1 Magnetic Confinement Ring and 1 Degenerate Nucleus. Move the finished Singularity Seed to the '
         'seed slot in the Core Controller and leave it there until ignition completes.\n'
         'If ignition times out, the energy supplied is lost but the seed stays. Check the power route and '
         'recharge before trying again.'),
    ],
}

TOPIC_ICONS = {
    'ruins.recovery': 'archive_terminal',
    'stage2.muon': 'muon_catalyst',
    'stage2.fusion': 'muon_fusion_reactor',
    'power.smes': 'smes_cell',
    'stage3.parts': 'entangled_element',
    'stage3.helium': 'helium_cartridge',
    'stage3.atoms': 'cold_atom_trap',
    'stage3.nihonium': 'nihonium_ingot',
    'stage4.growth': 'time_crystal_seed',
    'stage5.seed': 'dormant_singularity_seed',
}

SEARCH_ITEMS = {
    'ruins.recovery': ['degraded_control_unit', 'control_unit', 'observation_log', 'data_card_observation_log',
                       'blank_data_card'],
    'stage2.muon': ['muon_bundle', 'accelerator_controller', 'catalytic_reactor', 'data_card_observation_log',
                    'electrolyzer'],
    'stage2.fusion': ['muon_catalyst', 'spent_muon_catalyst', 'catalytic_reactor'],
    'power.smes': ['smes_module'],
    'stage3.parts': ['quantum_data_fragment', 'data_card_quantum_fragment', 'entanglement_synthesizer',
                     'quantum_computing_module', 'coolant_cartridge'],
    'stage3.helium': ['compressor', 'cooling_tower_controller', 'laser_cooler', 'fluid_pipe',
                      'empty_coolant_cartridge'],
    'stage3.atoms': ['degraded_cold_atom_trap', 'cold_atoms', 'bose_condensate_catalyst', 'laser_cooler', 'stardust'],
    'stage3.nihonium': ['zinc_dust', 'zinc_ingot', 'bismuth_ingot', 'nihonium', 'nihonium_plate', 'nihonium_frame',
                        'accelerator_controller'],
    'stage4.growth': ['time_crystal_incubator', 'degraded_time_crystal_seed', 'phase_sync_plate',
                      'time_crystal_catalyst', 'bose_condensate_catalyst'],
    'stage5.seed': ['singularity_seed', 'singularity_encapsulator', 'degenerate_matter_shell', 'confinement_ring',
                    'degenerate_nucleus', 'reactor_core_controller'],
}

# Let players look up a new material before they have made the item that opens the next chapter.
PAGE_STAGES = {
    'power.smes': 2,
    'stage3.parts': 2,
    'stage4.growth': 3,
    'stage5.seed': 4,
}

PAGE_DISCOVERIES = {
    'ruins.recovery': ['archive', 'ruin_observation', 'item/archive_terminal', 'item/observation_log',
                       'item/degraded_control_unit'],
    'stage3.parts': ['ruin_research', 'quantum', 'entangled', 'item/quantum_data_fragment',
                     'item/data_card_quantum_fragment', 'item/entanglement_synthesizer'],
    'stage4.growth': ['ruin_culture', 'gravity', 'crystal', 'item/degraded_time_crystal_seed',
                      'item/time_crystal_seed', 'item/time_crystal_incubator'],
    'stage5.seed': ['ruin_final', 'warden', 'seed', 'reactor', 'ignite', 'item/dormant_singularity_seed',
                    'item/singularity_seed'],
}
