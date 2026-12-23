"""監視機器と人工空のハンドブックページ、目次のアイコン、関連アイテム。"""

CHAPTER = (
    'cameras', 'singulo:security_camera', '監視カメラと人工空', 'Cameras and Artificial Skies', [
        ('start', '初めての監視モニター',
         '監視カメラを壁・天井・床に取り付け、レンズを目標に向けます。近くに監視モニターを置き、隣に監視カメラ制御盤を置きます。初期設定の映像は全員に公開されます。\n'
         '空の手で制御盤を右クリックし、カメラを選んで「適用」。同じ面に同じ向きでモニターを並べると、制御盤1台で大画面にできます。',
         'Your first Camera Monitor',
         'Mount a Security Camera on a wall, ceiling or floor with the lens facing your target. Place a Camera Monitor nearby and a Camera Controller touching it. Everyone can see the feed by default.\n'
         'Right-click the controller with an empty hand, select the camera and press Apply. Extend the screen with more monitors in the same plane facing the same way. One controller serves the whole wall.'),
        ('aim', '向きの調整と取り消し',
         '制御盤でカメラを選び、スライダーをドラッグ。ホイールなら1°ずつ動かせます。「角度を戻す」で各角度が0°になります。調整中もレンズが動き、他の人が見ている映像も変わります。\n'
         '「適用」で接続先と角度を保存。Escで操作前に戻ります。映像を外すには「接続解除」を押します。',
         'Aiming and undoing changes',
         'Select a camera at the controller. Drag the sliders or use the wheel for 1° steps. Reset the angles to return all axes to 0°. The lens moves during adjustment, so other viewers see your changes live.\n'
         'Press Apply to keep the connection and angles, or Esc to restore the previous settings. Press Unlink to disconnect.'),
        ('signal', 'カメラなし・信号なし',
         '同じ次元で対応するカメラを探します。制御盤で選べなければ、両方の機器の閲覧・操作権限を確認。設置者がカメラを空の手で右クリックすると名前と送信距離を変えられます。初期値は64ブロック。80ブロック先ならサーバーが許す範囲で128にして「適用」。\n'
         '黒い画面ならカメラに近づきます。映るのはカメラから約20ブロック以内で自分が読み込んだ範囲です。カメラはチャンクを読み込みません。',
         'No cameras or no signal',
         'Use a compatible camera in the same dimension. Check Viewing and Control on both devices. The owner can right-click the camera empty-handed to name it and set Range. The default is 64 blocks. For an 80-block gap, try 128 and press Apply if the server allows it.\n'
         'Black screen? Move closer to the camera. It shows terrain your client has loaded within about 20 blocks of the lens. Cameras never load chunks.'),
        ('wiring', 'カメラ中継器と映像の配線',
         'カメラ中継器を送信範囲内に置くと、そこから最大64ブロック先まで届きます。中継は4段まで。無線が届かない場所へは有線映像ケーブルでカメラと制御盤をつなぎます。中継器で有線と無線を併用できます。\n'
         '読み込み済みの経路だけが有効で、配線の探索は分岐込み2,048本まで。ケーブルにカバーの枠を取り付け、ガラスで見せたり板材で隠したりできます。',
         'Repeaters and video wiring',
         'Place a Camera Repeater within range to extend the signal up to 64 blocks farther. Chain up to four hops. Run Video Cable between camera and controller for longer links. A repeater can bridge wired and wireless sections.\n'
         'Keep the route loaded. The search covers up to 2,048 cables including branches. Fit a Cover Frame to the cable and insert glass to inspect the line or planks to hide it.'),
        ('privacy', '映像を非公開にする',
         '新しい機器は閲覧が「公開」、操作が「設置者のみ」。携帯監視端末からも受信できるので、非公開にするならカメラ本体を右クリックし、閲覧権限を「設置者のみ」にして適用します。\n'
         '仲間に操作を任せるなら、制御盤や分割監視モニターの「権限設定」とカメラの両方で閲覧と操作を「チーム限定」に。以前のワールドで所有者のいない機器は、初回保存まで誰でも操作できます。',
         'Making a feed private',
         'New devices allow public viewing and owner-only control. A Portable Monitor can pick up the feed too. For privacy, right-click the camera itself, set Viewing to Owner only and press Apply.\n'
         'To let teammates aim the camera, set Viewing and Control to Team only on the camera and in Access on the controller or Split Monitor. Old devices without an owner allow public control until someone saves settings on them.'),
        ('permit', '許可証と監視サーバー',
         'シールド許可証を右クリックし、オンラインの仲間を追加して保存。カメラの設定で許可証を選び、閲覧を「許可証限定」、操作を「設置者のみ」にして適用すれば、名簿の仲間にだけ映像を共有できます。許可証は残ります。名簿を変えたら再選択して適用します。\n'
         '監視サーバーを右クリックすると、届く範囲の自分のカメラを最大64台選べます。送信距離・両権限・名簿を一括で上書きします。名前は残ります。',
         'Permits and bulk changes',
         'Right-click a Shield Permit, add online friends and save. Select it on the camera. Set Viewing to Permit list and Control to Owner only, then Apply to share with those friends. You keep the permit. Select it again and reapply after edits.\n'
         'Right-click a Surveillance Server to select up to 64 reachable cameras you own. Applying overwrites range, both permissions and the roster together. Camera names stay intact.'),
        ('watch', '分割監視モニターと携帯監視端末',
         '分割監視モニターは単体で動きます。右クリックして2×2か3×3を選び、各画面にカメラを割り当てます。カメラ本体に「正門」「炉の裏」などの名前を付けておくと選びやすくなります。\n'
         '外出先では携帯監視端末を手に持って右クリック。現在地で受信できる映像を見られます。端末は閲覧専用です。',
         'Split Monitor and Portable Monitor',
         'A Split Monitor works on its own. Right-click it, pick 2×2 or 3×3 and assign a camera to each tile. Give cameras names like Front Gate and Furnace Rear to find them easily.\n'
         'On the move, hold a Portable Monitor and right-click to watch feeds in range of your current position. The handheld is view-only.'),
        ('motion', '動体検知カメラの信号',
         '動体検知カメラにレッドストーンランプを隣接させ、監視カメラ制御盤でレンズを入口へ向けます。入口を歩いてランプが点けば成功です。\n'
         '視野内の約20ブロック以内でプレイヤーやモブが動くと強度15の信号が出ます。最後の検知から10ティックで切れるので、警報を長く鳴らすなら信号を延長しましょう。',
         'Motion Detection Camera signals',
         'Place a redstone lamp against a Motion Detection Camera. Use a Camera Controller to aim at the entrance. Walk through to test the lamp.\n'
         'A player or mob moving in view within about 20 blocks triggers a strength-15 signal. It ends 10 ticks after the last detection. Add a pulse extender for a longer alarm.'),
        ('power', '人工空の材料と電力',
         '作業台でレイリー散乱パネル4枚、アメジストの欠片2個、ラピスラズリ2個、基礎回路1個から人工空パネル4枚を作れます。パネル受電器は精密組立台で作ります。\n'
         '受電器に電力を送り、パネルを直接か人工空パネル接続ケーブルでつなぎます。1枚20 FE/tなので、2×2なら80 FE/t、8×8なら1,280 FE/t。ケーブル自体の消費はゼロです。',
         'Crafting and powering a sky',
         'Craft four Artificial Sky Panels from four Rayleigh Sky Panels, two amethyst shards, two lapis lazuli and one Basic Circuit. Make a Panel Receiver in the Precision Assembler.\n'
         'Supply the receiver with power. Place it next to a panel or connect it with Sky Panel Cable. Budget 20 FE/t per panel. A 2×2 array needs 80 FE/t and an 8×8 array needs 1,280 FE/t. The cable adds no load.'),
        ('join', '部屋の角で空をつなぐ',
         '天井・壁・床の投影面を室内に向け、角で縁を合わせます。縁に継ぎ足すと向きと空を引き継ぎます。向きを変えたいときはスニークしながら置くとクリックした面の向きになります。\n'
         '離れた面は人工空パネル接続ケーブルで結ぶと電力と空を共有します。別々の空を選ぶにはケーブルを切り離し、パネル受電器を間に挟んで電力だけを分けます。',
         'Joining skies around corners',
         'Face the ceiling, wall and floor panels into the room and meet their edges at corners. Building along an edge copies the orientation and sky. Sneak while placing to face out from the clicked surface.\n'
         'Join distant panels with Sky Panel Cable to share power and scenery. To select skies independently, break the link and feed the two sides through a Panel Receiver. Only power crosses the receiver.'),
        ('light', '空の切り替えと日照',
         '人工空パネルを空の手で右クリックすると、接続した読み込み済みのパネルが朝焼け、夕焼け、夜空、宇宙、ブラックホールの順に切り替わります。給電中のブロック光は朝焼け13、夕焼け11、ほかは0です。\n'
         '下向きの面だけが選んだ時間帯の日照を下に再現します。宇宙とブラックホールは真夜中。日照センサーや日光で燃えるモブに効きます。世界の時刻や天気は変わりません。',
         'Sky scenes and sunlight',
         'Right-click an Artificial Sky Panel empty-handed to cycle all linked, loaded panels through dawn, sunset, night, space and a black hole. Powered panels emit block light 13 at dawn, 11 at sunset and 0 otherwise.\n'
         'Only downward panels simulate sunlight below. Space and the black hole count as midnight. Daylight detectors and mobs that burn in sunlight respond locally. World time and weather stay the same.'),
        ('panorama', '全天球カメラを投影する',
         '給電中の人工空パネルか接続ケーブルに人工空パネル制御盤を隣接させます。空の手で制御盤を右クリックし、全天球カメラを選んで投影角度を調整し「適用」。角度の変更はこの制御盤のパネルだけに反映されます。\n'
         '映るのはカメラの取付面から外向き約220°。背後は黒くなります。投影中も1枚20 FE/tで、発光と日照は元の空で決まります。',
         'Projecting a panoramic view',
         'Place a Sky Panel Controller against a powered panel or its Sky Panel Cable. Right-click the controller empty-handed, select a Panoramic Camera, adjust Projection and press Apply. Rotation affects only panels linked to this controller.\n'
         'The view spans about 220° facing away from the mounting surface. The area behind is black. Each panel still draws 20 FE/t and uses the underlying sky for light and sunlight.'),
        ('quality', '画質と同時表示の上限',
         '人工空パネル制御盤の「投影角度」横のボタンで標準512×256、高画質1024×512、最高画質2048×1024を選び「適用」。プレビューは常に標準です。重いときは画質と映像数を下げます。\n'
         '同時に映せるのは12種類まで。連結画面は全体で1つ、制御盤のプレビューは対象外です。映り込んだモニターも数に入り、最後の映像を使うため少し遅れて見えます。',
         'Quality and feed limits',
         'Use the button beside Projection on a Sky Panel Controller to choose Standard 512×256, High 1024×512 or Ultra 2048×1024. Press Apply. Previews always use Standard. Lower quality and show fewer feeds if rendering slows.\n'
         'Up to 12 distinct feeds can appear at once. A joined screen counts as one. Controller previews are excluded. Monitors seen through a camera also count and lag slightly because they reuse their last frame.'),
        ('sound', '機械室の防音',
         '作業台で鋼板2枚と羊毛3個から防音パネル6枚を作れます。電力は不要です。\n'
         '機械と自分の耳を結ぶ直線をパネルで遮ると、聞こえる音量が4分の1になります。重ねても効果は同じです。歩くと音が戻るなら、横や上の隙間を埋めましょう。',
         'Quieting the machine room',
         'Craft six Soundproof Panels from two Steel Plates and three wool blocks. They need no power.\n'
         'Put a panel across the straight line from a running machine to your ears to reduce its volume to a quarter. Extra layers give no further reduction. If the noise returns as you walk, cover gaps at the sides or above.'),
    ],
)

TOPIC_ICONS = {
    'cameras.start': 'security_camera',
    'cameras.aim': 'camera_controller',
    'cameras.signal': 'camera_monitor',
    'cameras.wiring': 'video_cable',
    'cameras.privacy': 'shield_permit',
    'cameras.permit': 'surveillance_server',
    'cameras.watch': 'split_monitor',
    'cameras.motion': 'motion_camera',
    'cameras.power': 'gravity_panel_receiver',
    'cameras.join': 'sky_panel_cable',
    'cameras.light': 'artificial_sky_panel',
    'cameras.panorama': 'panoramic_camera',
    'cameras.quality': 'sky_panel_controller',
    'cameras.sound': 'soundproof_panel',
}

SEARCH_ITEMS = {
    'cameras.start': ['camera_monitor', 'camera_controller'],
    'cameras.aim': ['security_camera', 'motion_camera'],
    'cameras.signal': ['security_camera', 'camera_controller', 'panoramic_camera'],
    'cameras.wiring': ['camera_repeater', 'cover_frame'],
    'cameras.privacy': ['security_camera', 'camera_controller', 'split_monitor', 'portable_monitor'],
    'cameras.permit': ['shield_permit', 'security_camera'],
    'cameras.watch': ['portable_monitor'],
    'cameras.motion': ['camera_controller'],
    'cameras.power': ['artificial_sky_panel', 'sky_panel_cable', 'rayleigh_panel'],
    'cameras.join': ['artificial_sky_panel', 'gravity_panel_receiver'],
    'cameras.light': ['sky_panel_cable', 'rayleigh_panel'],
    'cameras.panorama': ['sky_panel_controller', 'artificial_sky_panel', 'sky_panel_cable'],
    'cameras.quality': ['panoramic_camera', 'split_monitor', 'camera_monitor'],
    'cameras.sound': ['steel_plate'],
}
