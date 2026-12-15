"""0.28.0 アンドロイドによるマルチブロック建設と建築の再現。"""

IDS = {
    '建設ステーション': ('construction_station', 'Construction Station', 'machine'),
    '建設設計図': ('construction_blueprint', 'Construction Blueprint', 'tool'),
    '仮設ホログラム足場': ('construction_scaffold', 'Temporary Hologram Scaffold', 'part_glass'),
    '建築スキャナー': ('construction_scanner', 'Construction Scanner', 'machine'),
    '設計図台': ('blueprint_table', 'Blueprint Table', 'machine'),
}


def recipes(R, shaped):
    # 投影機の下に昇降路。その左右に演算部、鋼板とフレームで台座を組む。
    R('建設ステーション', 3, '作業台', {'ホロ投影機': 1, '量子演算モジュール': 2, '重力リフト': 1, '鋼板': 2, '基礎フレーム': 1},
      cat='machine', note='設計図で位置を確認し、アンドロイドを選んで建設開始。部材は内部か隣の倉庫から使う')
    shaped['建設ステーション'] = ((' H ', 'QGQ', 'SFS'), {'H': 'ホロ投影機', 'Q': '量子演算モジュール', 'G': '重力リフト',
                                                 'S': '鋼板', 'F': '基礎フレーム'})
    # 記録媒体の上に量子もつれ素子、表面に保護ガラス。
    R('建設設計図', 3, '作業台', {'ガラス': 1, '量子もつれ素子': 1, '白紙データカード': 1}, cat='tool',
      note='空の設計図を作る。設計図台で機械を登録するか、建築スキャナーで建物を記録する')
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
        '設計図をこの枠に入れてください。Shift＋クリックでも出し入れできます。',
        'Insert a blueprint here. Shift-click to move it in or out.'),
    'gui.singulo.construction_scanner.layer_hint': (
        '上下の矢印かスクロールで層を切り替えます。プレビューの上が北です。',
        'Use the up and down arrows or scroll to change layers. North is at the top of the preview.'),
    'gui.singulo.construction_scanner.start_hint': (
        '空気も含めた必要電力は画面で確認できます。読み終えた層の分だけ消費し、完了すると設計図の前の記録を上書きします。',
        'The on-screen energy estimate includes air. Only completed layers use power. A successful scan replaces the previous build on this blueprint.'),
    'gui.singulo.construction_scanner.cancel_hint': (
        '読み込みを中断し、選択範囲と前の記録を残します。',
        'Stop scanning and keep both the selection and the previous build.'),
    'gui.singulo.construction_scanner.running_hint': (
        '8マス以内なら、画面を閉じても読み込みは続きます。完了または中断後に設計図を取り出せます。',
        'Stay within 8 blocks. You can close this screen and retrieve the blueprint when the scan finishes or stops.'),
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
    'gui.singulo.construction.transform_hint': ('上から見て時計回りに90度回転します。整地・掘削の指定をリセットし、解体は建設に戻します。修復はそのままです', 'Rotate 90 degrees clockwise from above. Resets the clearing options and switches Dismantle to Build. Repair stays selected.'),
    'gui.singulo.construction.mirror_hint': ('左右を反転し、整地・掘削の指定をリセットします。解体は建設に戻し、修復はそのままです', 'Mirror left to right. Resets the clearing options and switches Dismantle to Build. Repair stays selected.'),
    'gui.singulo.construction.report': ('資材・進捗・作業モード', 'Materials and jobs'),
    'gui.singulo.construction.build': ('建設', 'Build'),
    'gui.singulo.construction.repair': ('修復', 'Repair'),
    'gui.singulo.construction.salvage': ('解体', 'Dismantle'),
    'gui.singulo.construction.build_hint': ('通常の建設に切り替えます。必要に応じて整地・掘削を選べます', 'Build the design. You can also choose to clear or excavate the site.'),
    'gui.singulo.construction.repair_hint': ('設計図と照合し、空いている場所だけに不足した部材を取り付けます。既存のブロックは残ります', 'Fill missing parts in empty spaces only. Existing blocks stay in place.'),
    'gui.singulo.construction.salvage_hint': ('解体開始で、選択時に設計図と一致した回収可能な部材だけを上から外します。収納や稼働中の機械は保護されます。撤去済みの部材は元に戻りません。', 'Start dismantling to recover eligible matching parts from the top down. Storage and active machines stay in place. Removed blocks cannot be restored by cancelling.'),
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
    'gui.singulo.construction.clear_hint': ('整地は建物内の地形や既存の建材を上から壊します。回収したブロックは隣接収納に優先して入れ、入らない分は本体に入れます。',
                                            'Clear breaks terrain and existing building blocks from the top down inside the build area. Recovered blocks go to adjacent storage first, then to the station.'),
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
        '通常の構造材、加速管、収束磁石を回収します。冷却塔と加速器のコントローラーは、空で停止中かつ初期設定の場合だけ回収します。',
        'Androids recover standard structural parts, Accelerator Tubes and Focusing Magnets. Cooling Tower and Accelerator Controllers must be empty, idle and at their default settings.'),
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
    'gui.singulo.construction.crew_hint': (
        '着工前か一時停止中に「−」「＋」で台数を調整できます。サーバー上限は%s体です。',
        'Use − and + to adjust the crew before starting or while paused. The server limit is %s.'),
    'gui.singulo.construction.work_costs': (
        '設置1回 %1$s FE · 撤去1回 %2$s FE',
        'Placement %1$s FE · Removal %2$s FE'),
    'gui.singulo.construction.flight_costs': (
        '空輸1便 %1$s FE · 最大%2$s個',
        'Airlift %1$s FE per trip · Up to %2$s items'),
    'gui.singulo.construction.no_flights': (
        '空輸は無効です。アンドロイドが地上から資材を運びます。',
        'Airlift is disabled. Androids carry materials from the ground.'),
    'gui.singulo.construction.crew_deselect': ('上限を下げるには、先にアンドロイドの名前を押して選択を外してください。',
        'Deselect an android before lowering the limit.'),
    'gui.singulo.construction.auto_hint': (
        '各軸%sブロック以内で作業を許可した自分のアンドロイドから、手の空いた機体を上限まで呼びます。',
        'Calls idle androids within %s blocks along each axis up to the crew limit. Enable work on your androids first.'),
    'gui.singulo.construction.select_hint': ('名前を押してアンドロイドを選びます。もう一度押すと外せます。交代は一時停止中にできます。',
                                            'Click a name to select or deselect an android. Pause to change the crew.'),
    'gui.singulo.construction.parts': ('資材は下の枠か隣の倉庫へ', 'Parts here or in adjacent storage'),
    'gui.singulo.construction.parts_hint': ('下の枠から先に使い、足りない分は隣の倉庫から直接受け取ります。',
                                            'Androids use these slots first, then take parts directly from adjacent storage.'),
    'gui.singulo.construction.pause_hint': ('アンドロイドが受取口で資材を返します。返却先が満杯なら、空きができるまで待ちます。',
                                            'Androids return materials at the pickup point. If storage is full, they wait for space.'),
    'gui.singulo.construction.cancel_hint': ('中止や担当解除の際は、資材を元の収納、次にステーションに戻します。残りは保管し、所有者の持ち物に空きができ次第、自動で返します。',
                                             'Canceling a build or unassigning an android returns materials to their original storage first, then to the station. Any remainder is held for the owner and returned automatically when they have inventory space.'),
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
        '設計図台に入れ、所持品のコントローラーを選んで機械を登録する',
        'Insert at a Blueprint Table and select a controller from your inventory to save a machine design.'),
    'message.singulo.construction.designed': ('%sの設計図を作成しました。', 'Created a blueprint for %s.'),
    'tooltip.singulo.construction.recorded': ('記録した建築 %s×%s×%s', 'Saved build %s×%s×%s'),
    'tooltip.singulo.construction.record_info': ('%sブロック · 回転 %s°', '%s blocks · Rotation %s°'),
    'tooltip.singulo.construction.record_hint': (
        '対角の2点をスニーク右クリックし、建築スキャナーに入れて記録する（各辺32マスまで）',
        'Sneak-right-click opposite corners, then insert into a Construction Scanner. Up to 32 blocks per side.'),
    'tooltip.singulo.construction.endpoint_hint': (
        '装置を角にするには、メインハンドを空にしてオフハンドの設計図でスニーク右クリック',
        'To mark a device as a corner, empty your main hand and sneak-right-click with the blueprint in your offhand.'),
    'tooltip.singulo.construction.scan_hint': (
        '建築スキャナーに入れて「スキャン開始」。スニーク右クリックで終点を変更、スニークして空中で使うと解除',
        'Insert into a Construction Scanner and press Start scan. Sneak-right-click to move the second corner or sneak-use in the air to cancel.'),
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
        '設計図で対角の2点をスニーク右クリックし、スキャナーに入れて「スキャン開始」を押してください。',
        'Sneak-right-click opposite corners with a blueprint, insert it here and press Start scan.'),
    'message.singulo.construction.scanning': (
        '読み込み中です。スキャナーから8マス以内にいてください。',
        'Scanning. Stay within 8 blocks of the scanner.'),
    'message.singulo.construction.selected': (
        '範囲を選択しました（%s×%s×%s）。範囲の外側2マス以内に置いた建築スキャナーに設計図を入れてください。',
        'Area selected (%s×%s×%s). Insert the blueprint into a Construction Scanner within 2 blocks outside the area.'),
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
    '設計図台': (
        '設計図を入れ、所持品のコントローラーを選ぶ。サイズを確認して機械を登録する。コントローラーは消費しない。',
        'Insert a blueprint and select a controller from your inventory. Check the size and save the machine design. You keep the controller.'),
    '建設ステーション': (
        '電力を送り、設計図を入れて建設位置を確認する。資材を内部か隣の倉庫に入れ、アンドロイドを選んで「建設開始」を押す。背面の隣は足場で、その次のマスから建物が始まる。',
        'Supply power and insert a blueprint to preview the site. Stock the station or adjacent storage, choose your androids and press Start. '
        'Leave the first block behind the station for scaffolding. The structure starts at the second block.'),
    '建設設計図': (
        '作成直後は空の設計図。設計図台で機械を登録するか、建物の対角を指定して建築スキャナーに入れる。記入後は建設ステーションで使える。',
        'A new blueprint is blank. Save a machine at a Blueprint Table or mark opposite corners and insert it into a Construction Scanner. Use the completed blueprint at a Construction Station.'),
    '建築スキャナー': (
        '範囲を選んだ設計図を入れ、各層と必要電力を画面で確認して「スキャン開始」を押す。蓄電容量は最低500,000 FEで、単価に応じて増えます。',
        'Insert the marked blueprint, preview each layer and check the energy estimate before pressing Start scan. Storage starts at 500,000 FE and scales with the scan cost.'),
    '仮設ホログラム足場': ('建設・露天採掘ステーションが作業階に張る光の床。隣の足場とつながり、作業が終わると消える。',
                  'A floor of light that Construction and Open-Pit Mining Stations project at the current work level. It joins adjacent scaffolds and vanishes when the work ends.'),
}

SUMMARY = {
    '設計図台': ('機械の種類とサイズを設計図に登録する。', 'Save the machine type and size on a blueprint.'),
    '建設ステーション': ('アンドロイドが装置を組み立てたり、記録した建物を再現したりする。', 'Androids build machines or recreate saved structures.'),
    '建築スキャナー': ('範囲の外側2マス以内に置き、すべての種類のブロックを記録する。', 'Place within 2 blocks outside the area to record all block types.'),
    '建設設計図': ('装置を選ぶか、自分の建築を記録する。', 'Select a machine or save your own build.'),
    '仮設ホログラム足場': ('建設中だけ現れる光の床。', 'A temporary floor of light for construction.'),
}

GUIDE_PAGE = (
    'construction', 'アンドロイドに建設を頼む',
    '1. 建設ステーションの正面を自分に向けて置きます。背面の隣は足場に使い、その次のマスから建物が始まります。外周にも足場の空間を残してください。\n'
    '2. 作成直後は空の設計図です。機械は設計図台、自由建築は建築スキャナーで記録します。\n'
    '設計図台に設計図を入れ、所持品の金枠のコントローラーを選びます。手に持って開くと自動で選ばれます。\n'
    '冷却塔の高さは7～15、加速器の一辺は8～32の範囲で1マスずつ調整できます。固定サイズの機械は変更できません。\n'
    '「設計図を作成」を押してから取り出します。設計時にコントローラーは消費しません。以前の建築の記録は残り、範囲を選択していない時に空中で右クリックすると戻せます。\n'
    '建物の対角の2点をスニーク右クリックして選びます。各辺は最大32マスです。同じ操作で2点目を変更し、スニークして空中で使うと解除できます。\n'
    '装置を角にするには、メインハンドを空にしてオフハンドの設計図でスニーク右クリック\n'
    'スキャナーは枠の外側、最も近いマスから上下・斜めを含む直線距離で2マス以内に置きます。ブロックは全種類を記録できます。収納の中身や機械の蓄電は複製しません。\n'
    '選択した設計図をスキャナーに入れ、層ごとのプレビューを確認し「スキャン開始」を押します。完了または中断後に設計図を取り出せます。\n'
    '蓄電容量は最低500,000 FEで、単価に応じて増えます。既定設定では空気を含めて1マス10 FE、1層0.5秒です。必要電力は画面に表示され、読み終えた層の分だけ消費します。画面を閉じても8マス以内なら続きます。中断や失敗でも範囲と前の記録は残ります。\n'
    'アンドロイドはドアやベッドの両方がそろえば設置し、松明や配線も扱えます。二重ハーフには2個必要です。横に連なる水源や水没建材は底と外周を囲い、水入りバケツを用意してください。建材を置いた後で注水し、空バケツを返します。溶岩源は1マスずつ囲います。金色のマスは手作業です。\n'
    '記録した建築を選んでスニークしながら空中で使うと、90°ずつ回転します。\n'
    '3. 電力を送り、設計図を入れて投影を確認します。着工前は左右のボタンで建設位置を1マスずつ動かせます。部材はステーション内を先に使い、足りない分はアンドロイドが隣の倉庫から直接受け取ります。\n'
    '既定設定では「整地あり」です。着工前に整地の有無と撤去予定数を確認してください。建物内の空けておく場所も含め、地形や既存の建材を壊します。Shift＋クリックで「掘削」にすると、外周1マスと上2マス、ステーション右隣の昇降路1列（最下段から最上段の2マス上まで）も対象です。もう一度押すと解除します。\n'
    'アンドロイドは高い段から足場を組んで撤去します。回収したブロックは隣接収納に優先して入れ、入らない分は本体に入れます。通常の構造材、加速管、収束磁石を回収します。冷却塔と加速器のコントローラーは、空で停止中かつ初期設定の場合だけ回収します。設計どおりのブロック、収納、その他の機械、ポートなどの特殊部材は残ります。仮設床を片付けると建設に移ります。\n'
    '4. 着工前か一時停止中に「−」「＋」で台数を調整します。既定設定では1〜24体、各軸16ブロック以内のアンドロイドが対象です。作業を許可した自分のアンドロイドを「自動」で呼ぶか、「選択」で名前を選び、「建設開始」を押します。既定では設置・撤去とも1回200 FEです。ドローンは上の階でまだ設置しておらず、アンドロイドが持っていない分の部材を空輸します。既定では1便につき全種類合計で最大256個、消費電力は1,000 FEです。残りは次の便以降で運びます。空輸が無効ならアンドロイドが運びます。\n'
    '5. 「一時停止」でアンドロイドは受取口に資材を返し、満杯なら空きを待ちます。返却後に交代して「再開」できます。「中止」で退避後に設計図を取り出せます。置いたブロックは残ります。\n'
    '中止や担当解除の際は、資材を元の収納、次にステーションに戻します。残りは保管し、所有者の持ち物に空きができ次第、自動で返します。',
    'Building with androids',
    '1. Place the Construction Station facing you. Leave the first block behind it for scaffolding. The structure starts at the second block. Leave space for scaffolding around it too.\n'
    '2. A new blueprint is blank. Use a Blueprint Table for machines or a Construction Scanner for your own builds.\n'
    'Insert a blueprint at the table and select a gold-bordered controller in your inventory. A held controller is selected automatically.\n'
    'Adjust the cooling tower height from 7 to 15 or the accelerator side length from 8 to 32 in one-block steps. Other machines have fixed sizes.\n'
    'Press Create plan, then take the blueprint out. You keep the controller. To restore a previous scan, right-click in the air with no area selected.\n'
    'Sneak-right-click opposite corners to mark a build up to 32 blocks per side. Repeat to move the second corner or sneak-use in the air to cancel.\n'
    'To mark a device as a corner, empty your main hand and sneak-right-click with the blueprint in your offhand.\n'
    'Place the scanner outside the area, within 2 blocks of its nearest cell in a straight line, including height. It records all block types without copying inventories or stored energy.\n'
    'Insert the marked blueprint into the scanner, preview each layer and press Start scan. Take the blueprint out after the scan finishes or stops.\n'
    'The scanner holds at least 500,000 FE. Higher scan costs increase its capacity. By default, scanning costs 10 FE per cell including air and takes 0.5 seconds per layer. Check the estimate on screen. Only completed layers use power. Stay within 8 blocks even if you close the screen. Interruption keeps the selection and previous build.\n'
    'Androids place complete doors and beds, torches and redstone dust. Double slabs use two slabs. Enclose the bottom and perimeter of connected water sources and waterlogged blocks. Androids place the parts first, then add water from buckets and return empty buckets. Enclose each lava source separately. Finish gold cells by hand.\n'
    'With a saved build selected, sneak-use in the air to rotate it 90° at a time.\n'
    '3. Supply power and insert the blueprint to preview the site. Before starting, use the arrows to move the site left or right one block at a time. Androids use parts in the station first, then take parts directly from adjacent storage.\n'
    'Clear is on by default. Check the setting and removal count before starting. It removes terrain and existing building blocks inside the structure, including spaces meant to stay empty. Shift-click Clear to dig out the one-block perimeter, two layers above the roof and the shaft to the right of the station from the base to two blocks above the roof. Click Dig again to turn it off.\n'
    'Androids set up scaffolding and clear one layer at a time from the top down. Recovered blocks go to adjacent storage first, then to the station. Androids recover standard structural parts, Accelerator Tubes and Focusing Magnets. Cooling Tower and Accelerator Controllers must be empty, idle and at their default settings. Matching blocks, containers, other machines and special parts such as ports remain in place. Androids remove the temporary floor before building.\n'
    '4. Use − and + before starting or while paused. By default, you can assign 1 to 24 androids within 16 blocks along each axis. Enable work on your androids. Use Auto to call idle androids or Select to choose by name, then press Start. Each placement or removal costs 200 FE by default. Drones airlift parts for the current upper level, excluding parts already placed or carried by androids. The default is up to 256 items across all types for 1,000 FE per trip. Extra parts follow on later trips. If airlift is disabled, androids carry the materials.\n'
    '5. Press Pause to have androids return materials at the pickup point. If storage is full, they wait for space. After they return, you can change the crew and press Resume. To remove the blueprint, press Cancel and wait for the androids to leave. Placed blocks remain.\n'
    'Canceling a build or unassigning an android returns materials to their original storage first, then to the station. Any remainder is held for the owner and returned automatically when they have inventory space.',
)
