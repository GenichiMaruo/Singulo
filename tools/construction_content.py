"""0.28.0 アンドロイドによるマルチブロック建設と建築の再現。"""

IDS = {
    '建設ステーション': ('construction_station', 'Construction Station', 'machine'),
    '建設設計図': ('construction_blueprint', 'Construction Blueprint', 'tool'),
    '仮設ホログラム足場': ('construction_scaffold', 'Temporary Hologram Scaffold', 'part_glass'),
    '建築スキャナー': ('construction_scanner', 'Construction Scanner', 'machine'),
}


def recipes(R, shaped):
    # 投影機の下に昇降路。その左右に演算部、鋼板とフレームで台座を組む。
    R('建設ステーション', 3, '作業台', {'ホロ投影機': 1, '量子演算モジュール': 2, '重力リフト': 1, '鋼板': 2, '基礎フレーム': 1},
      cat='machine', note='設計図で位置を確認し、護衛を選んで建設開始。部材は内部か隣の倉庫から使う')
    shaped['建設ステーション'] = ((' H ', 'QGQ', 'SFS'), {'H': 'ホロ投影機', 'Q': '量子演算モジュール', 'G': '重力リフト',
                                                 'S': '鋼板', 'F': '基礎フレーム'})
    # 記録媒体の上に量子もつれ素子、表面に保護ガラス。
    R('建設設計図', 3, '作業台', {'ガラス': 1, '量子もつれ素子': 1, '白紙データカード': 1}, cat='tool',
      note='建設する装置を選ぶか、建物の対角を指定して形を記録する')
    shaped['建設設計図'] = (('G', 'E', 'B'), {'G': 'ガラス', 'E': '量子もつれ素子', 'B': '白紙データカード'})
    # ガラスで挟んだ光学部から演算部へ。左右の信号線を、鋼板とフレームの台座に載せる。
    R('建築スキャナー', 3, '作業台', {'ガラス': 2, '光格子基板': 1, 'レッドストーン': 2, '量子演算モジュール': 1,
                                  '鋼板': 2, '基礎フレーム': 1}, cat='machine', note='建物の形と向きを読み取り、建設設計図に記録する')
    shaped['建築スキャナー'] = (('GLG', 'RQR', 'SFS'), {'G': 'ガラス', 'L': '光格子基板', 'R': 'レッドストーン',
                                                  'Q': '量子演算モジュール', 'S': '鋼板', 'F': '基礎フレーム'})


UI = {
    'tooltip.singulo.construction.restore_hint': (
        '空中で右クリックすると以前の建築の記録に戻す',
        'Right-click in the air to restore the previous build.'),
    'item.singulo.empty_construction_blueprint': (
        '空の設計図',
        'Blank Blueprint'),
    'gui.singulo.construction_scanner.design_title': ('機械の設計図', 'Machine Blueprint'),
    'gui.singulo.construction_scanner.pick_controller': ('コントローラーを選択', 'Pick a controller'),
    'gui.singulo.construction_scanner.pick_hint': (
        '所持品で金色の枠が付いたコントローラーをクリックすると、機械を設計できます。設計時にコントローラーや部材は消費しません。',
        'Click a controller with a gold outline in your inventory to design a machine. Creating a plan uses no controllers or materials.'),
    'gui.singulo.construction_scanner.write': ('設計図を作成', 'Create plan'),
    'gui.singulo.construction_scanner.write_hint': (
        '選んだ設計図に機械の種類とサイズを設定します。以前の建築の記録と選択範囲は残ります。',
        'Set the machine and its size on the selected blueprint. Your saved build and selected area stay intact.'),
    'gui.singulo.construction_scanner.back': ('戻る', 'Back'),
    'gui.singulo.construction_scanner.fixed': ('固定サイズ', 'Fixed size'),
    'gui.singulo.construction_scanner.height': ('高さ %s', 'Height %s'),
    'gui.singulo.construction_scanner.side': ('一辺 %s', 'Side %s'),
    'gui.singulo.construction_scanner.size_hint': (
        '−と＋で1マスずつ変更します。両端の矢印で最小・最大に切り替えます。',
        'Use − and + to adjust by one block. The arrows at the ends jump to the minimum and maximum.'),
    'gui.singulo.construction_scanner.dimensions': (
        '外寸 · 幅 × 高さ × 奥行き',
        'Overall size · Width × Height × Depth'),
    'gui.singulo.construction_scanner.materials': ('必要な部材 %s個', 'Materials × %s'),
    'gui.singulo.construction_scanner.controller_layer': (
        '金色のマスがコントローラーです。層の番号をクリックすると、その層に戻ります。',
        'The gold square marks the controller. Click the layer number to return to its layer.'),
    'gui.singulo.construction_scanner.area': (
        '選択範囲',
        'Selection'),
    'gui.singulo.construction_scanner.compare_hint': (
        '選択範囲と前の記録を切り替えて比較します。どちらを表示しても選択範囲を読み取ります。',
        'Switch between the selection and the previous build to compare them. Scanning always uses the selection.'),
    'gui.singulo.construction_scanner.follow_hint': (
        '読み込み中に層の番号をクリックすると、スキャン中の層を自動で表示します。',
        'Click the layer number during a scan to follow the current layer automatically.'),
    'gui.singulo.construction_scanner.start': ('スキャン開始', 'Start scan'),
    'gui.singulo.construction_scanner.cancel': ('中断', 'Stop'),
    'gui.singulo.construction_scanner.ready': ('読取可能', 'Ready'),
    'gui.singulo.construction_scanner.position': ('設置位置を確認', 'Check position'),
    'gui.singulo.construction_scanner.manual_hint': ('設計図には記録されます。再建時はこのマスを手作業で仕上げてください。', 'Saved on the blueprint. Finish this cell by hand when rebuilding.'),
    'gui.singulo.construction_scanner.running': ('スキャン中', 'Scanning'),
    'gui.singulo.construction_scanner.busy': ('他の人が使用中', 'In use'),
    'gui.singulo.construction_scanner.empty': ('設計図なし', 'No blueprint'),
    'gui.singulo.construction_scanner.select': ('範囲を選択', 'Select area'),
    'gui.singulo.construction_scanner.saved': ('記録済み', 'Saved'),
    'gui.singulo.construction_scanner.offhand': ('オフハンド', 'Offhand'),
    'gui.singulo.construction_scanner.layer': ('第%s層 / %s', 'Layer %s/%s'),
    'gui.singulo.construction_scanner.blocks': ('%sブロック', '%s blocks'),
    'gui.singulo.construction_scanner.card_hint': (
        '所持品の設計図をクリックするか、左右の矢印で切り替えます。',
        'Click a blueprint in your inventory or use the left and right arrows to switch.'),
    'gui.singulo.construction_scanner.layer_hint': (
        '上下の矢印かスクロールで層を切り替えます。プレビューの上が北です。',
        'Use the up and down arrows or scroll to change layers. North is at the top of the preview.'),
    'gui.singulo.construction_scanner.start_hint': (
        '読み取りを終えた層ごとに、空気を含めて1マス10 FEを消費します。成功すると、選んだ設計図の前の記録を上書きします。',
        'Each completed layer costs 10 FE per cell, including air. A successful scan replaces the previous build on this blueprint.'),
    'gui.singulo.construction_scanner.cancel_hint': (
        '読み込みを中断し、選択範囲と前の記録を残します。',
        'Stop scanning and keep both the selection and the previous build.'),
    'gui.singulo.construction_scanner.running_hint': (
        '画面を閉じても、スキャナーから8マス以内にいて設計図を同じスロットに置いておけば読み込みは続きます。設計図で直接始めた場合は、手に持ったままにしてください。',
        'You can close this screen. Stay within 8 blocks of the scanner and leave the blueprint in the same slot. If you started by right-clicking with the blueprint, keep holding it.'),
    'gui.singulo.construction.edit': ('設計図を編集', 'Edit blueprint'),
    'gui.singulo.construction.edit_hint': ('着工前に設計図を入れると編集できます', 'Insert a blueprint before starting to edit it.'),
    'gui.singulo.construction.name': ('設計図の名前', 'Blueprint name'),
    'gui.singulo.construction.rename': ('改名', 'Rename'),
    'gui.singulo.construction.rename_hint': ('空欄で元の名前に戻します', 'Leave the name blank to restore the default.'),
    'gui.singulo.construction.copy': ('複製', 'Copy'),
    'gui.singulo.construction.copy_hint': ('所持品の空の設計図1枚に名前と図面を写します', 'Copy the name and design onto one blank blueprint in your inventory.'),
    'gui.singulo.construction.no_blank': ('所持品に空の設計図が必要です', 'You need a blank blueprint in your inventory.'),
    'gui.singulo.construction.copied': ('設計図を複製しました', 'Blueprint copied.'),
    'gui.singulo.construction.rotate': ('回転', 'Rotate'),
    'gui.singulo.construction.mirror': ('左右反転', 'Mirror'),
    'gui.singulo.construction.mirror_fixed': ('この機械の形は左右反転できません', 'This machine layout cannot be mirrored.'),
    'gui.singulo.construction.transform_hint': ('上から見て時計回りに90度回転します。向きを変えると整地・掘削・作業モードをリセットします', 'Rotate 90 degrees clockwise from above. Changing the layout resets the work mode and clearing options.'),
    'gui.singulo.construction.mirror_hint': ('左右を反転し、作業モードと整地・掘削の指定をリセットします', 'Mirror left to right and reset the work mode and clearing options.'),
    'gui.singulo.construction.report': ('資材・進捗・作業モード', 'Materials and jobs'),
    'gui.singulo.construction.build': ('建設', 'Build'),
    'gui.singulo.construction.repair': ('修復', 'Repair'),
    'gui.singulo.construction.salvage': ('解体', 'Dismantle'),
    'gui.singulo.construction.build_hint': ('通常の建設に切り替えます。必要に応じて整地・掘削を選べます', 'Build the design. You can also choose to clear or excavate the site.'),
    'gui.singulo.construction.repair_hint': ('設計図と照合し、空いている場所だけに不足した部材を取り付けます。既存のブロックは残ります', 'Fill missing parts in empty spaces only. Existing blocks stay in place.'),
    'gui.singulo.construction.salvage_hint': ('解体開始で、選択時に設計図と一致した回収可能な部材だけを上から外します。収納や機械は保護されます。撤去済みの部材は元に戻りません。', 'Start dismantling to recover eligible matching parts from the top down. Storage and active machines stay in place. Removed blocks cannot be restored by cancelling.'),
    'gui.singulo.construction.start_repair': ('修復開始', 'Repair'),
    'gui.singulo.construction.start_salvage': ('解体開始', 'Dismantle'),
    'gui.singulo.construction.required': ('必要', 'Total'),
    'gui.singulo.construction.available': ('所持', 'Stock'),
    'gui.singulo.construction.shortage': ('不足', 'Short'),
    'gui.singulo.construction.installed': ('設置済み', 'Placed'),
    'gui.singulo.construction.eta': ('残り約 %s', 'ETA %s'),
    'gui.singulo.construction.task_pickup': ('資材受け取り中', 'Collecting materials'),
    'gui.singulo.construction.task_place': ('設置中', 'Placing blocks'),
    'gui.singulo.construction.task_return': ('帰還中', 'Returning'),
    'gui.singulo.construction.task_wait': ('待機中', 'Waiting'),
    'gui.singulo.construction.task_rise': ('足場移動中', 'Changing floors'),
    'gui.singulo.construction.task_clear': ('撤去中', 'Removing blocks'),
    'gui.singulo.construction.start': ('建設開始', 'Start'),
    'gui.singulo.construction.pause': ('一時停止', 'Pause'),
    'gui.singulo.construction.resume': ('再開', 'Resume'),
    'gui.singulo.construction.cancel': ('中止', 'Cancel'),
    'gui.singulo.construction.ready': ('位置を確認', 'Check preview'),
    'gui.singulo.construction.clear': ('整地', 'Clear'),
    'gui.singulo.construction.clear_on': ('整地あり', 'Clear✓'),
    'gui.singulo.construction.clear_hint': ('整地は建物内の地形や既存の建材を上から壊し、本体の資材欄に回収します。',
                                            'Clear breaks terrain and existing building blocks from the top down inside the build area. Materials go into the station.'),
    'gui.singulo.construction.excavate': ('掘削', 'Dig'),
    'gui.singulo.construction.excavate_active': (
        '掘削は外周1マス、上2マス、右隣の昇降路も対象です。入口が塞がっていれば手前の高さ2マスも開けます。再クリックで解除します。',
        'Dig includes a one-block perimeter, two layers above the roof and the shaft on the right. A sealed shaft may need a two-block-high opening in front. Click again to cancel.'),
    'gui.singulo.construction.excavate_hint': (
        '「掘削」を押し、黄色の枠を確認してから「建設開始」を押します。入口が開いている場合は「整地」をShift＋クリックすると掘削に切り替わります。',
        'Click Dig, check the yellow outline, then click Start. If the entrance is open, Shift-click Clear to select Dig.'),
    'gui.singulo.construction.excavate_on': ('掘削あり', 'Dig✓'),
    'gui.singulo.construction.excavating': ('掘削中', 'Digging'),
    'gui.singulo.construction.clear_count': ('撤去予定 %s · 対象外 %s', 'To remove %s · Excluded %s'),
    'gui.singulo.construction.reclaim_hint': (
        '設計図用の通常の構造材も回収します。冷却塔コントローラーは空で初期設定のまま、稼働していない場合だけ回収します。',
        'Standard structural parts used in blueprints are also recovered. A Cooling Tower Controller must be empty, idle and at its default settings.'),
    'gui.singulo.construction.excluded_at': (
        '対象外の例　%s（%s, %s, %s）',
        'Example of an excluded block · %s (%s, %s, %s)'),
    'gui.singulo.construction.clearing': ('整地中', 'Clearing'),
    'gui.singulo.construction.full': ('回収先が満杯', 'Material slots full'),
    'gui.singulo.construction.left': ('建設位置を左に1マス移動', 'Move the build site one block left'),
    'gui.singulo.construction.right': ('建設位置を右に1マス移動', 'Move the build site one block right'),
    'gui.singulo.construction.shift_hint': ('着工前に、ステーションの正面から見て左右に移動できます。本体の端がステーションに並ぶと止まります。',
                                           'Before starting, adjust the site as you face the station. Movement stops when the edge of the structure lines up with the station.'),
    'gui.singulo.construction.paused': ('一時停止中', 'Paused'),
    'gui.singulo.construction.auto': ('自動', 'Auto'),
    'gui.singulo.construction.select': ('選択', 'Select'),
    'gui.singulo.construction.auto_hint': ('16ブロック以内で作業を許可した自分の護衛から、手の空いた最大3体を呼びます。',
                                          'Calls up to three of your idle guards within 16 blocks. Enable work on the guards.'),
    'gui.singulo.construction.select_hint': ('名前を押して最大3体を選びます。もう一度押すと外せます。交代は一時停止中にできます。',
                                            'Click up to three names. Click again to deselect. Pause to change the crew.'),
    'gui.singulo.construction.parts': ('資材は下の枠か隣の倉庫へ', 'Parts here or in adjacent storage'),
    'gui.singulo.construction.parts_hint': ('下の枠から先に使い、足りない分は隣の倉庫から直接受け取ります。',
                                            'Guards use these slots first, then take parts directly from adjacent storage.'),
    'gui.singulo.construction.pause_hint': ('護衛が受取口で資材を返します。返却先が満杯なら、空きができるまで待ちます。',
                                            'Guards return materials at the pickup point. If storage is full, they wait for space.'),
    'gui.singulo.construction.cancel_hint': ('中止や担当解除の際は、資材を元の収納、次にステーションに戻します。残りは保管し、所有者の持ち物に空きができ次第、自動で返します。',
                                             'Canceling a build or unassigning a guard returns materials to their original storage first, then to the station. Any remainder is held for the owner and returned automatically when they have inventory space.'),
    'gui.singulo.construction.missing': ('資材不足', 'Missing parts'),
    'gui.singulo.construction.waiting': ('作業員待ち', 'Waiting for workers'),
    'gui.singulo.construction.building': ('建設中', 'Building'),
    'gui.singulo.construction.blocked': ('障害物・足場不足', 'Path or scaffold blocked'),
    'gui.singulo.construction.needs_clear': ('整地が必要', 'Clear site first'),
    'gui.singulo.construction.needs_dig': ('掘削が必要', 'Dig first'),
    'gui.singulo.construction.power': ('電力不足', 'Low power'),
    'gui.singulo.construction.unloaded': ('チャンク待ち', 'Waiting for chunks'),
    'gui.singulo.construction.idle': ('設計図を挿入', 'Insert blueprint'),
    'gui.singulo.construction.finished': ('完成', 'Complete'),
    'gui.singulo.construction.manual': ('手動設置待ち', 'Finish by hand'),
    'gui.singulo.construction.workers': ('作業員', 'Workers'),
    'gui.singulo.construction.returning': ('退避中', 'Leaving site'),
    'gui.singulo.construction.protected': ('設置不可', 'Cannot place'),
    'gui.singulo.construction.supply': ('空輸済み', 'Airlifted'),
    'tooltip.singulo.construction.hint': (
        '建設ステーションに入れると建設予定地を投影する',
        'Insert into a Construction Station to preview the site.'),
    'tooltip.singulo.construction.controller_hint': (
        '設計図を持ってコントローラーを右クリックするか、建築スキャナーの画面で所持品のコントローラーを選ぶ',
        'Right-click a controller with the blueprint or select a controller from your inventory on the Construction Scanner screen.'),
    'message.singulo.construction.designed': ('%sの設計図を作成しました。', 'Created a blueprint for %s.'),
    'tooltip.singulo.construction.recorded': ('記録した建築 %s×%s×%s', 'Saved build %s×%s×%s'),
    'tooltip.singulo.construction.record_info': ('%sブロック · 回転 %s°', '%s blocks · Rotation %s°'),
    'tooltip.singulo.construction.record_hint': (
        '対角の2点をスニーク右クリックして選び、建築スキャナーで記録（各辺32マスまで）',
        'Sneak-right-click opposite corners, then use a Construction Scanner to save the build. Up to 32 blocks per side.'),
    'tooltip.singulo.construction.endpoint_hint': (
        'メインハンドを空にし、オフハンドの設計図でスニーク右クリックすると、スキャナーやステーションも角に指定できます。',
        'With your main hand empty, sneak-right-click with the blueprint in your offhand to mark a scanner or station as a corner.'),
    'tooltip.singulo.construction.scan_hint': (
        '選択済み。スキャナーを右クリックで記録、メインハンドの設計図でスニーク右クリックで確認。別のブロックをスニーク右クリックで2点目を変更、スニークして空中で使うと解除',
        'Area selected. Right-click the scanner to scan. Sneak-right-click with the blueprint in your main hand to preview. Sneak-right-click another block to move the second corner or sneak-use in the air to cancel.'),
    'tooltip.singulo.construction.select_hint': ('対角のブロックをスニーク右クリック。スニークして空中で使うと選択を解除',
                                               'Sneak-right-click the opposite corner. Sneak-use in the air to cancel the selection.'),
    'tooltip.singulo.construction.rotate_hint': (
        'スニークして空中で使うと90°回転',
        'Sneak-use in the air to rotate 90°.'),
    'message.singulo.construction.busy': (
        '別の建築を読み込んでいます。',
        'The scanner is busy with another build.'),
    'message.singulo.construction.interrupted': (
        '読み込みを中断しました。範囲と前の記録は残っています。同じ設計図で再試行できます。',
        'Scan interrupted. Your selection and previous build are safe. Try again with the same blueprint.'),
    'message.singulo.construction.scanner_hint': (
        '建設設計図で対角の2点をスニーク右クリックして選び、その設計図で建築スキャナーを右クリックしてください。',
        'Sneak-right-click opposite corners with a Construction Blueprint. Then right-click this scanner with the same blueprint.'),
    'message.singulo.construction.scanning': (
        '読み込み中。8マス以内で設計図は同じ枠に。直接右クリックした場合は持ち続けてください。',
        'Scanning. Stay within 8 blocks. Keep the same slot and hold the blueprint for direct scans.'),
    'message.singulo.construction.selected': (
        '範囲を選択しました（%s×%s×%s）。範囲の外側2マス以内に置いた建築スキャナーを右クリックしてください。',
        'Area selected (%s×%s×%s). Right-click a Construction Scanner within 2 blocks outside the area.'),
    'message.singulo.construction.scan_power': (
        'スキャンに必要な電力 %s FE · 蓄電量 %s FE',
        'Scan cost %s FE · Stored %s FE'),
    'message.singulo.construction.scanner_position': (
        'スキャナーは選択範囲の外側、最寄りのブロックから2マス以内に設置してください。',
        'Place the scanner outside the selected area, within 2 blocks of the nearest block in it.'),
    'message.singulo.construction.data_limit': ('設計図のデータ容量を超えました。範囲を分けて読み取ってください。', 'Blueprint data limit reached. Scan a smaller section.'),
    'message.singulo.construction.locked': ('この建設ステーションは持ち主だけが使えます。', 'Only the owner can use this Construction Station.'),
    'message.singulo.construction.corner': ('1点目は（%s, %s, %s）です。対角のブロックをスニーク右クリックしてください。',
                                          'First corner set at (%s, %s, %s). Sneak-right-click the opposite corner.'),
    'message.singulo.construction.cancel_corner': ('範囲の選択を解除しました。', 'Selection canceled.'),
    'message.singulo.construction.dimension': ('同じディメンション内で対角を指定してください。', 'Select both corners in the same dimension.'),
    'message.singulo.construction.large': ('幅・高さ・奥行きはそれぞれ%sブロック以内にしてください。',
                                         'Limit the width, height and depth to %s blocks each.'),
    'message.singulo.construction.empty': ('範囲内に記録するブロックがありません。', 'There are no blocks to save in this area.'),
    'message.singulo.construction.unloaded': ('（%s, %s, %s）が読み込まれていません。近づいてからもう一度指定してください。',
                                            'The chunk at (%s, %s, %s) is not loaded. Move closer and try again.'),
    'message.singulo.construction.unsupported': ('%s（%s, %s, %s）は記録できません。', 'Cannot save %s at (%s, %s, %s).'),
    'message.singulo.construction.captured': ('幅%s×高さ%s×奥行き%sの建築を記録しました（%sブロック）。',
                                            'Saved a build %s wide, %s high and %s deep (%s blocks).'),
    'message.singulo.construction.rotate': ('建築の向きを%s°に変更しました。', 'Rotation set to %s°.'),
}

DESC = {
    '建設ステーション': (
        '電力を送り、設計図を入れて建設位置を確認する。資材を内部か隣の倉庫に入れ、護衛を選んで「建設開始」を押す。背面の隣は足場で、その次のマスから建物が始まる。',
        'Supply power and insert a blueprint to preview the site. Stock the station or adjacent storage, choose your guards and press Start. '
        'Leave the first block behind the station for scaffolding. The structure starts at the second block.'),
    '建設設計図': (
        '装置を選ぶか、建物の対角をスニーク右クリックしてから建築スキャナーで記録する。建設ステーションに入れると位置を確認できる。',
        'Choose a machine or sneak-right-click opposite corners and use a Construction Scanner to save a build. Insert the blueprint into a Construction Station to preview the site.'),
    '建築スキャナー': (
        '建設設計図で右クリックすると読み取る。空手で右クリックするか、メインハンドの設計図でスニーク右クリックすると、層ごとに確認できる。蓄電容量は500,000 FE。空気を含めて1マス10 FEを消費する。',
        'Right-click with a Construction Blueprint to scan. Right-click empty-handed or sneak-right-click with a blueprint in your main hand to preview each layer. Stores 500,000 FE. Scanning costs 10 FE per cell, including air.'),
    '仮設ホログラム足場': ('建設ステーションが作業階に張る光の床。隣の足場とつながり、建設が終わると消える。',
                  'A floor of light projected at the current work level. It joins adjacent scaffolds and vanishes when construction ends.'),
}

SUMMARY = {
    '建設ステーション': ('護衛が装置を組み立てたり、記録した建物を再現したりする。', 'Android guards build machines or recreate saved structures.'),
    '建築スキャナー': ('範囲の外側2マス以内に置き、すべての種類のブロックを記録する。', 'Place within 2 blocks outside the area to record all block types.'),
    '建設設計図': ('装置を選ぶか、自分の建築を記録する。', 'Select a machine or save your own build.'),
    '仮設ホログラム足場': ('建設中だけ現れる光の床。', 'A temporary floor of light for construction.'),
}

GUIDE_PAGE = (
    'construction', 'アンドロイドに建設を頼む',
    '1. 建設ステーションの正面を自分に向けて置きます。背面の隣は足場に使い、その次のマスから建物が始まります。外周にも足場の空間を残してください。\n'
    '2. 建設設計図を空中で右クリックすると、機械と記録済みの建築を順に選べます。機械を選んでスニークしながら空中で使うと、既定のサイズを切り替えます。\n'
    '建築スキャナーの画面で所持品のコントローラーをクリックします。手に持って画面を開くと自動で選ばれます。設置済みのコントローラーを設計図で右クリックしても、同じ設計画面が開きます。\n'
    '組み上がった機械では現在のサイズが初期値です。冷却塔の高さは7～15、加速器の一辺は8～32の範囲で1マスずつ調整できます。固定サイズの機械は変更できません。\n'
    '「設計図を作成」を押すと、所持品から選んだ設計図1枚に機械の種類とサイズを書き込みます。建築の記録と選択範囲は残ります。設計時にコントローラーは消費しません。建設用の部材はコントローラーも含めて別に用意してください。\n'
    '建物の対角の2点をスニーク右クリックして選びます。各辺は最大32マスです。同じ操作で2点目を変更し、スニークして空中で使うと解除できます。\n'
    'メインハンドを空にし、オフハンドの設計図でスニーク右クリックすると、スキャナーやステーションも角に指定できます。\n'
    'スキャナーは枠の外側、最も近いマスから上下・斜めを含む直線距離で2マス以内に置きます。ブロックは全種類を記録できます。収納の中身や機械の蓄電は複製しません。\n'
    '設計図でスキャナーを右クリックするとすぐに読み取ります。完了まで持ち続けてください。空手で右クリックするか、メインハンドの設計図でスニーク右クリックすると、所持品の設計図を選び、層ごとの確認やスキャンの開始・中断ができます。\n'
    'スキャナーの蓄電容量は500,000 FEです。開始前に空気を含む範囲全体の電力を1マス10 FEで用意します。1層0.5秒で、読み終えた層の分だけ消費します。画面を閉じても8マス以内で設計図を同じ枠に残せば続きます。中断や失敗の後も枠と前の記録は残ります。\n'
    '護衛は両方のマスがそろったドアやベッド、松明、レッドストーンの配線も設置します。二重ハーフにはハーフブロックが2個必要です。水源や溶岩源は底と四方を囲い、水入り・溶岩入りバケツを用意してください。空バケツは返却されます。金色のマスは手作業で仕上げます。\n'
    '記録した建築を選んでスニークしながら空中で使うと、90°ずつ回転します。\n'
    '3. 電力を送り、設計図を入れて投影を確認します。着工前は左右のボタンで建設位置を1マスずつ動かせます。部材はステーション内を先に使い、足りない分は護衛が隣の倉庫から直接受け取ります。\n'
    '「整地」は建物内の空けておく場所も含め、地形や既存の建材を壊します。Shift＋クリックで「掘削」にすると、外周1マスと上2マス、ステーション右隣の昇降路1列（最下段から最上段の2マス上まで）も対象です。もう一度押すと解除します。\n'
    '護衛は高い段から足場を組んで撤去し、資材を本体に回収します。設計図用の通常の構造材も回収します。機械のうち回収できるのは、空で初期設定のまま稼働していない冷却塔コントローラーだけです。設計どおりのブロック、収納、その他の機械、ポートなどの特殊部材は残ります。仮設床を片付けると建設に移ります。\n'
    '4. 「自動」で16ブロック以内の手の空いた護衛を呼ぶか、「選択」で名前を最大3つ選び、「建設開始」を押します。作業を許可した自分の護衛が対象です。設置は1ブロック200 FEです。ドローンは上の階で未設置の部材のうち、護衛がまだ持っていない分を空輸します。1便につき全種類合計で最大256個、消費電力は1,000 FEです。残りは次の便以降で運びます。\n'
    '5. 「一時停止」で護衛は受取口に資材を返し、満杯なら空きを待ちます。返却後に交代して「再開」できます。「中止」で退避後に設計図を取り出せます。置いたブロックは残ります。\n'
    '中止や担当解除の際は、資材を元の収納、次にステーションに戻します。残りは保管し、所有者の持ち物に空きができ次第、自動で返します。',
    'Building with androids',
    '1. Place the Construction Station facing you. Leave the first block behind it for scaffolding. The structure starts at the second block. Leave space for scaffolding around it too.\n'
    '2. Right-click in the air with a Construction Blueprint to cycle through machines and your saved build. With a machine selected, sneak-use in the air to cycle preset sizes.\n'
    'Click a controller in your inventory on the Construction Scanner screen, or hold the controller when opening the scanner to select it automatically. Right-clicking a placed controller with a blueprint opens the same design screen.\n'
    'An assembled machine defaults to its current size. Adjust the cooling tower height from 7 to 15 or the accelerator side length from 8 to 32 in one-block steps. Fixed sizes cannot be changed.\n'
    'Select one blueprint in your inventory and press Create plan to set its machine and size. Your saved build and selection remain intact. You keep the controller. Supply all parts, including the controller, when you build.\n'
    'Sneak-right-click opposite corners to mark a build up to 32 blocks per side. Repeat to move the second corner or sneak-use in the air to cancel.\n'
    'With your main hand empty, sneak-right-click with the blueprint in your offhand to mark a scanner or station as a corner.\n'
    'Place the scanner outside the area, within 2 blocks of its nearest cell in a straight line, including height. It records all block types without copying inventories or stored energy.\n'
    'Right-click the scanner with the blueprint to scan immediately and keep holding it. Right-click empty-handed or sneak-right-click with a blueprint in your main hand to choose a blueprint, preview layers and start or stop a scan.\n'
    'The scanner stores 500,000 FE. Supply 10 FE per cell, including air, before starting. Each layer takes 0.5 seconds. Only completed layers use power. You can close the screen if you stay within 8 blocks and leave the blueprint in the same slot. Stopping or failing a scan preserves the selection and previous build.\n'
    'Guards place complete doors and beds, torches and redstone dust. Double slabs use two slabs. For water or lava sources, supply filled buckets and enclose the bottom and all four sides. Empty buckets are returned. Finish gold cells by hand.\n'
    'With a saved build selected, sneak-use in the air to rotate it 90° at a time.\n'
    '3. Supply power and insert the blueprint to preview the site. Before starting, use the arrows to move the site left or right one block at a time. Guards use parts in the station first, then take parts directly from adjacent storage.\n'
    'Clear breaks terrain and existing building blocks inside the structure, including spaces meant to stay empty. Shift-click Clear to dig out the one-block perimeter, two layers above the roof and the shaft to the right of the station from the base to two blocks above the roof. Click Dig again to turn it off.\n'
    'Guards set up scaffolding and clear one layer at a time from the top down. Materials go into the station. Guards also recover standard structural parts used in blueprints. The only machine they can recover is an empty, idle Cooling Tower Controller with default settings. Matching blocks, containers, other machines and special parts such as ports remain in place. Guards remove the temporary floor before building.\n'
    '4. Enable work on your guards within 16 blocks. Use Auto to call idle guards or Select to choose up to three by name. Press Start. Each block costs 200 FE. Drones airlift parts for the current upper level, excluding parts already placed or carried by guards. Each trip costs 1,000 FE and carries up to 256 parts across all types. Extra parts follow on later trips.\n'
    '5. Press Pause to have guards return materials at the pickup point. If storage is full, they wait for space. After they return, you can change the crew and press Resume. To remove the blueprint, press Cancel and wait for the guards to leave. Placed blocks remain.\n'
    'Canceling a build or unassigning a guard returns materials to their original storage first, then to the station. Any remainder is held for the owner and returned automatically when they have inventory space.',
)
