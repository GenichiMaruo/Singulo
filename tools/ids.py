# -*- coding: utf-8 -*-
"""recipes.py の日本語名 → ゲーム内IDの対応表。

MOD: 日本語名 → (id, 英語名, 種類)
  種類:
    item       ただのアイテム
    block      設置できる単純なブロック
    machine    実装済みの装置ブロック（Java側に対応クラスがある）
    planned    装置・部品だが動作は未実装。今はアイテムとして登録する
    uses       使用回数つきのアイテム（遺構回収物・復元品・データカード）
    catalyst   触媒（寿命つき）
    fluid      液体・ガス
    structure  マルチブロック本体など、アイテムとしては存在しないもの（登録しない）
    container  封印コンテナ（Java側の専用クラス。鍵で開け閉めし、蓋の動きは専用の描画）
    gravity    重力パネルと受電器（Java側の専用クラス。パネルは隣とつながる見た目）
    deco       自分で作れる建材（ただ置けるだけ。Java側で登録）
    deco_glass 自分で作れる透ける建材（半透明で描く。Java側で登録）
    lab        地下アンドロイド研究所のブロック（lab_blocks.py が絵とモデルを作り、Java で登録）
    nature     自然にできるブロック（隕石クレーターの殻・隕鉄・星屑の結晶、雷ガラス塊。Java側で登録、落とす物は専用）
VANILLA: 日本語名 → アイテムID（'#' で始まるものはタグ）
"""

MOD = {
    # ---- 段階1 ----
    '鋼の素': ('steel_blend', 'Steel Blend', 'item'),
    '鋼鉄インゴット': ('steel_ingot', 'Steel Ingot', 'item'),
    '未焼成セラミック': ('unfired_ceramic', 'Unfired Ceramic', 'item'),
    'ホワイトセラミック複合材': ('white_ceramic_composite', 'White Ceramic Composite', 'item'),
    '基礎回路': ('basic_circuit', 'Basic Circuit', 'item'),
    'Singuloハンドブック': ('handbook', 'Singulo Handbook', 'tool'),
    'ホロ投影機': ('holo_projector', 'Holo Projector', 'tool'),
    '移設レンチ': ('relocation_wrench', 'Relocation Wrench', 'tool'),
    '設定カード': ('settings_card', 'Settings Card', 'tool'),
    '探索コンパス': ('explorer_compass', 'Explorer\'s Compass', 'tool'),
    '隕石コンパス': ('meteor_compass', 'Meteor Compass', 'tool'),
    '施設再構築装置': ('facility_reconstructor', 'Facility Reconstructor', 'tool'),
    '液体キャニスター': ('fluid_canister', 'Fluid Canister', 'tool'),
    '石灰粉': ('limestone_powder', 'Limestone Powder', 'item'),
    '炭素粉': ('carbon_dust', 'Carbon Dust', 'item'),
    '亜鉛の粉': ('zinc_dust', 'Zinc Dust', 'item'),
    '亜鉛インゴット': ('zinc_ingot', 'Zinc Ingot', 'item'),
    'ビスマスインゴット': ('bismuth_ingot', 'Bismuth Ingot', 'item'),
    'ニホニウム': ('nihonium', 'Nihonium', 'item'),
    'ニホニウムインゴット': ('nihonium_ingot', 'Nihonium Ingot', 'item'),
    'ニホニウム板': ('nihonium_plate', 'Nihonium Plate', 'item'),
    'ニホニウム筐体': ('nihonium_frame', 'Nihonium Frame', 'item'),
    '未焼成の蛍光体': ('unfired_phosphor', 'Unfired Phosphor', 'item'),
    '未焼成のティーカップ': ('unfired_teacup', 'Unfired Teacup', 'item'),
    '水素燃料電池': ('hydrogen_fuel_cell', 'Hydrogen Fuel Cell', 'machine'),
    'ペルチェ冷却器': ('peltier_cooler', 'Peltier Cooler', 'machine'),
    'ビスマス結晶ブロック': ('bismuth_crystal_block', 'Bismuth Crystal Block', 'deco'),
    '発光ビスマス結晶': ('glowing_bismuth_crystal', 'Glowing Bismuth Crystal', 'deco'),
    # クリエイティブ専用（レシピなし）
    'クリエイティブ用液体ゴミ箱': ('creative_fluid_trash', 'Creative Fluid Trash Can', 'machine'),
    'クリエイティブ電源': ('creative_energy_source', 'Creative Energy Source', 'machine'),
    '無限の触媒': ('creative_catalyst', 'Infinite Catalyst', 'tool'),
    '組み立ての杖': ('builder_wand', 'Builder\'s Wand', 'tool'),
    '熱電対モジュール': ('thermocouple_module', 'Thermocouple Module', 'item'),
    '基礎フレーム': ('basic_frame', 'Basic Frame', 'item'),
    '鋼板': ('steel_plate', 'Steel Plate', 'item'),
    'セラミック基板': ('ceramic_substrate', 'Ceramic Substrate', 'item'),
    '水素': ('hydrogen', 'Hydrogen', 'fluid'),
    '銅導線': ('copper_wire', 'Copper Wire', 'machine'),
    '液体パイプ': ('fluid_pipe', 'Fluid Pipe', 'machine'),
    '白紙データカード': ('blank_data_card', 'Blank Data Card', 'item'),
    'データカード（観測ログ）': ('data_card_observation_log', 'Data Card (Observation Log)', 'item'),
    '圧縮ブロックLv1': ('compressed_block_1', 'Compressed Block Lv1', 'block'),
    '質量ペレット': ('mass_pellet', 'Mass Pellet', 'item'),
    '熱電発電機': ('thermoelectric_generator', 'Thermoelectric Generator', 'machine'),
    '焼成炉': ('kiln', 'Kiln', 'machine'),
    '圧縮機': ('compressor', 'Compressor', 'machine'),
    '電解槽': ('electrolyzer', 'Electrolyzer', 'machine'),
    'アーカイブ端末': ('archive_terminal', 'Archive Terminal', 'machine'),

    # ---- 段階2 ----
    '冷却塔基部': ('cooling_tower_base', 'Cooling Tower Base', 'part_block'),
    '冷却塔外壁': ('cooling_tower_casing', 'Cooling Tower Casing', 'part_block'),
    '冷却塔ガラス': ('cooling_tower_glass', 'Cooling Tower Glass', 'part_glass'),
    '熱交換コア': ('cooling_tower_heat_exchange_core', 'Heat Exchange Core', 'part_block'),
    '冷却塔冷却帯': ('cooling_tower_coolant_band', 'Cooling Tower Coolant Band', 'part_block'),
    '冷却塔頂部リム': ('cooling_tower_rim', 'Cooling Tower Rim', 'part_block'),
    '冷却塔通気格子': ('cooling_tower_grate', 'Cooling Tower Vent Grate', 'part_glass'),
    'マルチブロック搬入出ポート': ('multiblock_port', 'Multiblock I/O Port', 'part_block'),
    '冷却塔コントローラー': ('cooling_tower_controller', 'Cooling Tower Controller', 'machine'),
    '冷媒カートリッジ': ('coolant_cartridge', 'Coolant Cartridge', 'item'),
    '液体ヘリウム・カートリッジ': ('helium_cartridge', 'Liquid Helium Cartridge', 'item'),
    '空の冷媒カートリッジ': ('empty_coolant_cartridge', 'Empty Coolant Cartridge', 'item'),
    # 隕石クレーター（地表の小さな構造物）で採れるもの
    '隕石の溶融殻': ('meteorite_crust', 'Meteorite Fusion Crust', 'nature'),
    '隕鉄塊': ('meteoric_iron_chunk', 'Meteoric Iron Chunk', 'nature'),
    '星屑の結晶': ('stardust_cluster', 'Stardust Cluster', 'nature'),
    '隕石の核': ('meteorite_core', 'Meteorite Core', 'nature'),
    '隕鉄の原石': ('raw_meteoric_iron', 'Raw Meteoric Iron', 'item'),
    '隕鉄インゴット': ('meteoric_iron_ingot', 'Meteoric Iron Ingot', 'item'),
    '星屑': ('stardust', 'Stardust', 'item'),
    # 雷が砂に落ちてできるもの（雷雨か、ケラウノス放電塔）
    '雷ガラス塊': ('fulgurite_block', 'Fulgurite Block', 'nature'),
    '雷ガラス': ('fulgurite', 'Fulgurite', 'item'),
    '極低温冷却塔': ('cryogenic_cooling_tower', 'Cryogenic Cooling Tower', 'structure'),
    '冷却塔拡張（高さ10）': ('cooling_tower_extension', 'Cooling Tower Extension', 'structure'),
    '液体窒素': ('liquid_nitrogen', 'Liquid Nitrogen', 'fluid'),
    '超伝導コイル': ('superconducting_coil', 'Superconducting Coil', 'item'),
    '超伝導線材': ('superconducting_wire', 'Superconducting Wire', 'item'),
    '超伝導ケーブル': ('superconducting_cable', 'Superconducting Cable', 'machine'),
    '加速管': ('accelerator_tube', 'Accelerator Tube', 'part_block'),
    '収束磁石': ('accelerator_focusing_magnet', 'Focusing Magnet', 'part_block'),
    '加速器コントローラー': ('accelerator_controller', 'Accelerator Controller', 'machine'),
    '粒子加速器': ('particle_accelerator', 'Particle Accelerator', 'structure'),
    'ミュオン束': ('muon_bundle', 'Muon Bundle', 'item'),
    '触媒反応器': ('catalytic_reactor', 'Catalytic Reactor', 'machine'),
    'ミュオン触媒': ('muon_catalyst', 'Muon Catalyst', 'catalyst'),
    '極低温タービン': ('cryogenic_turbine', 'Cryogenic Turbine', 'machine'),
    'ミュオン触媒核融合炉': ('muon_fusion_reactor', 'Muon-Catalyzed Fusion Reactor', 'machine'),
    '宇宙線ミュオン収集器': ('cosmic_muon_collector', 'Cosmic Muon Collector', 'machine'),
    'ストレンジ物質回収機': ('strange_matter_collector', 'Strange Matter Collector', 'machine'),
    'SMESセル': ('smes_cell', 'SMES Cell', 'machine'),
    '精密組立台': ('precision_assembler', 'Precision Assembler', 'machine'),
    'ワールドライン・アンカー（小）': ('worldline_anchor', 'Worldline Anchor (Small)', 'machine'),
    '単極子アップグレード': ('monopole_upgrade', 'Monopole Upgrade', 'item'),
    '組立盤拡張アップグレード': ('assembly_stock_upgrade', 'Assembly Stock Upgrade', 'item'),
    '容量アップグレード（Mk1）': ('capacity_upgrade_1', 'Capacity Upgrade Mk1', 'item'),
    '容量アップグレード（Mk2）': ('capacity_upgrade_2', 'Capacity Upgrade Mk2', 'item'),
    '容量アップグレード（Mk3）': ('capacity_upgrade_3', 'Capacity Upgrade Mk3', 'item'),

    # ---- 段階3 ----
    'ヘリウム': ('helium', 'Helium', 'fluid'),
    '液体ヘリウム': ('liquid_helium', 'Liquid Helium', 'fluid'),
    'データカード（量子データ片）': ('data_card_quantum_fragment', 'Data Card (Quantum Data Fragment)', 'item'),
    '量子演算モジュール': ('quantum_computing_module', 'Quantum Computing Module', 'item'),
    '量子もつれ合成器': ('entanglement_synthesizer', 'Entanglement Synthesizer', 'machine'),
    '量子もつれ素子': ('entangled_element', 'Entangled Element', 'item'),
    'レーザー冷却器': ('laser_cooler', 'Laser Cooler', 'machine'),
    '冷却原子': ('cold_atoms', 'Cold Atoms', 'item'),
    '光格子基板': ('optical_lattice_substrate', 'Optical Lattice Substrate', 'item'),
    'BE凝縮触媒': ('bose_condensate_catalyst', 'BE Condensate Catalyst', 'catalyst'),
    '量子熱機関': ('quantum_heat_engine', 'Quantum Heat Engine', 'machine'),
    'ケラウノス放電塔': ('keraunos_tower', 'Keraunos Discharge Tower', 'machine'),
    '深海圧力収集器': ('deep_sea_collector', 'Deep-Sea Pressure Collector', 'machine'),
    '高圧結晶': ('pressure_crystal', 'Pressure Crystal', 'item'),
    '重力波検出器': ('gravitational_wave_detector', 'Gravitational Wave Detector', 'machine'),
    'ニュートリノ・スキャナー': ('neutrino_scanner', 'Neutrino Scanner', 'tool'),
    '携帯ジャマー': ('portable_jammer', 'Portable Jammer', 'tool'),
    'アンドロイドキット': ('android_kit', 'Android Kit', 'item'),
    'アンドロイド組立ステーション': ('android_station', 'Android Assembly Station', 'machine'),
    'アンドロイド用無線充電器': ('android_charger', 'Android Wireless Charger', 'tool'),
    'アンドロイド用無線充電器（Mk2）': ('android_charger_2', 'Android Wireless Charger Mk2', 'tool'),
    'アンドロイド用無線充電器（Mk3）': ('android_charger_3', 'Android Wireless Charger Mk3', 'tool'),
    '携帯型アンドロイド印刷機': ('portable_android_printer', 'Portable Android Printer', 'tool'),
    '携帯型アンドロイド印刷機（Mk2）': ('portable_android_printer_2', 'Portable Android Printer Mk2', 'tool'),
    '自己修理キット': ('android_repair_kit', 'Self-Repair Kit', 'item'),
    '転送アップグレード': ('android_transfer_upgrade', 'Transfer Upgrade', 'item'),
    'アンドロイド用装甲板': ('android_armor_plate', 'Android Armor Plate', 'tool'),
    'アンドロイド用装甲板（Mk2）': ('android_armor_plate_2', 'Android Armor Plate Mk2', 'tool'),
    'アンドロイド用装甲板（Mk3）': ('android_armor_plate_3', 'Android Armor Plate Mk3', 'tool'),
    # 武装モジュール（0.23.0）: アンドロイドの武装モジュールの枠に1つ積む
    '出力増幅器': ('android_weapon_module', 'Output Amplifier', 'tool'),
    '出力増幅器（Mk2）': ('android_weapon_module_2', 'Output Amplifier Mk2', 'tool'),
    '出力増幅器（Mk3）': ('android_weapon_module_3', 'Output Amplifier Mk3', 'tool'),
    '重撃モジュール': ('heavy_strike_module', 'Heavy Strike Module', 'tool'),
    '連撃モジュール': ('rapid_strike_module', 'Rapid Strike Module', 'tool'),
    '吸収モジュール': ('drain_module', 'Drain Module', 'tool'),
    '貫通モジュール': ('piercing_module', 'Piercing Module', 'tool'),
    '凍結モジュール': ('frost_module', 'Frost Module', 'tool'),
    '対番人モジュール': ('warden_breaker_module', 'Warden Breaker Module', 'tool'),
    '生産アップグレード': ('android_production_upgrade', 'Production Upgrade', 'item'),
    '工場式印刷ユニット': ('android_factory_print_unit', 'Factory Print Unit', 'item'),
    'バッテリーアップグレード': ('android_battery_upgrade', 'Battery Upgrade', 'item'),
    'バックパックアップグレード': ('android_backpack_upgrade', 'Backpack Upgrade', 'item'),
    '強化バックパックアップグレード': ('android_reinforced_backpack_upgrade', 'Reinforced Backpack Upgrade', 'item'),
    '大型バックパックアップグレード': ('android_large_backpack_upgrade', 'Large Backpack Upgrade', 'item'),
    'タンクアップグレード': ('android_tank_upgrade', 'Tank Upgrade', 'item'),
    'ガスタンクアップグレード': ('android_gas_tank_upgrade', 'Gas Tank Upgrade', 'item'),
    'ガス・液体アップグレード': ('android_dual_tank_upgrade', 'Gas & Liquid Upgrade', 'item'),
    '採掘アップグレード': ('android_mining_upgrade', 'Mining Upgrade', 'tool'),
    '伐採アップグレード': ('android_felling_upgrade', 'Felling Upgrade', 'tool'),
    '釣りアップグレード': ('android_fishing_upgrade', 'Fishing Upgrade', 'tool'),
    '農業アップグレード': ('android_farming_upgrade', 'Farming Upgrade', 'tool'),
    'リボン': ('android_ribbon', 'Ribbon', 'tool'),
    '髪飾り': ('android_hair_flower', 'Hair Flower', 'tool'),
    'ベレー帽': ('android_beret', 'Beret', 'tool'),
    'メガネ': ('android_glasses', 'Glasses', 'tool'),
    # 0.18.0: 装飾の枠を頭・顔・首/背中・腰・手の5つにして、装飾を足した
    '猫耳カチューシャ': ('android_cat_ears', 'Cat Ear Headband', 'tool'),
    '魔女の帽子': ('android_witch_hat', 'Witch Hat', 'tool'),
    '麦わら帽子': ('android_straw_hat', 'Straw Hat', 'tool'),
    '付け毛（ポニーテール）': ('android_ponytail', 'Hair Extension (Ponytail)', 'tool'),
    '付け毛（ツインテール）': ('android_twin_tails', 'Hair Extension (Twin Tails)', 'tool'),
    'モノクル': ('android_monocle', 'Monocle', 'tool'),
    '妖精の羽': ('android_fairy_wings', 'Fairy Wings', 'tool'),
    'エプロン': ('android_apron', 'Apron', 'tool'),
    '猫のしっぽ': ('android_cat_tail', 'Cat Tail', 'tool'),
    'ヘッドホン': ('android_headphones', 'Headphones', 'tool'),
    '光るバイザー': ('android_visor', 'Glowing Visor', 'tool'),
    '機械の翼': ('android_mech_wings', 'Mechanical Wings', 'tool'),
    '工具ポーチ': ('android_tool_pouch', 'Tool Pouch', 'tool'),
    'うさ耳カチューシャ': ('android_bunny_ears', 'Bunny Ear Headband', 'tool'),
    'ハートのメガネ': ('android_heart_glasses', 'Heart Glasses', 'tool'),
    '鈴のチョーカー': ('android_bell_choker', 'Bell Choker', 'tool'),
    'くまのぬいぐるみ': ('android_teddy_bear', 'Teddy Bear', 'tool'),
    'うさぎのしっぽ': ('android_bunny_tail', 'Bunny Tail', 'tool'),
    'ランタン': ('android_lantern', 'Lantern', 'tool'),
    'ほうき': ('android_broom', 'Broom', 'tool'),
    'ネクタイ': ('android_necktie', 'Necktie', 'tool'),
    'ダイヤのネックレス': ('android_diamond_necklace', 'Diamond Necklace', 'tool'),
    'ダイヤのイヤリング': ('android_diamond_earrings', 'Diamond Earrings', 'tool'),
    'ダイヤのティアラ': ('android_diamond_tiara', 'Diamond Tiara', 'tool'),
    'ダイヤのブローチ': ('android_diamond_brooch', 'Diamond Brooch', 'tool'),
    # ドローン輸送（0.14.0。tools/drones.py が絵とモデルを作る）
    'ドローン用クリスタルメモリ': ('drone_memory', 'Drone Crystal Memory', 'item'),
    'ドローン用クリスタルメモリ（ジェット型）': ('drone_memory_jet', 'Drone Crystal Memory (Jet)', 'item'),
    'ドローン用クリスタルメモリ（反重力型）': ('drone_memory_gravity', 'Drone Crystal Memory (Anti-Gravity)', 'item'),
    'ドローンキット': ('drone_kit', 'Drone Kit', 'item'),
    'ドローン・ステーション': ('drone_station', 'Drone Station', 'machine'),
    'ドローン発着ポート': ('drone_port', 'Drone Port', 'machine'),
    '梱包箱': ('packing_crate', 'Packing Crate', 'tool'),
    'バッテリー付き梱包箱': ('battery_packing_crate', 'Battery Packing Crate', 'tool'),
    '大容量バッテリー付き梱包箱': ('large_battery_packing_crate', 'Large Battery Packing Crate', 'tool'),
    '位相透過アップグレード': ('drone_phase_upgrade', 'Phase Shift Upgrade', 'item'),
    # 施設の建材の設計図（tools/blueprints.py。作業台で素材と並べると建材ができ、設計図は残る）
    '遺構パネルの設計図': ('blueprint_ruin_panels', 'Ruin Panel Blueprint', 'tool'),
    '無垢の遺構建材の設計図': ('blueprint_pristine_ruin', 'Pristine Ruin Material Blueprint', 'tool'),
    '遺構ガラスの設計図': ('blueprint_ruin_glass', 'Ruin Glass Blueprint', 'tool'),
    '照明の設計図': ('blueprint_lighting', 'Lighting Blueprint', 'tool'),
    '研究所建材の設計図': ('blueprint_lab_building', 'Laboratory Material Blueprint', 'tool'),
    '研究所の調度品の設計図': ('blueprint_lab_furniture', 'Laboratory Furnishing Blueprint', 'tool'),
    'レイリー散乱パネルの設計図': ('blueprint_rayleigh', 'Rayleigh Sky Panel Blueprint', 'tool'),
    'ヘッドドレス': ('android_headdress', 'Headdress', 'tool'),
    'マント': ('android_cape', 'Cape', 'tool'),
    'マフラー': ('android_scarf', 'Scarf', 'tool'),
    '腰リボン': ('android_waist_ribbon', 'Waist Ribbon', 'tool'),
    '文庫本': ('android_book', 'Paperback', 'tool'),
    '花束': ('android_bouquet', 'Bouquet', 'tool'),
    'ティーカップ': ('android_teacup', 'Teacup', 'tool'),
    '傘': ('android_umbrella', 'Umbrella', 'tool'),
    'アンドロイド作業指令台': ('android_work_console', 'Android Work Console', 'machine'),
    'アンドロイド資材口': ('android_supply_port', 'Android Supply Port', 'machine'),
    'アンドロイド納品口': ('android_delivery_port', 'Android Delivery Port', 'machine'),
    'アンドロイドレシピ棚': ('android_recipe_rack', 'Android Recipe Rack', 'machine'),
    'アンドロイド作業台': ('android_workbench', 'Android Workbench', 'machine'),
    '改良型アンドロイド作業台': ('advanced_android_workbench', 'Advanced Android Workbench', 'machine'),
    '量子アンドロイド作業台': ('quantum_android_workbench', 'Quantum Android Workbench', 'machine'),
    '作業位置カード': ('work_location_card', 'Work Location Card', 'tool'),
    '範囲カード': ('area_card', 'Area Card', 'tool'),
    '測量メガネ': ('survey_glasses', 'Survey Glasses', 'tool'),
    'レシピカード': ('recipe_card', 'Recipe Card', 'tool'),
    '手順カード': ('procedure_card', 'Procedure Card', 'tool'),
    'ニュートリノ観測所': ('neutrino_observatory', 'Neutrino Observatory', 'machine'),
    'ニュートリノ感度モジュール（Mk2）': ('neutrino_scanner_module_2', 'Neutrino Sensitivity Module Mk2', 'tool'),
    'ニュートリノ感度モジュール（Mk3）': ('neutrino_scanner_module_3', 'Neutrino Sensitivity Module Mk3', 'tool'),
    '慣性スタビライザー': ('inertial_stabilizer', 'Inertial Stabilizer', 'machine'),
    '残響共鳴器': ('echo_resonator', 'Echo Resonator', 'machine'),
    '慣性制御ガントレット': ('inertial_control_gauntlet', 'Inertial Control Gauntlet', 'tool'),
    'パネル受電器': ('gravity_panel_receiver', 'Panel Receiver', 'gravity'),
    '衝撃発電パネル': ('impact_generator_panel', 'Impact Generator Panel', 'gravity'),
    '低重力パネル': ('low_gravity_panel', 'Low-Gravity Panel', 'gravity'),
    '高重力パネル': ('high_gravity_panel', 'High-Gravity Panel', 'gravity'),
    '無重力ブロック': ('zero_gravity_block', 'Zero-Gravity Block', 'gravity'),
    '無重力コントロールボックス': ('zero_gravity_controller', 'Zero-Gravity Control Box', 'gravity'),

    # ---- 段階4 ----
    '圧縮ブロックLv2': ('compressed_block_2', 'Compressed Block Lv2', 'block'),
    '圧縮ブロックLv3': ('compressed_block_3', 'Compressed Block Lv3', 'block'),
    '圧縮ブロックLv2（混成）': ('compressed_block_2_mixed', 'Compressed Block Lv2 (Mixed)', 'structure'),
    '縮退圧縮炉フレーム': ('degenerate_compactor_frame', 'Degenerate Compactor Frame', 'part_block'),
    '縮退圧縮炉装甲板': ('degenerate_compactor_plate', 'Degenerate Compactor Armor Plate', 'part_block'),
    '縮退圧縮炉ラム': ('degenerate_compactor_ram', 'Degenerate Compactor Ram', 'part_block'),
    '縮退圧縮炉アンビル': ('degenerate_compactor_anvil', 'Degenerate Compactor Anvil', 'part_block'),
    '縮退圧縮炉冷却口': ('degenerate_compactor_vent', 'Degenerate Compactor Cooling Vent', 'part_block'),
    '縮退圧縮炉観察窓': ('degenerate_compactor_window', 'Degenerate Compactor Window', 'part_glass'),
    '縮退圧縮炉コントローラー': ('degenerate_compactor_controller', 'Degenerate Compactor Controller', 'machine'),
    '縮退圧縮炉': ('degenerate_compactor', 'Degenerate Compactor', 'structure'),
    '金属圧縮ブロックLv1': ('compressed_metal_block_1', 'Compressed Metal Block Lv1', 'block'),
    '金属圧縮ブロックLv2': ('compressed_metal_block_2', 'Compressed Metal Block Lv2', 'block'),
    '縮退物質殻': ('degenerate_matter_shell', 'Degenerate Matter Shell', 'item'),
    'C空洞フレーム': ('casimir_cavity_frame', 'C-Cavity Frame', 'part_block'),
    'C空洞真空ポンプ': ('casimir_cavity_pump', 'C-Cavity Vacuum Pump', 'part_block'),
    '鏡面プレート': ('casimir_cavity_mirror_plate', 'Mirror Plate', 'part_block'),
    'C空洞容器壁': ('casimir_cavity_wall', 'C-Cavity Vessel Wall', 'part_block'),
    'C空洞磁気シールド': ('casimir_cavity_shield', 'C-Cavity Magnetic Shield', 'part_block'),
    'C空洞観察窓': ('casimir_cavity_window', 'C-Cavity Window', 'part_glass'),
    'C空洞コントローラー': ('casimir_cavity_controller', 'C-Cavity Controller', 'machine'),
    'C空洞': ('casimir_cavity', 'C-Cavity', 'structure'),
    'アクシオン凝縮体': ('axion_condensate', 'Axion Condensate', 'fluid'),
    'データカード（培養データ）': ('data_card_culture_data', 'Data Card (Culture Data)', 'item'),
    '時間結晶育成槽': ('time_crystal_incubator', 'Time Crystal Incubator', 'machine'),
    '位相同期板': ('phase_sync_plate', 'Phase Sync Plate', 'item'),
    '縮退前駆体': ('degenerate_precursor', 'Degenerate Precursor', 'item'),
    '虚空捕集器': ('void_collector', 'Void Collector', 'machine'),
    '虚空の塵': ('void_dust', 'Void Dust', 'item'),
    '番人の投影核': ('sentinel_core', 'Sentinel Projection Core', 'item'),
    '縮退核': ('degenerate_nucleus', 'Degenerate Nucleus', 'item'),
    '時間結晶触媒': ('time_crystal_catalyst', 'Time Crystal Catalyst', 'catalyst'),
    '時間結晶モジュール': ('time_crystal_module', 'Time Crystal Module', 'item'),
    '覚醒の記録核': ('awakening_record_core', 'Awakened Record Core', 'item'),
    '覚醒の残響核': ('awakening_echo_core', 'Awakened Echo Core', 'item'),
    '覚醒の重力核': ('awakening_gravity_core', 'Awakened Gravity Core', 'item'),
    '覚醒の渦核': ('awakening_ergosphere_core', 'Awakened Ergosphere Core', 'item'),
    '精密アクチュエーター': ('precision_actuator', 'Precision Actuator', 'item'),
    '覚醒の製造核': ('awakening_foundry_core', 'Awakened Foundry Core', 'item'),
    '融合回路': ('fusion_circuit', 'Fusion Circuit', 'item'),
    '覚醒の融合核': ('awakening_fusion_core', 'Awakened Fusion Core', 'item'),
    '残響の断章': ('echo_chapter', 'Chapter of Echoes', 'item'),
    '重力の断章': ('gravity_chapter', 'Chapter of Weight', 'item'),
    '地平線の断章': ('horizon_chapter', 'Chapter of the Horizon', 'item'),
    '渦の断章': ('ergosphere_chapter', 'Chapter of the Vortex', 'item'),
    '終焉の記録': ('terminus_record', 'Terminus Record', 'item'),
    '記録者の光輪': ('archivist_halo', "Archivist's Halo", 'item'),
    '残光の翼': ('afterglow_wings', 'Afterglow Wings', 'tool'),
    'エキゾチック物質': ('exotic_matter', 'Exotic Matter', 'item'),
    '縮退熱炉フレーム': ('degenerate_furnace_frame', 'Degenerate Furnace Frame', 'part_block'),
    '縮退熱炉外装板': ('degenerate_furnace_shell', 'Degenerate Furnace Shell', 'part_block'),
    '縮退熱炉ピストン部': ('degenerate_furnace_piston', 'Degenerate Furnace Piston', 'part_block'),
    '縮退熱炉放熱フィン': ('degenerate_furnace_fin', 'Degenerate Furnace Radiator Fin', 'part_block'),
    '縮退熱炉熱交換管': ('degenerate_furnace_tube', 'Degenerate Furnace Heat Exchange Tube', 'part_block'),
    '縮退熱炉観察窓': ('degenerate_furnace_window', 'Degenerate Furnace Window', 'part_glass'),
    '縮退熱炉コントローラー': ('degenerate_furnace_controller', 'Degenerate Furnace Controller', 'machine'),
    '縮退熱炉': ('degenerate_furnace', 'Degenerate Furnace', 'structure'),
    'トポロジカル導線': ('topological_wire', 'Topological Wire', 'machine'),
    'トロイダル磁気コイル': ('toroidal_magnetic_coil', 'Toroidal Magnetic Coil', 'item'),
    'SMESモジュール': ('smes_module', 'SMES Module', 'machine'),
    '自動探査機ステーション': ('probe_station', 'Autonomous Probe Station', 'machine'),
    '磁気瓶': ('magnetic_bottle', 'Magnetic Bottle', 'tool'),
    'ストレンジ物質': ('strange_matter', 'Strange Matter', 'block'),
    'ストレンジレット': ('strangelet', 'Strangelet', 'part_block'),

    # ---- 段階5 ----
    'ホライズン・バス': ('horizon_bus', 'Horizon Bus', 'machine'),
    '炉殻ブロック': ('reactor_shell', 'Reactor Shell', 'part_block'),
    'ジャイロ駆動部': ('reactor_gyro_drive', 'Gyro Drive', 'part_block'),
    '抽出ポート': ('reactor_extraction_port', 'Extraction Port', 'part_block'),
    '炉心安定化コイル': ('reactor_stabilizer', 'Reactor Stabilizer Coil', 'part_block'),
    '炉心質量警報器': ('reactor_mass_alarm', 'Reactor Mass Alarm', 'part_block'),
    '空のBH格納容器': ('empty_black_hole_vessel', 'Empty BH Containment Vessel', 'item'),
    '小型BH格納容器': ('micro_black_hole_vessel', 'Micro Black Hole Vessel', 'item'),
    'ブラックホール爆弾': ('black_hole_bomb', 'Black Hole Bomb', 'tool'),
    '重力場安定化ユニット': ('gravity_field_stabilizer', 'Gravity Field Stabilizer', 'item'),
    '炉心制御装置': ('reactor_core_controller', 'Core Controller', 'machine'),
    'Pリアクター': ('penrose_reactor', 'P-Reactor', 'structure'),
    'Hコレクター': ('hawking_collector', 'H-Collector', 'item'),
    'ジェット・コレクター': ('jet_collector', 'Jet Collector', 'item'),
    'エルゴスフィア・リング': ('ergosphere_ring', 'Ergosphere Ring', 'item'),
    'ジェット凝縮体': ('jet_condensate', 'Jet Condensate', 'item'),
    '人工星核': ('artificial_star_core', 'Artificial Star Core', 'item'),
    'H凝縮体': ('hawking_condensate', 'H-Condensate', 'item'),
    '特異点封入台': ('singularity_encapsulator', 'Singularity Encapsulator', 'machine'),
    '特異点の種': ('singularity_seed', 'Singularity Seed', 'item'),
    'シンギュラリティ・コア': ('singularity_core', 'Singularity Core', 'catalyst'),
    'ハロー捕集器': ('halo_collector', 'Halo Collector', 'machine'),
    'ダークマター': ('dark_matter', 'Dark Matter (WIMP)', 'fluid'),
    '重力閉じ込めタンク': ('gravitational_containment_tank', 'Gravitational Containment Tank', 'machine'),
    'シールド発生塔基壇': ('shield_tower_plinth', 'Shield Tower Plinth', 'part_block'),
    'シールド発生塔電力コイル': ('shield_tower_coil', 'Shield Tower Power Coil', 'part_block'),
    'シールド発生塔本体': ('shield_tower_body', 'Shield Tower Body', 'part_block'),
    'シールド発生塔導波管': ('shield_tower_waveguide', 'Shield Tower Waveguide', 'part_glass'),
    'シールド発生塔放射冠': ('shield_tower_crown', 'Shield Tower Emitter Crown', 'part_block'),
    'シールド発生塔コア': ('shield_tower_core', 'Shield Tower Core', 'machine'),
    'シールド許可証': ('shield_permit', 'Shield Permit', 'tool'),
    'イベントホライズン・シールド発生塔': ('event_horizon_shield', 'Event Horizon Shield Tower', 'structure'),
    'ワールドライン・アンカー（上位）': ('advanced_worldline_anchor', 'Worldline Anchor (Advanced)', 'machine'),
    'メトリック・ドライブ': ('metric_drive', 'Metric Drive', 'tool'),
    'グラビトン・マニピュレーター': ('graviton_manipulator', 'Graviton Manipulator', 'tool'),
    'Tシリンダーフレーム': ('tipler_frame', 'T-Cylinder Frame', 'part_block'),
    'Tシリンダー外殻': ('tipler_housing', 'T-Cylinder Housing', 'part_block'),
    'Tシリンダー軸受': ('tipler_bearing', 'T-Cylinder Bearing', 'part_block'),
    'Tシリンダー観察窓': ('tipler_window', 'T-Cylinder Window', 'part_glass'),
    'Tシリンダー時間結晶ホルダー': ('tipler_holder', 'T-Cylinder Time Crystal Holder', 'part_block'),
    'Tコア': ('tipler_core', 'T-Core', 'machine'),
    'Tシリンダー': ('tipler_cylinder', 'T-Cylinder', 'structure'),
    'ワームホール生成器外殻': ('wormhole_generator_shell', 'Wormhole Generator Shell', 'part_block'),
    'ワームホール生成器場コイル': ('wormhole_generator_coil', 'Wormhole Generator Field Coil', 'part_block'),
    'ワームホール生成器収束器': ('wormhole_generator_focuser', 'Wormhole Generator Focuser', 'part_block'),
    '磁気閉じ込め環': ('confinement_ring', 'Magnetic Confinement Ring', 'item'),
    'ワームホール生成器観察窓': ('wormhole_generator_window', 'Wormhole Generator Window', 'part_glass'),
    'ワームホール生成器ポート': ('wormhole_generator_port', 'Wormhole Generator Port', 'part_block'),
    'ワームホール生成器コア': ('wormhole_generator_core', 'Wormhole Generator Core', 'machine'),
    'ワームホール生成器': ('wormhole_generator', 'Wormhole Generator', 'structure'),
    '不安定なワームホールの口': ('unstable_wormhole_mouth', 'Unstable Wormhole Mouth', 'tool'),
    'ワームホールの口の筐体': ('wormhole_mouth_casing', 'Wormhole Mouth Casing', 'item'),
    'ワームホールの口': ('wormhole_mouth', 'Wormhole Mouth', 'machine'),
    'ワームホール固定化装置': ('wormhole_stabilizer', 'Wormhole Stabilizer', 'machine'),
    'ワームホール・ポート': ('wormhole_port', 'Wormhole Port', 'machine'),
    '創世炉の枠': ('genesis_frame', 'Genesis Frame', 'block'),
    '創世炉の柱': ('genesis_pylon', 'Genesis Pylon', 'block'),
    '創世炉の核': ('genesis_core', 'Genesis Core', 'genesis'),
    '原初の種': ('primordial_seed', 'Primordial Seed', 'item'),
    # 降着ジェット鍛造炉（0.15.0）: ブラックホールのジェットを絞ったビームで、素材を鍛える加工専用の施設
    '降着ジェット鍛造炉': ('accretion_jet_forge', 'Accretion Jet Forge', 'structure'),
    'ジェット鍛造炉の制御核': ('jet_forge_core', 'Jet Forge Core', 'machine'),
    'ジェット鍛造炉の基礎': ('jet_forge_foundation', 'Jet Forge Foundation', 'part_block'),
    'ジェット鍛造炉の拘束コイル': ('jet_forge_confinement_coil', 'Jet Forge Confinement Coil', 'part_block'),
    'ジェット鍛造炉の収束リング': ('jet_forge_collimator', 'Jet Forge Collimator Ring', 'part_block'),
    'ジェット鍛造炉の吸熱板': ('jet_forge_heat_sink', 'Jet Forge Heat Sink', 'part_block'),
    'ジェット鍛造炉の骨組み': ('jet_forge_truss', 'Jet Forge Truss', 'part_block'),
    'ジェット鍛造炉の浮揚器': ('jet_forge_levitator', 'Jet Forge Levitator', 'part_block'),
    'ジェット鍛造炉の回収口': ('jet_forge_collector', 'Jet Forge Collector', 'part_block'),
    'コラプサー・ビレット': ('collapsar_billet', 'Collapsar Billet', 'item'),
    'コラプサー・インゴット': ('collapsar_ingot', 'Collapsar Ingot', 'item'),

    # ---- 遺構回収物・復元品 ----
    '観測ログ': ('observation_log', 'Observation Log', 'uses'),
    '劣化した制御ユニット': ('degraded_control_unit', 'Degraded Control Unit', 'item'),
    '制御ユニット': ('control_unit', 'Control Unit', 'uses'),
    '量子データ片': ('quantum_data_fragment', 'Quantum Data Fragment', 'uses'),
    '劣化した冷却原子トラップ': ('degraded_cold_atom_trap', 'Degraded Cold Atom Trap', 'item'),
    '冷却原子トラップ': ('cold_atom_trap', 'Cold Atom Trap', 'uses'),
    '劣化した時間結晶の種': ('degraded_time_crystal_seed', 'Degraded Time Crystal Seed', 'item'),
    '時間結晶の種': ('time_crystal_seed', 'Time Crystal Seed', 'uses'),
    '培養データ': ('culture_data', 'Culture Data', 'uses'),
    '劣化したアノマリー・サンプル': ('degraded_anomaly_sample', 'Degraded Anomaly Sample', 'item'),
    'アノマリー・サンプル': ('anomaly_sample', 'Anomaly Sample', 'uses'),
    '休眠した特異点の種': ('dormant_singularity_seed', 'Dormant Singularity Seed', 'item'),

    # ---- 遺構の建材（作れない。遺構から持ち帰るだけ） ----
    '遺構パネル': ('ruin_panel', 'Ruin Panel', 'ruin_block'),
    'ひび割れた遺構パネル': ('cracked_ruin_panel', 'Cracked Ruin Panel', 'ruin_block'),
    '苔むした遺構パネル': ('mossy_ruin_panel', 'Mossy Ruin Panel', 'ruin_block'),
    '遺構のタイルパネル': ('tiled_ruin_panel', 'Tiled Ruin Panel', 'ruin_block'),
    '遺構の通気パネル': ('vented_ruin_panel', 'Vented Ruin Panel', 'ruin_block'),
    '遺構の帯パネル': ('striped_ruin_panel', 'Striped Ruin Panel', 'ruin_block'),
    '焦げた遺構パネル': ('scorched_ruin_panel', 'Scorched Ruin Panel', 'ruin_block'),
    # 深い遺構に残る、朽ちていない白い建材（硬く、鉄以上のツルハシで掘る）
    '無垢の遺構パネル': ('pristine_ruin_panel', 'Pristine Ruin Panel', 'ruin_block'),
    '無垢の遺構タイル': ('pristine_ruin_tiles', 'Pristine Ruin Tiles', 'ruin_block'),
    '無垢の遺構柱': ('pristine_ruin_pillar', 'Pristine Ruin Pillar', 'ruin_block'),
    '無垢の遺構導光板': ('pristine_ruin_light', 'Pristine Ruin Light Strip', 'ruin_block'),
    '割れた遺構ガラス': ('broken_ruin_glass', 'Broken Ruin Glass', 'ruin_glass'),
    '遺構ガラス': ('intact_ruin_glass', 'Ruin Glass', 'ruin_glass'),
    '強化遺構ガラス': ('reinforced_ruin_glass', 'Reinforced Ruin Glass', 'ruin_glass'),
    '遺構の照明': ('ruin_lamp', 'Ruin Lamp', 'ruin_block'),
    '遺構保管庫': ('ruin_cache', 'Ruin Cache', 'ruin_block'),
    '警備機ドック': ('ruin_guard_dock', 'Guard Dock', 'ruin_block'),
    '遺構の印刷台': ('ruin_android_fabricator', 'Ruin Android Fabricator', 'ruin_block'),
    '小型クリスタルメモリ（光刃型）': ('android_memory_blade', 'Compact Crystal Memory (Blade)', 'item'),
    '小型クリスタルメモリ（鞭型）': ('android_memory_whip', 'Compact Crystal Memory (Whip)', 'item'),
    '小型クリスタルメモリ（光剣型）': ('android_memory_saber', 'Compact Crystal Memory (Saber)', 'item'),
    '小型クリスタルメモリ（斧型）': ('android_memory_axe', 'Compact Crystal Memory (Axe)', 'item'),
    '小型クリスタルメモリ（ビット型）': ('android_memory_bit', 'Compact Crystal Memory (Bit)', 'item'),
    '小型クリスタルメモリ（射撃型）': ('android_memory_gunner', 'Compact Crystal Memory (Gunner)', 'item'),
    '小型クリスタルメモリ（刀型）': ('android_memory_katana', 'Compact Crystal Memory (Katana)', 'item'),
    '小型クリスタルメモリ（放電型）': ('android_memory_spark', 'Compact Crystal Memory (Spark)', 'item'),
    '小型クリスタルメモリ（換装型）': ('android_memory_shift', 'Compact Crystal Memory (Shift)', 'item'),
    '小型クリスタルメモリ（支援型）': ('android_memory_medic', 'Compact Crystal Memory (Medic)', 'item'),
    '小型クリスタルメモリ（大鎌型）': ('android_memory_scythe', 'Compact Crystal Memory (Scythe)', 'item'),
    '封印コンソール': ('seal_console', 'Seal Console', 'ruin_block'),
    '番人の封印核': ('guardian_core', 'Guardian Seal Core', 'boss_block'),
    '残響投影器': ('echo_projector', 'Echo Projector', 'boss_block'),
    '製造ライン': ('factory_line', 'Production Line', 'boss_block'),
    '工場のコンベア': ('factory_conveyor', 'Factory Conveyor', 'boss_block'),
    # ---- 最終実験施設・沈んだ炉心区画の前室の仕掛け（作れない。絵とモデルは blocks_extra7.py）
    '遺構の中継器': ('ruin_relay', 'Ruin Relay', 'boss_block'),
    '異常場の発生器': ('anomaly_emitter', 'Anomaly Field Emitter', 'boss_block'),
    '回転流の床': ('frame_drag_floor', 'Frame-Drag Floor', 'boss_block'),
    '制動器': ('drag_brake', 'Drag Brake', 'boss_block'),
    # ---- 地下アンドロイド研究所（作れない。絵とモデルは lab_blocks.py、登録は Java の SinguloBlocks）
    '研究所の白いパネル': ('lab_panel', 'Lab Panel', 'lab'),
    '研究所の帯入りパネル': ('lab_panel_lined', 'Lined Lab Panel', 'lab'),
    '研究所の床タイル': ('lab_tiles', 'Lab Floor Tiles', 'lab'),
    '研究所の構造材': ('lab_frame', 'Lab Frame', 'lab'),
    '研究所のガラス': ('lab_glass', 'Lab Glass', 'lab'),
    '施設灯': ('facility_light', 'Facility Light', 'lab'),
    '非常灯': ('emergency_light', 'Emergency Light', 'lab'),
    '耐圧殻': ('pressure_hull', 'Pressure Hull', 'lab'),
    '耐圧ガラス': ('pressure_glass', 'Pressure Glass', 'lab'),
    '溶接された蓋': ('welded_hatch', 'Welded Hatch', 'lab'),
    '隔壁': ('bulkhead', 'Bulkhead', 'lab'),
    '研究所のスライドドア': ('lab_door', 'Lab Sliding Door', 'lab'),
    '動力炉の制御盤': ('lab_reactor_console', 'Reactor Control Panel', 'lab'),
    '炉心': ('lab_reactor_core', 'Reactor Core', 'lab'),
    '動力導管': ('power_conduit', 'Power Conduit', 'lab'),
    'サーバーラック': ('server_rack', 'Server Rack', 'lab'),
    '記録端末': ('lab_terminal', 'Record Terminal', 'lab'),
    '素体カプセル': ('android_capsule', 'Body Capsule', 'lab'),
    '机のモニター': ('desk_monitor', 'Desk Monitor', 'lab'),
    'コーヒーメーカー': ('coffee_maker', 'Coffee Maker', 'lab'),
    '自動販売機': ('vending_machine', 'Vending Machine', 'lab'),
    # 自動販売機の缶と、コーヒーメーカーのコーヒー（飲める。Java の DrinkItem）
    '缶ソーダ': ('canned_soda', 'Canned Soda', 'item'),
    'スポーツドリンク': ('sports_drink', 'Sports Drink', 'item'),
    'エナジードリンク': ('energy_drink', 'Energy Drink', 'item'),
    'コーヒー': ('coffee', 'Coffee', 'item'),
    '書類の山': ('paper_stack', 'Stack of Papers', 'lab'),
    'ごみ箱': ('trash_bin', 'Trash Bin', 'lab'),
    '制御盤筐体': ('control_cabinet', 'Control Cabinet', 'lab'),
    '冷却系外装板': ('coolant_cladding', 'Coolant Cladding', 'lab'),
    'アナログメーター盤': ('dial_panel', 'Analog Meter Panel', 'lab'),
    '系統表示盤': ('mimic_panel', 'Mimic Diagram Panel', 'lab'),
    '集合警報盤': ('annunciator_panel', 'Annunciator Panel', 'lab'),
    'オペレーターデスク': ('operator_desk', 'Operator Desk', 'lab'),
    'オペレーターチェア': ('operator_chair', 'Operator Chair', 'lab'),
    'ルームライト': ('room_light', 'Room Light', 'lab'),
    # レイリー散乱パネル: 天井の空の投影板。研究所の天井のもの（作れない・回収できない）と、設計図から作るもの（FE で点く）
    'レイリー散乱パネル（研究所）': ('lab_rayleigh_panel', 'Lab Rayleigh Sky Panel', 'lab'),
    'レイリー散乱パネル': ('rayleigh_panel', 'Rayleigh Sky Panel', 'lab'),
    '人工空パネル': ('artificial_sky_panel', 'Artificial Sky Panel', 'lab'),
    '人工空パネル接続ケーブル': ('sky_panel_cable', 'Sky Panel Cable', 'lab'),
    '防音パネル': ('soundproof_panel', 'Soundproof Panel', 'lab'),
    '監視カメラ': ('security_camera', 'Security Camera', 'lab'),
    '監視カメラ制御盤': ('camera_controller', 'Camera Controller', 'lab'),
    '監視モニター': ('camera_monitor', 'Camera Monitor', 'lab'),
    '全天球カメラ': ('panoramic_camera', 'Panoramic Camera', 'lab'),
    '人工空パネル制御盤': ('sky_panel_controller', 'Sky Panel Controller', 'lab'),
    'カメラ中継器': ('camera_repeater', 'Camera Repeater', 'lab'),
    '有線映像ケーブル': ('video_cable', 'Video Cable', 'lab'),
    '監視サーバー': ('surveillance_server', 'Surveillance Server', 'lab'),
    '分割監視モニター': ('split_monitor', 'Split Monitor', 'lab'),
    '携帯監視端末': ('portable_monitor', 'Portable Monitor', 'tool'),
    '動体検知カメラ': ('motion_camera', 'Motion Detection Camera', 'lab'),
    '遺構の照明（琥珀）': ('ruin_lamp_amber', 'Ruin Lamp (Amber)', 'ruin_block'),
    '遺構の照明（翠）': ('ruin_lamp_verdant', 'Ruin Lamp (Verdant)', 'ruin_block'),
    '遺構の照明（菫）': ('ruin_lamp_violet', 'Ruin Lamp (Violet)', 'ruin_block'),
    '遺構の照明（紅）': ('ruin_lamp_crimson', 'Ruin Lamp (Crimson)', 'ruin_block'),

    # ---- 建材（自分で作れる。遺構の建材とは別の、新しいパネル）
    'ホワイトパネル': ('white_panel', 'White Panel', 'deco'),
    '発光ホワイトパネル': ('white_light_panel', 'Glowing White Panel', 'deco'),
    # 研究所のスライドドアに似せた、作れるドア（絵とモデルは lab_blocks.py）
    'ホワイトスライドドア': ('white_sliding_door', 'White Sliding Door', 'lab'),
    '黒色強化パネル': ('black_reinforced_panel', 'Black Reinforced Panel', 'deco'),
    'コラプサー強化パネル': ('collapsar_reinforced_panel', 'Collapsar Reinforced Panel', 'deco'),
    '発光コラプサー強化パネル': ('collapsar_reinforced_light_panel', 'Glowing Collapsar Reinforced Panel', 'deco'),
    '発光黒色強化パネル': ('black_reinforced_light_panel', 'Glowing Black Reinforced Panel', 'deco'),
    'ホワイトガラスパネル': ('white_glass_panel', 'White Glass Panel', 'deco_glass'),
    '四芒星ホワイトガラスパネル': ('white_star_glass_panel', 'Starred White Glass Panel', 'deco_glass'),
    '黒色強化ガラス': ('black_reinforced_glass', 'Black Reinforced Glass', 'deco_glass'),
    'コラプサー強化ガラス': ('collapsar_reinforced_glass', 'Collapsar Reinforced Glass', 'deco_glass'),
    '四芒星コラプサー強化ガラス': ('collapsar_star_glass', 'Starred Collapsar Reinforced Glass', 'deco_glass'),
    '四芒星黒色強化ガラス': ('black_star_glass', 'Starred Black Reinforced Glass', 'deco_glass'),
    'アンドロイド遮断ガラス': ('android_barrier_glass', 'Android Barrier Glass', 'deco_glass'),
    '模様入りアンドロイド遮断ガラス': ('android_barrier_glass_patterned', 'Patterned Android Barrier Glass', 'deco_glass'),
    'アンドロイド透過ガラス': ('android_gate_glass', 'Android Gate Glass', 'deco_glass'),
    '模様入りアンドロイド透過ガラス': ('android_gate_glass_patterned', 'Patterned Android Gate Glass', 'deco_glass'),

    # ---- 封印コンテナ（遺構に眠り、次の段階の鍵で開く。段階が進めば自分でも作れる） ----
    '封印コンテナ（磁気錠）': ('sealed_container_1', 'Sealed Container (Magnetic Lock)', 'container'),
    '封印コンテナ（量子錠）': ('sealed_container_2', 'Sealed Container (Quantum Lock)', 'container'),
    '封印コンテナ（時間錠）': ('sealed_container_3', 'Sealed Container (Temporal Lock)', 'container'),
    '封印コンテナ（特異点錠）': ('sealed_container_4', 'Sealed Container (Singularity Lock)', 'container'),
    '磁気錠の鍵': ('magnetic_key', 'Magnetic Key', 'item'),
    '量子錠の鍵': ('quantum_key', 'Quantum Key', 'item'),
    '時間錠の鍵': ('temporal_key', 'Temporal Key', 'item'),
    '特異点錠の鍵': ('singularity_key', 'Singularity Key', 'item'),
    # 封印コンテナの中からしか出ないもの
    'オーバークロック・チップ': ('overclock_chip', 'Overclock Chip', 'item'),
    '重力ブーツ': ('gravity_boots', 'Gravity Boots', 'tool'),
    '触媒安定化剤': ('catalyst_stabilizer', 'Catalyst Stabilizer', 'tool'),
    '次元ポケット': ('dimensional_pocket', 'Dimensional Pocket', 'tool'),
    '封印記録': ('sealed_record', 'Sealed Record', 'tool'),

    # ---- レシピ外で必要なもの ----
    '失活したミュオン触媒': ('spent_muon_catalyst', 'Spent Muon Catalyst', 'item'),
    '失活したBE凝縮触媒': ('spent_bose_condensate_catalyst', 'Spent BE Condensate Catalyst', 'item'),
    '失活した時間結晶触媒': ('spent_time_crystal_catalyst', 'Spent Time Crystal Catalyst', 'item'),
    '失活したシンギュラリティ・コア': ('spent_singularity_core', 'Spent Singularity Core', 'item'),
    '酸素': ('oxygen', 'Oxygen', 'fluid'),
    '磁気単極子': ('magnetic_monopole', 'Magnetic Monopole', 'item'),
    'クリスタルメモリ': ('crystal_memory', 'Crystal Memory', 'item'),
    '解読した記録': ('decoded_record', 'Decoded Record', 'tool'),
}

# recipes.py で mod の成果物として書かれているが、実体はバニラのアイテム
OUTPUT_ALIASES = {
    '番人の投影核（再構成）': 'singulo:sentinel_core',
    '縮退核（再構成）': 'singulo:degenerate_nucleus',
    'SMESモジュール（セルから）': 'singulo:smes_module',
    'プログラムカード（写し）': 'singulo:program_card',
    '縮退物質殻（ストレンジ物質）': 'singulo:degenerate_matter_shell',
    'ミュオン束（リサイクル）': 'singulo:muon_bundle',
    'ミュオン触媒（リサイクル）': 'singulo:muon_catalyst',
    'BE凝縮触媒（リサイクル）': 'singulo:bose_condensate_catalyst',
    '時間結晶触媒（リサイクル）': 'singulo:time_crystal_catalyst',
    '残響の欠片': 'minecraft:echo_shard',
    '未焼成セラミック（火打石）': 'singulo:unfired_ceramic',
    '石灰粉（作業台）': 'singulo:limestone_powder',
    # 0.10.0: 装置で作るバニラの素材
    '砂利（粉砕）': 'minecraft:gravel',
    '砂（粉砕）': 'minecraft:sand',
    '砂（砂岩）': 'minecraft:sand',
    '氷（圧縮）': 'minecraft:ice',
    '氷塊（圧縮）': 'minecraft:packed_ice',
    '青氷（圧縮）': 'minecraft:blue_ice',
    '氷塊（冷却塔）': 'minecraft:packed_ice',
    '黒曜石（冷却塔）': 'minecraft:obsidian',
    'ネザー水晶（合成）': 'minecraft:quartz',
    'エンダーパール（量子もつれ）': 'minecraft:ender_pearl',
    'ダイヤモンド（縮退）': 'minecraft:diamond',
    '石炭（時間）': 'minecraft:coal',
    '苔むした丸石（時間）': 'minecraft:mossy_cobblestone',
    '錆びた銅（時間）': 'minecraft:oxidized_copper',
    '銅インゴット（精錬）': 'minecraft:copper_ingot',
    '金インゴット（核変換）': 'minecraft:gold_ingot',
    '鋼鉄インゴット（転炉）': 'singulo:steel_ingot',
    '隕鉄インゴット（焼成炉）': 'singulo:meteoric_iron_ingot',
    'ティーカップ（焼成炉）': 'singulo:android_teacup',
    'グロウストーンダスト（蛍光体）': 'minecraft:glowstone_dust',
    '氷（ペルチェ）': 'minecraft:ice',
    '骨粉（凍結粉砕）': 'minecraft:bone_meal',
    'ブレイズパウダー（凍結粉砕）': 'minecraft:blaze_powder',
    '糸（凍結粉砕）': 'minecraft:string',
    '鉄の塊（鉄の剣）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のツルハシ）': 'minecraft:iron_nugget',
    '鉄の塊（鉄の斧）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のシャベル）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のクワ）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のヘルメット）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のチェストプレート）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のレギンス）': 'minecraft:iron_nugget',
    '鉄の塊（鉄のブーツ）': 'minecraft:iron_nugget',
    '金の塊（金の剣）': 'minecraft:gold_nugget',
    '金の塊（金のツルハシ）': 'minecraft:gold_nugget',
    '金の塊（金の斧）': 'minecraft:gold_nugget',
    '金の塊（金のシャベル）': 'minecraft:gold_nugget',
    '金の塊（金のクワ）': 'minecraft:gold_nugget',
    '金の塊（金のヘルメット）': 'minecraft:gold_nugget',
    '金の塊（金のチェストプレート）': 'minecraft:gold_nugget',
    '金の塊（金のレギンス）': 'minecraft:gold_nugget',
    '金の塊（金のブーツ）': 'minecraft:gold_nugget',
    '熱交換コア（氷塊）': 'singulo:cooling_tower_heat_exchange_core',
    '冷却塔冷却帯（氷塊）': 'singulo:cooling_tower_coolant_band',
    '超伝導ケーブル（銅導線）': 'singulo:superconducting_cable',
    'トポロジカル導線（超伝導ケーブル）': 'singulo:topological_wire',
    '銅インゴット（銅導線）': 'minecraft:copper_ingot',
    # 0.17.0: 潮汐紡糸機で伸ばして作るバニラの素材
    '糸（潮汐紡糸）': 'minecraft:string',
    '鎖（潮汐紡糸）': 'minecraft:chain',
    'ブレイズロッド（潮汐紡糸）': 'minecraft:blaze_rod',
    'ファントムの皮膜（潮汐紡糸）': 'minecraft:phantom_membrane',
    '鍾乳石（潮汐紡糸）': 'minecraft:pointed_dripstone',
}

# 同じ成果物の別レシピの、レシピのファイル名（成果物のIDのままだと、同じ装置の中で重なるもの）
ALIAS_RECIPE_IDS = {
    '番人の投影核（再構成）': 'sentinel_core_reconstructed',
    '縮退核（再構成）': 'degenerate_nucleus_reconstructed',
    'SMESモジュール（セルから）': 'smes_module_from_cell',
    'プログラムカード（写し）': 'program_card_copy',
    '砂利（粉砕）': 'gravel_from_cobblestone',
    '砂（粉砕）': 'sand_from_gravel',
    '砂（砂岩）': 'sand_from_sandstone',
    '氷（圧縮）': 'ice_from_snow',
    '氷塊（圧縮）': 'packed_ice_from_ice',
    '青氷（圧縮）': 'blue_ice_from_packed_ice',
    '氷塊（冷却塔）': 'packed_ice_from_water',
    '黒曜石（冷却塔）': 'obsidian_from_lava',
    'ネザー水晶（合成）': 'quartz_from_sand',
    'エンダーパール（量子もつれ）': 'ender_pearl_from_entanglement',
    'ダイヤモンド（縮退）': 'diamond_from_coal',
    '石炭（時間）': 'coal_from_logs',
    '苔むした丸石（時間）': 'mossy_cobblestone_from_time',
    '錆びた銅（時間）': 'oxidized_copper_from_time',
    '銅インゴット（精錬）': 'copper_ingot_refined',
    '金インゴット（核変換）': 'gold_ingot_from_bismuth',
    '鋼鉄インゴット（転炉）': 'steel_ingot_from_oxygen',
    '隕鉄インゴット（焼成炉）': 'meteoric_iron_ingot_from_kiln',
    'ティーカップ（焼成炉）': 'android_teacup_from_kiln',
    'グロウストーンダスト（蛍光体）': 'glowstone_dust_from_phosphor',
    '氷（ペルチェ）': 'ice_from_peltier',
    '骨粉（凍結粉砕）': 'bone_meal_cryo_milled',
    'ブレイズパウダー（凍結粉砕）': 'blaze_powder_cryo_milled',
    '糸（凍結粉砕）': 'string_cryo_milled',
    '鉄の塊（鉄の剣）': 'iron_nugget_from_iron_sword',
    '鉄の塊（鉄のツルハシ）': 'iron_nugget_from_iron_pickaxe',
    '鉄の塊（鉄の斧）': 'iron_nugget_from_iron_axe',
    '鉄の塊（鉄のシャベル）': 'iron_nugget_from_iron_shovel',
    '鉄の塊（鉄のクワ）': 'iron_nugget_from_iron_hoe',
    '鉄の塊（鉄のヘルメット）': 'iron_nugget_from_iron_helmet',
    '鉄の塊（鉄のチェストプレート）': 'iron_nugget_from_iron_chestplate',
    '鉄の塊（鉄のレギンス）': 'iron_nugget_from_iron_leggings',
    '鉄の塊（鉄のブーツ）': 'iron_nugget_from_iron_boots',
    '金の塊（金の剣）': 'gold_nugget_from_golden_sword',
    '金の塊（金のツルハシ）': 'gold_nugget_from_golden_pickaxe',
    '金の塊（金の斧）': 'gold_nugget_from_golden_axe',
    '金の塊（金のシャベル）': 'gold_nugget_from_golden_shovel',
    '金の塊（金のクワ）': 'gold_nugget_from_golden_hoe',
    '金の塊（金のヘルメット）': 'gold_nugget_from_golden_helmet',
    '金の塊（金のチェストプレート）': 'gold_nugget_from_golden_chestplate',
    '金の塊（金のレギンス）': 'gold_nugget_from_golden_leggings',
    '金の塊（金のブーツ）': 'gold_nugget_from_golden_boots',
    '超伝導ケーブル（銅導線）': 'superconducting_cable_from_copper_wire',
    'トポロジカル導線（超伝導ケーブル）': 'topological_wire_from_superconducting_cable',
    '銅インゴット（銅導線）': 'copper_ingot_from_copper_wire',
    '糸（潮汐紡糸）': 'string_from_tidal_spindle',
    '鎖（潮汐紡糸）': 'chain_from_tidal_spindle',
    'ブレイズロッド（潮汐紡糸）': 'blaze_rod_from_tidal_spindle',
    'ファントムの皮膜（潮汐紡糸）': 'phantom_membrane_from_tidal_spindle',
    '鍾乳石（潮汐紡糸）': 'pointed_dripstone_from_tidal_spindle',
}

# 通常版と同じ部品を2回分まとめて組む精密組立レシピ。
PAIRED_ASSEMBLY_PARTS = ('縮退圧縮炉フレーム', 'C空洞フレーム', '縮退熱炉フレーム', '鏡面プレート')
for _part in PAIRED_ASSEMBLY_PARTS:
    _variant = f'{_part}（2回分）'
    OUTPUT_ALIASES[_variant] = 'singulo:' + MOD[_part][0]
    ALIAS_RECIPE_IDS[_variant] = MOD[_part][0] + '_pair'

# 成果物と一緒に出る副産物: レシピ名 → (副産物, 個数)
BYPRODUCTS = {
    '銅インゴット（精錬）': ('ビスマスインゴット', 1),
}

# 材料にするときは、他modの同じ金属も受け付けるタグにする（成果物は mod のアイテム）
INGREDIENT_TAGS = {
    '亜鉛インゴット': 'c:ingots/zinc',
    'ビスマスインゴット': 'c:ingots/bismuth',
}

VANILLA = {
    'アメジストの欠片': 'minecraft:amethyst_shard',
    'エンダーアイ': 'minecraft:ender_eye',
    'エンダーパール': '#c:ender_pearls',
    'ガラス': '#c:glass_blocks/colorless',
    # 施設の建材（設計図）の材料
    '苔ブロック': 'minecraft:moss_block',
    '鉄格子': 'minecraft:iron_bars',
    'ラピスラズリ': '#c:gems/lapis',
    '橙色の染料': '#c:dyes/orange',
    '緑色の染料': '#c:dyes/green',
    '紫色の染料': '#c:dyes/purple',
    '赤色の染料': '#c:dyes/red',
    '青色の染料': '#c:dyes/blue',
    '白色の染料': '#c:dyes/white',
    '黒色の染料': '#c:dyes/black',
    'ガラス板': '#c:glass_panes/colorless',
    # Mekanism（任意の連携。Mekanism が入っているときだけ読まれるレシピに使う）
    '基本ケミカルタンク': 'mekanism:basic_chemical_tank',
    'オスミウムインゴット': '#c:ingots/osmium',
    '注入合金': 'mekanism:alloy_infused',
    '基本制御回路': 'mekanism:basic_control_circuit',
    'グロウストーンダスト': '#c:dusts/glowstone',
    'コンパス': 'minecraft:compass',
    'スカルク': 'minecraft:sculk',
    'スカルクセンサー': 'minecraft:sculk_sensor',
    'オブザーバー': 'minecraft:observer',
    'スライムボール': '#forge:slime_balls',
    'ダイヤモンド': '#forge:gems/diamond',
    'ネザースター': '#singulo:star_core',
    'ネザー水晶': '#forge:gems/quartz',
    'ネザライトインゴット': '#forge:ingots/netherite',
    'バケツ': 'minecraft:bucket',
    'ホッパー': 'minecraft:hopper',
    'ダイヤモンドのツルハシ': 'minecraft:diamond_pickaxe',
    'ダイヤモンドの斧': 'minecraft:diamond_axe',
    'ダイヤモンドのクワ': 'minecraft:diamond_hoe',
    '釣り竿': 'minecraft:fishing_rod',
    '羊毛': '#minecraft:wool',
    '糸': '#forge:strings',
    '紙': 'minecraft:paper',
    '花': '#minecraft:small_flowers',
    '棒': '#forge:rods/wooden',
    '本': 'minecraft:book',
    'ピストン': 'minecraft:piston',
    'チェスト': '#c:chests/wooden',
    '鉄のトラップドア': 'minecraft:iron_trapdoor',
    '板材': '#minecraft:planks',
    '作業台（ブロック）': 'minecraft:crafting_table',
    'ファントムの皮膜': 'minecraft:phantom_membrane',
    '金塊': '#c:nuggets/gold',
    '小麦': '#c:crops/wheat',
    'たいまつ': 'minecraft:torch',
    '鎖': 'minecraft:chain',
    'レッドストーン': '#c:dusts/redstone',
    '時計': 'minecraft:clock',
    '残響の欠片（型）': 'minecraft:echo_shard',
    '深層岩': '#singulo:helium_bearing_stone',
    '溶鉱炉': 'minecraft:blast_furnace',
    # 石炭の代わりに炭素粉（木炭から）でもよい（タグ singulo:carbon）
    '石炭': '#singulo:carbon',
    '砂': '#c:sands',
    '粘土玉': 'minecraft:clay_ball',
    '鉄インゴット': '#forge:ingots/iron',
    '避雷針': 'minecraft:lightning_rod',
    '銅インゴット': '#forge:ingots/copper',
    '青氷': 'minecraft:blue_ice',
    '氷塊': 'minecraft:packed_ice',
    '火打石': 'minecraft:flint',
    # 骨粉の代わりに石灰粉でもよい（タグ singulo:ceramic_flux）
    '骨粉': '#singulo:ceramic_flux',
    '方解石': '#singulo:limestone',
    '丸石': '#c:cobblestones/normal',
    '砂利': '#c:gravels',
    '砂岩': 'minecraft:sandstone',
    '雪ブロック': 'minecraft:snow_block',
    '氷': 'minecraft:ice',
    '原木': '#minecraft:logs',
    '木炭': 'minecraft:charcoal',
    '石炭ブロック': '#c:storage_blocks/coal',
    '銅ブロック': 'minecraft:copper_block',
    '凝灰岩': 'minecraft:tuff',
    '火薬': 'minecraft:gunpowder',
    '骨': 'minecraft:bone',
    'ブレイズロッド': '#c:rods/blaze',
    '鉄の剣': 'minecraft:iron_sword',
    '鉄のツルハシ': 'minecraft:iron_pickaxe',
    '鉄の斧': 'minecraft:iron_axe',
    '鉄のシャベル': 'minecraft:iron_shovel',
    '鉄のクワ': 'minecraft:iron_hoe',
    '鉄のヘルメット': 'minecraft:iron_helmet',
    '鉄のチェストプレート': 'minecraft:iron_chestplate',
    '鉄のレギンス': 'minecraft:iron_leggings',
    '鉄のブーツ': 'minecraft:iron_boots',
    '金の剣': 'minecraft:golden_sword',
    '金のツルハシ': 'minecraft:golden_pickaxe',
    '金の斧': 'minecraft:golden_axe',
    '金のシャベル': 'minecraft:golden_shovel',
    '金のクワ': 'minecraft:golden_hoe',
    '金のヘルメット': 'minecraft:golden_helmet',
    '金のチェストプレート': 'minecraft:golden_chestplate',
    '金のレギンス': 'minecraft:golden_leggings',
    '金のブーツ': 'minecraft:golden_boots',
    '粗銅': '#c:raw_materials/copper',
    '黒曜石': '#c:obsidians',
    'ブレイズパウダー': 'minecraft:blaze_powder',
    '革': '#c:leathers',
    '石': 'minecraft:stone',
}

# 液体（バニラ）
VANILLA_FLUIDS = {
    '水': 'minecraft:water',
    '溶岩': 'minecraft:lava',
}

# 質量で受け付ける疑似材料（圧縮機の質量バッファで扱う）
MASS_INPUTS = {
    '質量値': False,   # 任意のブロック
    '金属質量': True,  # #singulo:metal_core のみ
}

# 鋼鉄は他modの鋼鉄も受け付ける（設計の柱5）
STEEL_TAG = '#forge:ingots/steel'
STEEL_PLATE_TAG = '#forge:plates/steel'

# 製作場所 → 装置ID（バニラの製作場所は別扱い）
STATIONS = {
    '焼成炉': 'kiln',
    'ペルチェ冷却器': 'peltier_cooler',
    '圧縮機': 'compressor',
    '電解槽': 'electrolyzer',
    '精密組立台': 'precision_assembler',
    'アーカイブ端末': 'archive_terminal',
    '極低温冷却塔': 'cryogenic_cooling_tower',
    '粒子加速器': 'particle_accelerator',
    '触媒反応器': 'catalytic_reactor',
    'レーザー冷却器': 'laser_cooler',
    '残響共鳴器': 'echo_resonator',
    '量子もつれ合成器': 'entanglement_synthesizer',
    'C空洞': 'casimir_cavity',
    '時間結晶育成槽': 'time_crystal_incubator',
    '縮退圧縮炉': 'degenerate_compactor',
    '特異点封入台': 'singularity_encapsulator',
    'Pリアクター（発電モード）': 'penrose_reactor_power',
    'Pリアクター（触媒モード）': 'penrose_reactor_catalyst',
    'ハロー捕集器': 'halo_collector',
    'ワームホール生成器': 'wormhole_generator',
    'ワームホール固定化装置': 'wormhole_stabilizer',
    # レシピの JSON（type: singulo:machine、station: accretion_jet_forge）を JetForgeBlockEntity が読む
    '降着ジェット鍛造炉': 'accretion_jet_forge',
}
# 専用の処理で動く製作場所（レシピの JSON は作らない）
CUSTOM_STATIONS = {'ハロー捕集器', 'ワームホール生成器', 'ワームホール固定化装置'}

STAGE_COLORS = {  # 発光ラインの色（段階ごと）
    1: (120, 210, 240),
    2: (150, 230, 255),
    3: (190, 170, 255),
    4: (255, 200, 120),
    5: (255, 255, 255),
}

# 触媒 → 使い切ったときに残る失活触媒
SPENT = {
    'ミュオン触媒': '失活したミュオン触媒',
    'BE凝縮触媒': '失活したBE凝縮触媒',
    '時間結晶触媒': '失活した時間結晶触媒',
    'シンギュラリティ・コア': '失活したシンギュラリティ・コア',
}
# 失活品でも材料にできる組み合わせ（成果物, 材料の触媒）。材料はタグ singulo:<触媒ID>s で受ける
ACCEPTS_SPENT = {('BE凝縮触媒', 'ミュオン触媒')}

# レシピで触媒を使うとき、そのティア以上の触媒で払える（CatalystHelper.tierOf と同じ）。
CATALYST_TIERS = {'ミュオン触媒': 2, 'BE凝縮触媒': 3, '時間結晶触媒': 4, 'シンギュラリティ・コア': 5}

# マルチブロックの大きさの下限（冷却塔の高さなど）があるレシピ
MIN_SIZE = {'液体ヘリウム': 10, '液体ヘリウム・カートリッジ': 10, 'ニホニウム': 16}

# 0.16.0 cosmic facilities
from cosmic_content import IDS as _COSMIC_IDS
MOD.update(_COSMIC_IDS)
STATIONS["潮汐紡糸機"] = "tidal_spindle"

# 0.17.0 液体パイプの段階・液体のドローン発着ポート・液体カプセル
from logistics_content import IDS as _LOGISTICS_IDS
MOD.update(_LOGISTICS_IDS)

# 0.18.0 RGB染色台
from decor_content import IDS as _DECOR_IDS
MOD.update(_DECOR_IDS)

# 0.18.0 印刷された食品（フードプリンター・フードカートリッジ・宇宙食）
from food_content import IDS as _FOOD_IDS, VANILLA as _FOOD_VANILLA
MOD.update(_FOOD_IDS)
VANILLA.update(_FOOD_VANILLA)
# 1.0.0 アンドロイドの装飾24種類と服13種類
from attire_content import IDS as _ATTIRE_IDS, VANILLA as _ATTIRE_VANILLA
MOD.update(_ATTIRE_IDS)
VANILLA.update(_ATTIRE_VANILLA)
from tailoring_content import IDS as _TAILORING_IDS, STATION as _TAILORING
MOD.update(_TAILORING_IDS)
STATIONS[_TAILORING] = _TAILORING_IDS[_TAILORING][0]
from cover_content import IDS as _COVER_IDS
MOD.update(_COVER_IDS)

# 0.20.0 建材の階段・ハーフブロック・塀
from building_variants import IDS as _VARIANT_IDS
MOD.update(_VARIANT_IDS)

# 0.24.0 アンドロイドのプログラム
from program_content import IDS as _PROGRAM_IDS
MOD.update(_PROGRAM_IDS)

# 0.24.0 アンドロイドの改良
from upgrade_content import IDS as _UPGRADE_IDS
MOD.update(_UPGRADE_IDS)

# 0.25.0 拠点防衛戦（誘引ビーコン）
from raid_content import IDS as _RAID_IDS
MOD.update(_RAID_IDS)

# 0.26.0 創世炉の銀河の「その後」（銀河ホロ投影台・天文観測所）
from astro_content import IDS as _ASTRO_IDS
MOD.update(_ASTRO_IDS)

# 0.26.0 拠点の物理インフラ・待機ドック・連動装飾（重力リフトほか）
from infra_content import IDS as _INFRA_IDS
MOD.update(_INFRA_IDS)

# 0.27.0 施設転写機（生まれなかった遺構を本来の場所に一度だけ生む）
from imprinter_content import IDS as _IMPRINTER_IDS
MOD.update(_IMPRINTER_IDS)

from construction_content import IDS as _CONSTRUCTION_IDS
MOD.update(_CONSTRUCTION_IDS)

# 0.29.0 露天採掘とステーションのモジュール
from open_pit_content import IDS as _OPEN_PIT_IDS
MOD.update(_OPEN_PIT_IDS)
from black_hole_charge_content import IDS as _BLACK_HOLE_CHARGE_IDS
MOD.update(_BLACK_HOLE_CHARGE_IDS)
