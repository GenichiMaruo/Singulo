# Singulo 0.24.0 効果音の変更一覧

直近の音源整理で差し替えた90件。左列がゲーム内で音が鳴る場面、右列が新しく使う音。各欄に対応するサウンドイベントIDを併記した。

## Singulo内の音源を共有した59件

### ボス・封印核（20件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| 残響の番人 ／ 光の柱が立ち上がる<br>`singulo:echo_sentinel.circle_erupt` | 光刃型アンドロイドが光柱を呼ぶ音<br>`singulo:android.blade_cast` |
| 残響の番人の戦闘中の環境音<br>`singulo:echo_sentinel.drone` | 最後の記録者の戦闘中の環境音<br>`singulo:last_archivist.drone` |
| エルゴ球の大蛇 ／ 渦の光線が放たれる<br>`singulo:ergosphere_leviathan.breath_fire` | 九尾の光線が床を薙ぐ音<br>`singulo:nine_tails.beam` |
| エルゴ球の大蛇 ／ 床が裂けて何かが噴き上がる<br>`singulo:ergosphere_leviathan.burst` | ホライズン・ウォーデンの衝撃波<br>`singulo:horizon_warden.shockwave` |
| エルゴ球の大蛇が突進する<br>`singulo:ergosphere_leviathan.dive` | 九尾の突進<br>`singulo:nine_tails.dash` |
| エルゴ球の大蛇 ／ 渦がつぶれる<br>`singulo:ergosphere_leviathan.implode` | 重力の澱の核がつぶれる音<br>`singulo:gravity_remnant.death_implode` |
| エルゴ球の大蛇 ／ 残骸から放電が走る<br>`singulo:ergosphere_leviathan.memory_discharge` | 放電塔が人工の雷を放つ音<br>`singulo:keraunos_tower.discharge` |
| エルゴ球の大蛇 ／ 鱗が弾け飛ぶ<br>`singulo:ergosphere_leviathan.molt` | 九尾の尾と装甲が外れ落ちる音<br>`singulo:nine_tails.purge` |
| ファウンドリ ／ 溶接レーザーが充填する<br>`singulo:foundry.laser_aim` | アンドロイドのレールガン充填（ピッチ 1.2倍）<br>`singulo:android.railgun_charge` |
| ファウンドリ ／ 製造ラインが止まる<br>`singulo:foundry.line_break` | 投影器の停止<br>`singulo:echo_projector.power_down` |
| 重力の澱 ／ 核が脈打つ<br>`singulo:gravity_remnant.pulse` | Jet Forgeのビームが脈打つ音<br>`singulo:jet_forge.pulse` |
| 封印核が目覚める<br>`singulo:guardian_core.awaken` | ブラックホールの形成<br>`singulo:black_hole.formation` |
| ホライズン・ウォーデン ／ 事象の地平線ビームが放たれる<br>`singulo:horizon_warden.beam_fire` | Jet Forgeのビーム照射開始音<br>`singulo:jet_forge.beam_start` |
| ホライズン・ウォーデンの戦闘中の環境音<br>`singulo:horizon_warden.drone` | ファウンドリの戦闘中の環境音<br>`singulo:foundry.drone` |
| ホライズン・ウォーデンが傷つく<br>`singulo:horizon_warden.hurt` | 九尾の陶磁装甲にひびが入る音<br>`singulo:nine_tails.hurt` |
| ホライズン・ウォーデン ／ レーザーが焼く<br>`singulo:horizon_warden.laser_loop` | Jet Forgeのビーム照射中のうなり<br>`singulo:jet_forge.beam` |
| 最後の記録者 ／ 小さな特異点が落ちる<br>`singulo:last_archivist.collapse` | 九尾の重力井戸がつぶれる音<br>`singulo:nine_tails.well_crush` |
| 最後の記録者 ／ 体が光の塵になる<br>`singulo:last_archivist.dissolve` | 残響の番人の投影がほどける音<br>`singulo:echo_sentinel.death_unravel` |
| 最後の記録者 ／ 光輪が揺らぐ<br>`singulo:last_archivist.hurt` | 残響の番人が傷ついて像が乱れる音（音量 80%）<br>`singulo:echo_sentinel.hurt` |
| 最後の記録者 ／ 特異点が吸い込む<br>`singulo:last_archivist.inhale` | ワームホール生成器の充填（ピッチ 1.25倍）<br>`singulo:wormhole_generator_charge` |

### アンドロイド（9件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| 刀型の居合で二刀が閃く<br>`singulo:android.katana_iai_flash` | 残響の番人が光の刃で斬る音<br>`singulo:echo_sentinel.strike` |
| 換装型が尾の砲で光弾を撃つ<br>`singulo:android.shift_shot` | 九尾が尾の砲を撃つ音（ピッチ 1.15倍）<br>`singulo:nine_tails.shot` |
| 換装型が尾の刃で薙ぐ<br>`singulo:android.shift_slash` | 九尾が尾で薙ぎ払う音（ピッチ 1.12倍）<br>`singulo:nine_tails.sweep` |
| 換装型が尾の槍で貫く<br>`singulo:android.shift_thrust` | 九尾が尾の槍を伸ばす音（ピッチ 1.08倍）<br>`singulo:nine_tails.lance` |
| 放電型が電力を注ぎ足す<br>`singulo:android.spark_link` | 放電型アンドロイドが仲間に給電する音<br>`singulo:android.spark_supply` |
| 放電型の掌底から放電する<br>`singulo:android.spark_palm` | 九尾の砲弾の着弾<br>`singulo:nine_tails.mortar_land` |
| 放電型が電荷を溜める<br>`singulo:android.spark_tenrai_charge` | 放電塔の充電<br>`singulo:keraunos_tower.charge` |
| 放電型の天雷が落ちる<br>`singulo:android.spark_tenrai_strike` | 放電塔が人工の雷を放つ音<br>`singulo:keraunos_tower.discharge` |
| スラスターで飛ぶ<br>`singulo:android.thruster` | ジェットドローンの飛行音<br>`singulo:drone.jet` |

### ドローン・ドローンポート（2件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| ドローンが解体される<br>`singulo:drone.dismantle` | 九尾の尾がちぎれる音<br>`singulo:nine_tails.tail_break` |
| ドローンが印刷し終わる<br>`singulo:drone.printed` | ドローンポートに荷物が届く音<br>`singulo:drone_port.arrive` |

### 装置・道具（28件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| 上位アンカーが固定する<br>`singulo:advanced_worldline_anchor_running` | ワールドライン・アンカーの固定音（ピッチ 0.83倍）<br>`singulo:worldline_anchor_running` |
| C空洞が震える<br>`singulo:casimir_cavity_running` | ワールドライン・アンカーの固定音（ピッチ 1.12倍）<br>`singulo:worldline_anchor_running` |
| 触媒反応器が反応する<br>`singulo:catalytic_reactor_running` | 電解槽の泡立ち<br>`singulo:electrolyzer_running` |
| 縮退圧縮炉が押しつぶす<br>`singulo:degenerate_compactor_running` | 圧縮機のプレス（ピッチ 0.88倍）<br>`singulo:compressor_running` |
| 縮退熱炉が燃える<br>`singulo:degenerate_furnace_running` | 焼成炉の燃焼<br>`singulo:kiln_running` |
| 量子もつれ合成器が共鳴する<br>`singulo:entanglement_synthesizer_running` | 残響共鳴器の共鳴<br>`singulo:echo_resonator_running` |
| フードプリンターが印刷する<br>`singulo:food_printer_running` | 精密組立台の組み立て音（ピッチ 1.15倍）<br>`singulo:precision_assembler_running` |
| 創世炉で光が一点に落ちる<br>`singulo:genesis.birth_collapse` | 重力の澱の核がつぶれる音<br>`singulo:gravity_remnant.death_implode` |
| 創世炉で宇宙が崩れかける<br>`singulo:genesis.collapse` | ブラックホールの形成<br>`singulo:black_hole.formation` |
| 創世炉が組み上がる<br>`singulo:genesis.form` | マルチブロックの組み立て完了音<br>`singulo:multiblock_formed` |
| 創世炉で質量が生まれる<br>`singulo:genesis.synth` | 虚空の塵の回収音<br>`singulo:void_collector.collect` |
| 重力操作器で物体を浮かせる<br>`singulo:graviton_manipulator_active` | 反重力ドローンの浮遊音<br>`singulo:drone.hover` |
| 重力操作器に重力をためる<br>`singulo:graviton_manipulator_charge` | SMESセルのうなり<br>`singulo:smes_cell_running` |
| 重力操作器で物体を投げ飛ばす<br>`singulo:graviton_manipulator_throw` | 重力の澱が瓦礫を撃ち出す音<br>`singulo:gravity_remnant.debris_launch` |
| ハロー捕集器が集める<br>`singulo:halo_collector_running` | ミュオン収集器の捕集音（音量 75%）<br>`singulo:muon_collector_running` |
| 衝撃が電気に変わる<br>`singulo:impact_generator.absorb` | 放電型アンドロイドが仲間に給電する音<br>`singulo:android.spark_supply` |
| 慣性スタビライザーが場を張る<br>`singulo:inertial_stabilizer_running` | ワールドライン・アンカーの固定音（ピッチ 0.94倍）<br>`singulo:worldline_anchor_running` |
| Jet Forgeの回収口に完成品が収まる<br>`singulo:jet_forge.collect` | ドローンポートに荷物が届く音<br>`singulo:drone_port.arrive` |
| レーザー冷却器が動く<br>`singulo:laser_cooler_running` | 極低温タービンの回転（ピッチ 1.14倍）<br>`singulo:cryogenic_turbine_running` |
| 核パスタが圧縮される<br>`singulo:pasta_accumulator_running` | 圧縮機のプレス（ピッチ 0.76倍）<br>`singulo:compressor_running` |
| 量子熱機関が動く<br>`singulo:quantum_heat_engine_running` | 熱電発電機の稼働音<br>`singulo:thermoelectric_generator_running` |
| シールドがうなる<br>`singulo:shield_tower_running` | SMESセルのうなり<br>`singulo:smes_cell_running` |
| 特異点封入台が封じ込める<br>`singulo:singularity_encapsulator_running` | 閉じ込めタンクのうなり<br>`singulo:containment_tank_running` |
| 重力懸垂タンクが液体を吊る<br>`singulo:suspension_reservoir_running` | 閉じ込めタンクのうなり<br>`singulo:containment_tank_running` |
| 潮汐紡糸機が糸を巻く<br>`singulo:tidal_spindle_running` | 精密組立台の組み立て音（ピッチ 0.84倍）<br>`singulo:precision_assembler_running` |
| 時間結晶育成槽が育てる<br>`singulo:time_crystal_incubator_running` | 残響共鳴器の共鳴<br>`singulo:echo_resonator_running` |
| Tシリンダーが回る<br>`singulo:tipler_cylinder_running` | 輸送ドローンのローター（ピッチ 0.8倍、音量 70%）<br>`singulo:drone.rotor` |
| ワームホール固定化装置が動く<br>`singulo:wormhole_stabilizer_running` | ワールドライン・アンカーの固定音（ピッチ 1.06倍）<br>`singulo:worldline_anchor_running` |

## マイクラ標準の音源に替えた31件

### ボス・封印核（7件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| 残響の番人が跳ぶ<br>`singulo:echo_sentinel.blink` | エンダーマンのテレポート<br>`minecraft:entity.enderman.teleport` |
| 残響の番人 ／ 記録結晶が砕ける<br>`singulo:echo_sentinel.death_shatter` | ガラスが割れる音<br>`minecraft:block.glass.break` |
| エルゴ球の大蛇 ／ 小さな何かが鳴く<br>`singulo:ergosphere_leviathan.hatchling` | シルバーフィッシュの鳴き声<br>`minecraft:entity.silverfish.ambient` |
| エルゴ球の大蛇 ／ 鱗が剥がれる<br>`singulo:ergosphere_leviathan.shed` | カメの甲羅を装備する音<br>`minecraft:item.armor.equip_turtle` |
| エルゴ球の大蛇 ／ 顎が閉じる<br>`singulo:ergosphere_leviathan.swallow` | ラヴェジャーの攻撃<br>`minecraft:entity.ravager.attack` |
| ファウンドリ ／ アームがつかんで投げる<br>`singulo:foundry.arm_grab` | ピストンが縮む音<br>`minecraft:block.piston.contract` |
| 重力の澱 ／ 瓦礫が集まる<br>`singulo:gravity_remnant.shell_regrow` | 玄武岩の設置<br>`minecraft:block.basalt.place` |

### アンドロイド（8件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| アンドロイドが充電を始める<br>`singulo:android.charge_start` | 銅の電球が点灯する音<br>`minecraft:block.copper_bulb.turn_on` |
| アンドロイドの充電が満ちる<br>`singulo:android.charged` | 音符ブロックの鉄琴<br>`minecraft:block.note_block.iron_xylophone` |
| 刀が納められる<br>`singulo:android.katana_sheathe` | ネザライト防具の装備<br>`minecraft:item.armor.equip_netherite` |
| 刀型が踏み込む<br>`singulo:android.katana_step` | ウィンドチャージを投げる音<br>`minecraft:entity.wind_charge.throw` |
| 刀が振られる<br>`singulo:android.katana_swing` | プレイヤーの剣の薙ぎ払い（音量 70%）<br>`minecraft:entity.player.attack.sweep` |
| 放電型が指先で火花を弾く<br>`singulo:android.spark_play` | 銅の電球が点灯する音<br>`minecraft:block.copper_bulb.turn_on` |
| アンドロイドが床を掃く<br>`singulo:android.sweep` | ブラシでブロックをこする音<br>`minecraft:item.brush.brushing.generic` |
| アンドロイドが植物の世話をする<br>`singulo:android.tend` | 作物を植える音<br>`minecraft:item.crop.plant` |

### ドローン・ドローンポート（6件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| ドローンの爪が箱をつかむ<br>`singulo:drone_port.clamp` | 鎖の設置<br>`minecraft:block.chain.place` |
| 昇降台が動く<br>`singulo:drone_port.lift` | ピストンが伸びる音<br>`minecraft:block.piston.extend` |
| 荷物が梱包される<br>`singulo:drone_port.pack` | 樽を閉じる音<br>`minecraft:block.barrel.close` |
| 印刷の腕がしまわれる<br>`singulo:drone.arm_retract` | ピストンが縮む音<br>`minecraft:block.piston.contract` |
| ドローンが壁を抜ける<br>`singulo:drone.phase` | エンダーマンのテレポート<br>`minecraft:entity.enderman.teleport` |
| ドローンの印刷が始まる<br>`singulo:drone.print_start` | 自動作業台のクラフト音<br>`minecraft:block.crafter.craft` |

### 装置・道具（10件）

| 音が鳴る場面 | 新しく使う音 |
| --- | --- |
| 上位アンカーにコアを埋め込む<br>`singulo:advanced_worldline_anchor_embed` | コンパスをロードストーンに紐づける音<br>`minecraft:item.lodestone_compass.lock` |
| 封じ込め槽にひびが走る<br>`singulo:containment_tank.crack` | ガラスを叩く音<br>`minecraft:block.glass.hit` |
| 深海採集器で高圧結晶ができる<br>`singulo:deep_sea_collector.collect` | アメジストブロックの設置<br>`minecraft:block.amethyst_block.place` |
| 縮退熱炉のピストンが押しつぶす<br>`singulo:degenerate_furnace_press` | ピストンが伸びる音<br>`minecraft:block.piston.extend` |
| 砂が雷ガラスになる<br>`singulo:fulgurite.form` | アメジストブロックの設置<br>`minecraft:block.amethyst_block.place` |
| 重力ブーツで壁を蹴って跳ぶ<br>`singulo:gravity_boots.wall_jump` | ブリーズが風を撃つ音（ピッチ 1.12倍、音量 70%）<br>`minecraft:entity.breeze.shoot` |
| 放電塔の射撃モードを切り替える<br>`singulo:keraunos_tower.mode` | レバーの切り替え<br>`minecraft:block.lever.click` |
| 探査機が帰ってくる<br>`singulo:probe_station_return` | 宝物庫のシャッターが閉まる音<br>`minecraft:block.vault.close_shutter` |
| 封印コンテナの台がせり上がる<br>`singulo:sealed_container.rise` | ピストンが伸びる音<br>`minecraft:block.piston.extend` |
| 封印コンテナの封印を解く<br>`singulo:sealed_container.unlock` | 宝物庫が起動する音<br>`minecraft:block.vault.activate` |
