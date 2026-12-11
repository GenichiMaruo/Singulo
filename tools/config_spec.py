# -*- coding: utf-8 -*-
"""Singulo の設定項目（設計上の仕様）。
- server: config/singulo-server.toml（ワールドごと。サーバー側で効く。変更はワールド再読み込みで反映）
- client: config/singulo-client.toml（各プレイヤーの見た目）
- datapack: data/singulo/... の JSON（/reload で反映。KubeJS や CraftTweaker からも変更可）
default は recipes.py の既定値と一致させる。
レシピに関わる設定（netherStar・compression の殻と炉殻・timeCrystalGrowthTicks・spentRecycleRatio・sculkPerShard）は、
既定値のままならデータパックのJSONをそのまま使い、既定値から変えたときだけ実行時にJSONより優先して当てはめる
（RecipeTweaks。JEIの表示も同じ）。preset の倍率はその上に掛かる。
"""

PRESETS = {
    'casual':   'ネザースター不要（点火まで0個）、触媒寿命×2、遺構の再生日数×0.5、ウォーデンHP×0.5、縮退物質殻の圧縮量×0.5',
    'standard': '個別の設定値をそのまま使う（既定）',
    'expert':   'ネザースター×2、触媒寿命×0.75、修復回数2回まで、縮退物質殻の圧縮量×1.5、点火エネルギー×2',
    'custom':   'standard と同じ扱い（個別の値を自分で決めたことを示す名札）',
}

# (セクション, キー, 既定値, 範囲・型, 何が変わるか)
SERVER = [
    ('facilityReconstruction', 'recipeEnabled', 'true', 'true / false', '施設再構築装置をクラフトできるか。既存の装置の使用可否には影響しない'),
    ('facilityReconstruction', 'multiplayerAccess', '"admins_only"', '"admins_only", "everyone", "disabled"', 'マルチプレイ、LAN公開中の施設再構築装置と施設転写機の使用権限。管理者のみ、全員、全員禁止のいずれか'),
    ('transport', 'pumpStartFe', '100', '1〜2,147,483,647（整数）', '電動液体ポンプが1 tickの最初の1 mBを搬出する電力（FE）'),
    ('transport', 'pumpFeAtHighFlow', '10000000', '1〜2,147,483,647（整数）', '21億 mB/tでのポンプ電力（FE/t）。開始電力から直線補間し、それ以上の流量にも同じ傾きを使う。開始電力以下にすると定額'),
    ('transport', 'pumpFePerMb', '0.0', '0.0〜2,147,483,647', '0で流量に応じた電力。正の値で旧方式の固定単価（FE/mB、最小0.001、0.001刻み）を指定する'),
    ('transport', 'minimumCableEfficiency', '0.5', '0.0〜1.0', '経路全体で残る電力の割合の下限。0で損失100%を許容'),
    ('transport', 'copperCableRate', '2000', '1〜9,223,372,036,854,775,807', 'ケーブルの転送上限（FE/t）'),
    ('transport', 'copperCableLoss', '0.001', '0.0〜1.0', 'ケーブル1ブロックあたりの損失率。経路の最低効率は minimumCableEfficiency で指定'),
    ('transport', 'superconductingCableRate', '1000000', '1〜9,223,372,036,854,775,807', 'ケーブルの転送上限（FE/t）'),
    ('transport', 'superconductingCableLoss', '0.0', '0.0〜1.0', 'ケーブル1ブロックあたりの損失率。経路の最低効率は minimumCableEfficiency で指定'),
    ('transport', 'topologicalCableRate', '100000000', '1〜9,223,372,036,854,775,807', 'ケーブルの転送上限（FE/t）'),
    ('transport', 'topologicalCableLoss', '0.0', '0.0〜1.0', 'ケーブル1ブロックあたりの損失率。経路の最低効率は minimumCableEfficiency で指定'),
    ('transport', 'horizonCableRate', '9223372036854775807', '1〜9,223,372,036,854,775,807', 'ケーブルの転送上限（FE/t）'),
    ('transport', 'horizonCableLoss', '0.0', '0.0〜1.0', 'ケーブル1ブロックあたりの損失率。経路の最低効率は minimumCableEfficiency で指定'),
    ('transport', 'copperPipeRate', '2000', '1〜9,223,372,036,854,775,807', '液体パイプの転送上限（mB/t）'),
    ('transport', 'vacuumPipeRate', '32000', '1〜9,223,372,036,854,775,807', '液体パイプの転送上限（mB/t）'),
    ('transport', 'superfluidPipeRate', '512000', '1〜9,223,372,036,854,775,807', '液体パイプの転送上限（mB/t）'),
    ('transport', 'horizonPipeRate', '9223372036854775807', '1〜9,223,372,036,854,775,807', '液体パイプの転送上限（mB/t）'),
    ('stages', 'stage1TimeMultiplier', '1.0', '0.000001〜1,000,000,000.0', '段階1の機械レシピの加工時間倍率（最低1 tick）'),
    ('stages', 'stage1EnergyMultiplier', '1.0', '0.0〜1,000,000,000.0', '段階1の機械レシピの電力倍率'),
    ('stages', 'stage2TimeMultiplier', '1.0', '0.000001〜1,000,000,000.0', '段階2の機械レシピの加工時間倍率（最低1 tick）'),
    ('stages', 'stage2EnergyMultiplier', '1.0', '0.0〜1,000,000,000.0', '段階2の機械レシピの電力倍率'),
    ('stages', 'stage3TimeMultiplier', '1.0', '0.000001〜1,000,000,000.0', '段階3の機械レシピの加工時間倍率（最低1 tick）'),
    ('stages', 'stage3EnergyMultiplier', '1.0', '0.0〜1,000,000,000.0', '段階3の機械レシピの電力倍率'),
    ('stages', 'stage4TimeMultiplier', '1.0', '0.000001〜1,000,000,000.0', '段階4の機械レシピの加工時間倍率（最低1 tick）'),
    ('stages', 'stage4EnergyMultiplier', '1.0', '0.0〜1,000,000,000.0', '段階4の機械レシピの電力倍率'),
    ('stages', 'stage5TimeMultiplier', '1.0', '0.000001〜1,000,000,000.0', '段階5の機械レシピの加工時間倍率（最低1 tick）'),
    ('stages', 'stage5EnergyMultiplier', '1.0', '0.0〜1,000,000,000.0', '段階5の機械レシピの電力倍率'),
    ('android', 'androidTankCapacity', '32000', '1〜2,147,483,647', '通常の液体・化学物質タンク1室の容量'),
    ('android', 'androidDualTankCapacity', '16000', '1〜2,147,483,647', '複合タンクの各室の容量'),
    ('android', 'androidBatteryCapacity', '2800', '1〜2,147,483,647', '追加バッテリー装着前の充電容量'),
    ('android', 'dockChargePerTick', '28', '0〜2,147,483,647', 'ステーションでの充電量/t'),
    ('android', 'portableChargePerTick', '28', '0〜2,147,483,647', '携帯充電器での充電量/t'),
    ('android', 'solarChargePerTick', '14', '0〜2,147,483,647', '太陽光での充電量/t'),
    ('android', 'restChargePerTick', '10', '0〜2,147,483,647', '休息時の充電量/t'),
    ('machines', 'dedicatedTankMultiplier', '1.0', '0.000001〜1,000,000,000.0', '専用加工機・発電機・暗黒物質装置・宇宙チャンバーのタンク容量倍率'),
    ('machines', 'forgePhaseTimeMultiplier', '1.0', '0.000001〜1,000,000,000.0', '降着ジェット鍛造炉の照射以外の5工程の時間倍率'),
    ('drone', 'shipmentBaseFe', '2000', '0〜2,147,483,647', '発送1便の固定電力（FE）'),
    ('drone', 'shipmentFePerBlock', '50', '0〜2,147,483,647', '発送距離1ブロックあたりの電力（FE）'),
    ('drone', 'cargoStacksPerFlight', '9', '1〜9', '1便に積み込む荷物枠の上限'),
    ('drone', 'fluidCapsuleCapacity', '64000', '1〜2,147,483,647', '1便に積める液体の量（mB）'),
    ('drone', 'crateTier1Capacity', '10000', '1〜2,147,483,647', '段階1の梱包箱・液体カプセルの飛行用電池容量（FE）'),
    ('drone', 'crateTier2Capacity', '40000', '1〜2,147,483,647', '段階2の梱包箱・液体カプセルの飛行用電池容量（FE）'),
    ('drone', 'crateTier3Capacity', '160000', '1〜2,147,483,647', '段階3の梱包箱・液体カプセルの飛行用電池容量（FE）'),
    ('general', 'preset', '"standard"', '"casual" / "standard" / "expert" / "custom"',
     '難易度の倍率を個別の値の上に掛ける。casual: スター不要・触媒寿命×2・遺構の再生×0.5・ウォーデンHP×0.5・殻の圧縮量×0.5。'
     'expert: スター×2・触媒寿命×0.75・修復2回まで・殻の圧縮量×1.5・点火エネルギー×2。standard と custom は個別の値のまま'),

    ('general', 'settingsVersion', '0', '0〜100（整数）',
     '設定ファイルの移行版。1で旧設備、2～4で液体ポンプの旧既定値を更新する。個別に調整した値は引き継ぐ'),

    # ネザースター
    ('netherStar', 'starsPerExoticBatch', '1', '0〜16（整数）', 'エキゾチック物質1回の製作に要るネザースターの数。0で不要'),
    ('netherStar', 'exoticBatchSize', '8', '1〜64（整数）', 'エキゾチック物質1回の製作で出る数'),
    ('netherStar', 'starsPerSingularityCore', '1', '0〜16（整数）', 'シンギュラリティ・コア1個に要るネザースターの数'),
    ('netherStar', 'allowArtificialStarCore', 'true', 'true / false', '人工星核をネザースターの代わりに使えるか（false ならSingulo の装置のレシピは本物のネザースターだけを受け付ける）'),
    ('netherStar', 'artificialStarCoreJetCondensate', '4', '1〜64（整数）', '人工星核1個に要るジェット凝縮体の数'),

    # 電力
    ('power', 'generatorOutputMultiplier', '1.0', '0.0〜1,000,000,000.0', '発電量の共通倍率。衝撃発電・Pリアクターのペレットによる発電も対象。0で発電を停止'),
    ('power', 'thermoelectricCoefficient', '0.10', '0.001〜10.0（FE/t・K）', '熱電発電機の温度差1Kあたり出力'),
    ('power', 'fuelCellOutput', '240', '0〜2,147,483,647（FE/t）', '水素燃料電池の最大出力'),
    ('power', 'impactEnergyPerBlock', '1000', '0〜2,147,483,647（FE）', '衝撃発電パネルで落下距離1ブロックから得る電力'),
    ('power', 'cryoTurbineOutput', '4500', '1〜2,147,483,647（FE/t）', '極低温タービンの最大出力（液体窒素はこれに見合う量だけ使う。取り戻せる電力は、冷却塔で液体窒素に詰めた電力の9割まで）'),
    ('power', 'fusionReactorOutput', '4000', '1〜2,147,483,647（FE/t）', 'ミュオン触媒核融合炉の出力'),
    ('power', 'quantumEngineOutput', '200000', '1〜2,147,483,647（FE/t）', '量子熱機関の出力'),
    ('power', 'degenerateFurnaceOutput', '5000000', '1〜2,147,483,647（FE/t）', '縮退熱炉の出力'),
    ('power', 'generatorLowerTierOutput', '0.25', '0.0〜1.0', '量子熱機関・縮退熱炉に1段下の触媒を入れたときの出力（定格に対する割合）。装置の速度倍率 lowerTierSpeed とは別'),
    ('power', 'penroseEnergyPerPellet', '20000000000', '1〜（FE）', '質量ペレット1個の質量エネルギー（降着効率を掛ける前）'),
    ('power', 'wormholeGeneratorPower', '100000000', '1〜2000000000（FE/t）', 'ワームホール生成器が10秒のあいだ毎tick必要とする電力'),
    ('power', 'gravityPanelPower', '40', '0〜1,000,000（FE/t）', '重力パネル1枚が働くのに毎tick必要な電力'),
    ('power', 'penroseMaxOutput', '2100000000', '1〜（FE/t）', 'Pリアクターの出力上限'),
    ('power', 'eddingtonPelletsPerSecondPer1000Mass', '1.0', '0.1〜100.0', 'エディントン限界（炉心質量1,000あたり毎秒の投入上限）'),
    ('power', 'ignitionEnergy', '50000000000', '1〜（FE）', 'Pリアクターの点火エネルギー'),
    ('power', 'ignitionWindowSeconds', '10', '1〜600（秒）', '点火エネルギーを注ぎ込む制限時間'),
    ('power', 'machineEnergyMultiplier', '1.0', '0.0〜1,000,000,000.0', '加工装置の消費電力倍率'),
    ('power', 'machineBufferMultiplier', '1.0', '1.0〜1,000,000,000.0', '加工装置の基本蓄電容量・受電速度・容量アップグレードの倍率。最大2,147,483,647 FE'),
    ('machines', 'stockUpgradeLimit', '1', '1〜2,147,483,647（個）', '精密組立台に同時装着できる組立盤拡張アップグレードの数'),
    ('machines', 'extraStacksPerUpgrade', '3', '0〜2,147,483,647（スタック）', 'アップグレード1個で各マスに追加するスタック数。重ならないアイテムは常に1個'),
    ('machines', 'overclockSpeedMultiplier', '3.0', '0.000001〜1,000,000,000.0', 'オーバークロック・チップ装着時の処理速度倍率'),
    ('machines', 'overclockPowerMultiplier', '4.0', '0.0〜1,000,000,000.0', 'オーバークロック・チップ装着時の毎tickの電力倍率。総電力量固定の工程は所要時間から算出'),
    ('machines', 'machineSlotStacks', '1', '1〜2,147,483,647（スタック）', '汎用加工装置の通常の材料・製品枠の容量。組立盤と道具は専用の上限を使う'),
    ('machines', 'machineTankCapacity', '8000', '1〜2,147,483,647（mB）', '汎用加工装置の各レシピ用タンク容量'),
    ('machines', 'machineBatchLimit', '1', '1〜2,147,483,647（回）', '汎用加工装置の1工程で仕上げる最大回数。追加分には材料・出力の空き・回数分の蓄電が必要。個別の効果がある加工は1 tickあたり256回に分けて続行'),
    ('forge', 'parallelBatchLimit', '4', '1〜2,147,483,647（回）', '並列カセット装着時の鍛造炉の最大同時加工数。材料・電力・出力枠に収まる量を加工'),

    # 触媒
    ('catalyst', 'lifetimeMultiplier', '1.0', '0.1〜100.0', 'すべての触媒の寿命倍率'),
    ('catalyst', 'muonLifetimeMinutes', '20', '1〜1440（分）', 'ミュオン触媒の寿命'),
    ('catalyst', 'boseLifetimeMinutes', '30', '1〜1440（分）', 'BE凝縮触媒の寿命'),
    ('catalyst', 'timeCrystalLifetimeMinutes', '45', '1〜1440（分）', '時間結晶触媒の寿命'),
    ('catalyst', 'singularityLifetimeMinutes', '60', '1〜1440（分）', 'シンギュラリティ・コアの寿命（埋め込み時は無期限）'),
    ('catalyst', 'lowerTierSpeed', '0.5', '0.0〜1.0', '1段下の触媒を入れたときの速度倍率'),
    ('catalyst', 'lowerTierConsumption', '2.0', '1.0〜10.0', '1段下の触媒を入れたときの消費倍率'),
    ('catalyst', 'underpowerThreshold', '0.8', '0.0〜1.0', '要求電力のこの割合を下回ると不完全反応になる'),
    ('catalyst', 'underpowerConsumption', '1.5', '1.0〜10.0', '不完全反応時の触媒消費倍率'),
    ('catalyst', 'spentRecycleRatio', '0.25', '0.0〜1.0', '失活触媒から1ティア下の原料を回収できる割合（既定0.25で失活触媒4個から1個。0でリサイクルなし）'),
    ('catalyst', 'timeCrystalGrowthTicks', '9600', '20〜1,000,000（tick）', '時間結晶の育成に要る稼働tick（既定8分）'),

    # 圧縮・質量
    ('compression', 'shellRockLv3', '4', '0〜9（整数）', '縮退物質殻1個に要る岩石の圧縮ブロックLv3'),
    ('compression', 'shellMetalCores', '1', '0〜9（整数）', '縮退物質殻1個に要る金属圧縮ブロックLv2（金属の核）'),
    ('compression', 'shellNitrogenMb', '1200', '0〜8,000（mB）', '縮退物質殻1個の圧縮熱を除くのに要る液体窒素（ストレンジ物質版はこの半分。0.10.0 で液体窒素の加工電力と必要量を調整したため、旧名 shellCoolantMb から改名して既定値を1200に）。プリセットの倍率を掛けても装置のタンク1つ（8,000 mB）が上限'),
    ('compression', 'reactorPlatesPerShell', '24', '1〜64（整数）', '縮退物質殻1個から作れる炉殻ブロックの数'),
    ('compression', 'mixedBonusEnabled', 'true', 'true / false', '混成ボーナス（Lv1が3種類以上ならLv2を8個で作れる）'),
    ('compression', 'mixedBonusMinKinds', '3', '2〜9（整数）', '混成ボーナスに要る元ブロックの種類数'),
    ('compression', 'compressorSpeedMultiplier', '1.0', '0.1〜100.0', '圧縮機の処理速度倍率'),

    # 遺構
    ('ruins', 'sentinelHealth', '320', '1〜2,147,483,647', '残響の番人の基本体力。通常難易度はこの75%'),
    ('ruins', 'remnantHealth', '450', '1〜2,147,483,647', '重力の澱の基本体力。通常難易度はこの400/450倍'),
    ('ruins', 'overseerHealth', '380', '1〜2,147,483,647', 'ファウンドリの基本体力。通常難易度はこの280/380倍'),
    ('ruins', 'nineTailsHealth', '1600', '1〜2,147,483,647', '九尾（機体格納庫のボス）の基本体力（素顔の前と後の合計の元）。通常難易度はこの850/1000倍'),
    ('ruins', 'bossHealthMultiplier', '1.0', '0.000001〜1,000,000,000.0', '遺構ボス全種の基本体力に掛ける倍率。最低1 HP'),
    ('ruins', 'bossDamageMultiplier', '1.0', '0.0〜1,000,000,000.0', '遺構ボスが与える攻撃ダメージの倍率。0で攻撃ダメージなし'),
    ('ruins', 'regenDaysMultiplier', '1.0', '0.0〜10.0', '遺構の中身が再生するまでの日数倍率。0で再生なし'),
    ('ruins', 'lootCountMultiplier', '1.0', '0.1〜10.0', '1回の遠征で拾える回収物の数の倍率'),
    ('ruins', 'usesMultiplier', '1.0', '0.1〜10.0', '回収物（原本・復元品）の使用回数の倍率'),
    ('ruins', 'repairWear', '0.75', '0.1〜1.0', '修復・再復元のたびに最大使用回数に掛かる倍率'),
    ('ruins', 'maxRepairs', '3', '0〜100（整数）', '修復・再復元できる回数'),
    ('ruins', 'probeAutomationOffset', '2', '1〜4（整数）', '何ティア下の回収物を自動探査機で回収できるか（N−2ルール）'),
    ('ruins', 'probeYieldMultiplier', '0.5', '0.0〜1.0', '自動探査機の回収量（手動遠征比）'),
    ('ruins', 'wardenHealth', '1200', '1〜2,147,483,647', 'ホライズン・ウォーデンのHP'),
    ('ruins', 'wardenResetOnLeave', 'true', 'true / false', '挑戦者が全員離れたら番人が戻って全回復するか（最後の記録者以外は3分の猶予がある）'),
    ('ruins', 'awakenedWardenHealthMultiplier', '2.5', '1.0〜20.0', '覚醒したホライズン・ウォーデン（攻略後の再戦）の体力の倍率（wardenHealth に掛ける）'),
    ('ruins', 'awakenedWardenDamageMultiplier', '1.5', '1.0〜10.0', '覚醒したホライズン・ウォーデンが与えるダメージの倍率'),
    ('ruins', 'leviathanHealth', '1600', '1〜2,147,483,647', 'エルゴ球の大蛇（沈んだ炉心区画のボス）のHP'),
    ('ruins', 'archivistHealth', '2400', '1〜2,147,483,647', '最後の記録者（隠しボス）のHP'),
    ('ruins', 'awakenedGuardianHealthMultiplier', '2.5', '1.0〜20.0', '覚醒した番人（残響の番人・重力の澱・エルゴ球の大蛇の再戦）の体力の倍率'),
    ('ruins', 'awakenedGuardianDamageMultiplier', '1.5', '1.0〜10.0', '覚醒した番人が与えるダメージの倍率'),
    ('ruins', 'bossHealthPerPlayer', '0.5', '0.0〜4.0', '挑戦者が1人増えるごとに増えるボスの体力（もとの体力に対する割合）'),
    ('ruins', 'bossPacePerPlayer', '0.08', '0.0〜0.5', '挑戦者が1人増えるごとに、ボスの技の間が縮む割合（0.6倍まで）'),
    ('ruins', 'bossMaxScaledPlayers', '6', '1〜32（整数）', 'ボスの強さに数える挑戦者の上限'),
    ('ruins', 'bossLootPerPlayer', 'true', 'true / false', 'ボスの落とす物と覚醒の報酬を、挑戦者の人数ぶん出すか（経験値の合計も。経験値は部屋の挑戦者で等しく分ける）'),
    ('ruins', 'bossXpMultiplier', '1.0', '0.0〜10.0', 'ボスを倒したときの経験値の倍率'),
    ('raids', 'raidEnabled', 'true', 'true / false', '誘引ビーコンで防衛戦を始められるか。始まっている防衛戦は最後まで続く'),
    ('raids', 'raidStrengthMultiplier', '1.0', '0.1〜10.0', '防衛戦の部隊の体力と攻撃の倍率'),
    ('raids', 'raidConcurrentLimit', '64', '8〜512', '防衛戦の部隊が同時に出ていてよい数（参加者が1人のとき）。超えた分は、その波では降りてこない（指揮官は必ず来る）'),
    ('raids', 'raidConcurrentPerPlayer', '8', '0〜64', '防衛戦の参加者が1人増えるごとに、同時に出ていてよい数へ足す数'),
    ('raids', 'raidDevicePowerGrowth', '1.2', '1.0〜10.0', '防衛戦の間、ビーコンのまわりの砲台・ジャマー塔が段階の数を超えたとき、1台超えるごとに消費電力に掛ける倍率（1.0 で割増なし）'),
    ('raids', 'raidBlockBreaking', 'true', 'true / false', '防衛戦の部隊が、ビーコンの壊せる区画のブロックを壊して持ち去れるか（切っても、架橋係のホログラムの足場は置かれる）'),
    ('raids', 'raidBreakOtherModContents', 'true', 'true / false', '襲撃部隊が、ほかの MOD の中身を持つブロック（機械・容器）も壊して持ち去れるか'),
    ('ruins', 'bossHardMode', 'false', 'true / false', 'ボスのハードモード（0.4.1 までの体力とダメージを基準にした高難度。新しい技はそのまま使い、大蛇の光線などは通常より強い）'),
    ('ruins', 'bossCombatLog', 'false', 'true / false', 'ボス戦で受けた・与えたダメージを logs/singulo-combat.log に記録するか（調整用）'),

    # 残響の欠片
    ('echo', 'templateUses', '16', '1〜1000（整数）', '型の残響の欠片が割れるまでの回数'),
    ('echo', 'sculkPerShard', '16', '1〜64（整数）', '残響の欠片1個の複製に要るスカルク'),

    # 危険・世界への影響
    ('hazards', 'blackHolePullRadius', '24', '0〜64（ブロック）', '引力帯の半径。0で引力なし'),
    ('hazards', 'blackHolePullStrength', '0.04', '0.0〜1.0', 'リングの外での弱い引力の最大加速度（ブロック/tick²）'),
    ('hazards', 'blackHoleInnerPullStrength', '0.25', '0.0〜2.0', 'リングの内側での強い引力の加速度（ブロック/tick²、中心に近いほど強い）'),
    ('hazards', 'eventHorizonKill', 'true', 'true / false', '事象の地平線に触れたものを必ず消す（どんな体力・耐性・無敵も無視）'),
    ('hazards', 'tidalDamageRadius', '4', '0〜16（ブロック）', '潮汐ダメージ帯の半径。0で無効'),
    ('hazards', 'evaporationBurstDamagesWorld', 'false', 'true / false', '炉心の蒸発バーストが外殻の外を壊すか'),
    ('hazards', 'strangeletEnabled', 'true', 'true / false', 'ストレンジレットの発生'),
    ('hazards', 'strangeletMaxBlocks', '512', '0〜4096', 'ストレンジレットが変換する最大ブロック数'),
    ('hazards', 'strangeletMaxRadius', '8', '0〜32（ブロック）', 'ストレンジレットが広がる最大半径'),
    ('hazards', 'hydrogenLeakExplosion', 'true', 'true / false', '水素の容器が壊れたときの小爆発'),
    ('hazards', 'timeDilationEnabled', 'true', 'true / false', '重力時間膨張ゾーン（処理×0.8、触媒劣化×0.5）'),
    ('hazards', 'tiplerSpeedMultiplier', '2.0', '1.0〜10.0', 'Tシリンダーの加速倍率'),
    ('hazards', 'tiplerRadius', '16', '1〜32（ブロック）', 'Tシリンダーが時間を加速する半径'),
    ('hazards', 'shieldRadius', '32', '4〜64（ブロック）', 'イベントホライズン・シールドの半径（電力は半径の二乗に比例）'),

    # 創世炉
    ('genesis', 'genesisSeedEnergy', '1500000000000', '1〜（FE）', '創世炉の種火に注ぐ電力'),
    ('genesis', 'genesisMaxInput', '1000000000', '1〜（FE/t）', '創世炉が1 tick に受け取る電力の上限'),
    ('genesis', 'genesisUpkeep', '100000000', '0〜（FE/t）', '安定化のあいだ、進むのに要る維持の電力'),
    ('genesis', 'genesisBaseCost', '1000000000', '1〜（FE）', '質量生成で、質量1あたりの電力（これに 10^希少度 を掛ける）'),
    ('genesis', 'genesisEndingScreen', 'true', 'true / false', '宇宙が生まれたとき、エピローグの画面を出すか'),

    # 降着ジェット鍛造炉
    ('forge', 'jetForgeIgnitionEnergy', '25000000000', '1〜（FE）', '降着ジェット鍛造炉の点火に注ぐ電力（点火の時間は ignitionWindowSeconds。Pリアクターと同じ）'),
    ('forge', 'jetForgeMaxInput', '1000000000', '1〜（FE/t）', '降着ジェット鍛造炉が1 tick に受け取る電力の上限（運転に要る電力はレシピで決まる。既定のコラプサー・インゴットは照射中 250 MFE/t）'),

    # 道具
    ('gear', 'gauntletRange', '12', '4〜32（ブロック）', '慣性制御ガントレットの射程'),
    ('gear', 'manipulatorRange', '24', '8〜64（ブロック）', 'グラビトン・マニピュレーターの射程'),

    # 負荷
    ('performance', 'pullCheckIntervalTicks', '5', '1〜100（tick）', '引力判定の間隔'),
    ('performance', 'maxAnchorChunkRadius', '5', '0〜16（チャンク）', 'ワールドライン・アンカーの最大半径'),
    ('performance', 'maxAnchorsPerPlayer', '8', '0〜1000', '1人が同時に動かせるワールドライン・アンカー（小・上位の合計）の数。0で無制限。上限を超えたアンカーは置けるが動かない（先に動き出したものが優先）。この版より前に置いたアンカーは、置き直すまで数えない'),

    # 共有
    ('sharing', 'shareWithTeam', 'true', 'true / false', '持ち主と同じバニラのチーム（/team）の人も、アンドロイド・ドローン・作業指令台を使える（許可証で人を絞っていても、チームの人は登録しなくてよい）。ドローン発着ポートは持ち主とチームの人だけ'),
]

CLIENT = [
    ('render', 'gravitationalLensing', 'true', 'true / false', '重力レンズの歪み表示'),
    ('render', 'lensingWithShaderPacks', 'true', 'true / false', 'Iris系シェーダーパック使用時に専用の歪み処理を使うか（falseならフォールバック表示）'),
    ('render', 'dopplerBeaming', 'true', 'true / false', '降着円盤のドップラー・ビーミング'),
    ('render', 'lensingQuality', '"high"', '"low" / "medium" / "high"', '歪み処理の解像度'),
    ('render', 'formationEffects', 'true', 'true / false', 'マルチブロック形成時の光の演出'),
    ('render', 'flashIntensity', '1.0', '0.0〜1.0', 'ボスの出現と最期・創世炉の誕生・降着ジェット鍛造炉・Pリアクターなどの、視界を白く染める閃光の強さ（すべてに掛かる。0で閃光を描かない。攻撃の予告の光はそのまま）'),
    ('render', 'screenShake', '1.0', '0.0〜1.0', '画面の揺れの強さ（すべての揺れに掛かる。0で揺れなし）'),
    ('render', 'jetForgeFlash', '1.0', '0.0〜1.0', '降着ジェット鍛造炉の仕上げの閃光で、画面を白く光らせる強さ（0で画面の閃光なし。光の柱などの描画はそのまま）'),
    ('render', 'jetForgeShake', '1.0', '0.0〜1.0', '降着ジェット鍛造炉の照射と仕上げで、近くにいるときに画面を揺らす強さ（0で揺れなし）'),
    ('render', 'androidWorkIcons', 'true', 'true / false', '作業中のアンドロイドの頭の上に、今していること（取りに行く・作る・採掘 など）のアイコンを出す（測量メガネを掛けているときだけ見える）'),
    ('gui', 'workOrderSort', '"default"', '"default" / "name" / "count" / "mod" / "craftable"',
     'アンドロイド作業指令台の注文タブの並び（default: 指令台の並びのまま / name: 名前順 / count: 在庫の多い順 / mod: mod ごと / craftable: 作れる物を先に）。画面のボタンでも変えられる'),
    ('gui', 'workOrderSortReversed', 'false', 'true / false', '注文タブの並びを逆にする（画面のボタンでも変えられる）'),
    ('gui', 'workOrderJeiSync', 'false', 'true / false', '注文タブの検索欄を JEI の検索欄と連携する（JEI を入れているときだけ。画面のボタンでも変えられる）'),
    ('gui', 'workOrderRows', '5', '3〜10（整数）', 'アンドロイド作業指令台の注文タブの物の一覧の行数。6行以上にすると、注文タブではプレイヤーのインベントリを隠してその場所も使う（画面の下の段のボタンでも変えられる）'),
    ('gui', 'programCompletion', 'true', 'true / false', 'プログラムカードを書く画面で、打っている語の候補（関数・変数・場所の名前・物の ID）を出す（画面の「候補」のボタンでも変えられる）'),
    ('gui', 'programHints', 'true', 'true / false', 'プログラムカードを書く画面で、呼んでいる関数の引数と説明を出す（画面の「ヒント」のボタンでも変えられる）'),
    ('gui', 'selectorRows', '3', '2〜8（整数）', '装置の「作るもの」を選ぶ板の行数。板はインベントリの見出しの上から上へ伸び、画面に収まる行数までになる（板の右上のボタンでも変えられる）'),
    ('notice', 'arsenalNotice', 'true', 'true / false',
     '初めてワールドに入ったとき、公式アドオン Singulo Arsenal の公開をチャットで1回だけ知らせる（知らせると false になる。'
     'true に戻すともう一度知らせる。Singulo Arsenal を入れていれば知らせない）'),
]

DATAPACK = [
    ('data/singulo/recipes/*.json', 'すべてのレシピ', '個数・製作場所・時間・電力を差し替え・追加・削除'),
    ('data/singulo/mass_values/*.json', '質量値', 'アイテム単位・タグ単位で質量値を変更。金属扱いにするタグも指定'),
    ('data/singulo/mass_synthesis/*.json', '創世炉の質量生成', '作れる物（アイテム単位・タグ単位）と、その質量・希少度（0〜4）'),
    ('data/singulo/thermal/*.json', '熱電発電機の温度', '高温源・低温源のブロック温度と維持できる温度差'),
    ('data/singulo/tags/items/star_core.json', 'ネザースターの代替', '#singulo:star_core に入れたアイテムをネザースターの代わりに使える'),
    ('data/singulo/tags/items/metal_core.json', '金属の核に使える素材', '金属圧縮ブロックに入れられる金属ブロック'),
    ('data/singulo/tags/entity_types/gravity_immune.json', '重力耐性', '浮遊・圧壊が効かないモブ'),
    ('data/singulo/loot_tables/ruins/*.json', '遺構の中身', '回収物の種類と個数'),
]
