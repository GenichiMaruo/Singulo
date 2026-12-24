"""Field Notes additions. Keep facility and encounter names out of hints."""

PAGES = [
    ('bearings', '針の先に何も見えないとき',
     '探索コンパスの距離は水平距離です。近くで針が反転したら、足元の斜面や地中に続く立坑を探しましょう。地下の遺構では入口の真上を指すことがあります。\n'
     '探索先が増えないときは、コンパスの説明で次の調整に必要な遺構を確認します。仲間が開けた遺構保管庫も、自分で一度開けてから調整してください。\n'
     '保管庫が封印されていたら戦闘の準備を。床の核に近づくか、操作盤のある部屋なら空の手で右クリックして、番人を倒します。\n'
     '自然に生成された保管庫は空にして閉じると補充待ちになります。期間は設定で変わり、補充が無効な場合もあります。置き直すと補充されません。補充で再び封印されたら番人を倒しましょう。\n'
     '隕石コンパスを右クリックすると未採掘の隕石の核を探します。核のない旧版のクレーターは対象外です。誰かが核を掘ると針が回るので、もう一度右クリックして次を探します。',
     'Nothing at the end of the needle?',
     'The Explorer’s Compass shows horizontal distance. If the needle swings back as you pass, check the hillside and look for a shaft. You may be directly above an underground entrance.\n'
     'To unlock another destination, check the compass tooltip for the facility needed to tune it. Open its Ruin Cache yourself before tuning, even if a teammate already opened it.\n'
     'A sealed cache means a fight. Approach the core in the floor or, in a room with a console, right-click it with an empty hand. Defeat the guardian to lift the seal.\n'
     'Empty a natural cache and close it to start the refill timer. Settings can change the delay or disable refills. A moved cache never refills. If a refill seals the cache again, defeat the guardian again.\n'
     'Right-click the Meteor Compass to find an unmined Meteorite Core. It skips old craters without cores. When anyone mines the target, the needle spins. Right-click again for another bearing.'),

    ('overwrite', '旧ワールドで地形を変える前に',
     'まずワールドをバックアップし、赤字の座標の範囲から建物や収納、貴重品を退避します。地形と建物は上書きされ、取り消せません。遠くの未探索地へ探しに行く方法もあります。\n'
     '旧版の施設が残っている場所には施設再構築装置を使います。施設が生成されなかった場所は施設転写機で探せます。転写機はスポーン保護やシールドで操作を拒まれる場所には使えません。再構築では保護に頼らず、範囲を自分で確認してください。\n'
     'どちらも全範囲をワールド境界内に収め、全チャンクを読み込み、ほかのプレイヤーに外へ出てもらいます。初期設定ではワールド所有者か管理者が使えます。マルチプレイとLAN公開中は facilityReconstruction.multiplayerAccess に従います。\n'
     'サバイバルでは成功時に道具を1個消費します。範囲の確認だけなら消費しません。書き換えが途中で失敗してもその場所は使用済みになるため、バックアップから復元してください。',
     'Before changing an old world',
     'Back up the world first. Move buildings, storage and valuables out of the bounds shown in red. Overwriting terrain and builds is irreversible. You can also explore fresh terrain farther away.\n'
     'Use a Facility Reconstructor for an existing old facility. A Facility Imprinter finds sites where a facility never generated. The Imprinter checks spawn and shield restrictions. Check the entire area yourself before reconstruction, even on protected land.\n'
     'Keep the whole area inside the world border, load all its chunks and ask other players to leave it. By default the world owner or an admin can proceed. Multiplayer and LAN worlds use facilityReconstruction.multiplayerAccess.\n'
     'In Survival, a preview costs nothing and success consumes one tool. A partial failure still uses up the site. Restore your backup if that happens.'),

    ('reconstruct', '攻略した施設を建て直す',
     '施設再構築装置は作業台の中央にクリスタルメモリ、四隅に精密アクチュエーター、上下に銅ブロック、左右にダイヤモンドを置いて作ります。サーバー設定で製作を無効にしても、手元の装置は使えます。\n'
     '対象は起動ブロックと元の遺構保管庫が残る旧版の施設です。番人を倒して封印を解き、戦闘と警報が終わるのを待ちます。クリエイティブでは封印を保ったまま建て直せます。\n'
     'バックアップ後、番人の封印核か封印コンソールを装置で右クリックします。赤字の範囲を確認し、実行する場合だけ30秒以内に同じ装置で同じブロックをスニーク＋右クリックします。\n'
     '建て直せるのは一度だけです。元の遺構保管庫の中身と補充履歴を引き継ぎます。自分で置いた収納の中身は先に運び出してください。',
     'Rebuilding a cleared facility',
     'Craft a Facility Reconstructor with Crystal Memory in the middle, Precision Actuators in the four corners, copper blocks above and below, and diamonds on the left and right. Disabling the recipe leaves existing tools usable.\n'
     'An old facility must still have its activation block and original Ruin Cache. Defeat the guardian to unseal the cache and wait for combat and alarms to end. Creative players can rebuild with the seal intact.\n'
     'After backing up, right-click the Guardian Seal Core or Seal Console with the tool. Check the bounds in red. To proceed, sneak and right-click the same block with the same tool within 30 seconds.\n'
     'Each site can be rebuilt once. The original Ruin Cache keeps its contents and refill history. Move everything out of your own storage beforehand.'),
]

_IMPRINTERS = [f'facility_imprinter_{tier}' for tier in range(2, 6)]

TOPIC_ICONS = {
    'ruins.bearings': 'meteor_compass',
    'ruins.overwrite': 'facility_imprinter_2',
    'ruins.reconstruct': 'facility_reconstructor',
}
SEARCH_ITEMS = {
    'ruins.bearings': ['explorer_compass', 'meteorite_core', 'ruin_cache'],
    'ruins.overwrite': ['facility_reconstructor', *_IMPRINTERS],
    'ruins.reconstruct': ['guardian_core', 'seal_console', 'ruin_cache', 'precision_actuator', 'crystal_memory'],
}
PAGE_DISCOVERIES = {
    'ruins.bearings': ['compass', 'ruin_observation', 'item/explorer_compass', 'item/meteor_compass'],
    'ruins.overwrite': ['ruin_research', 'item/facility_reconstructor', *[f'item/{tool}' for tool in _IMPRINTERS]],
    'ruins.reconstruct': ['ruin_research', 'item/facility_reconstructor', 'item/precision_actuator'],
}
