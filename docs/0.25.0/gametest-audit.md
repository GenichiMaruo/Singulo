# GameTestの必要性と実行時間の調査

2026年12月5日、0.25.0のGameTest全162クラスを対象にした。調査前は通常1,205件、Mekanism連携10件。空の配管と満杯の配管を別々に準備して1件で検査できたため、調査後は通常1,204件、連携10件になった。

## 検出できる故障

Javaの構文木からテストごとの判定と同じクラス内の共通ヘルパーを抽出し、初期状態、操作、観測値の似たケースを比較した。たとえば次のケースは、同じ結果を期待していても片方だけが失敗し得るため維持した。

- ケーブルの給電では、遠方の供給元が先に送るケースで近くの供給元の優先順位を確認する。近くから先に送るケースでは、遠方からの再送で同一tickに二重請求される故障を検出する。
- 改良台の進捗リセットにはメモリを空にする経路と、同じ型で改良値の違うメモリに直接差し替える経路がある。後者は「空になったら停止」だけの実装で失敗する。
- 降下ポッドと運び手のドローンは同じ撤収ヘルパーで試験する。前者はポッドの出現通知後の着地処理、後者はドローン出現後の同乗兵の生成と部隊登録を通る。
- 通常のかまど製錬と燃料の取り寄せは最終製品が同じでも、最初から燃料がある場合だけが成功する実装を区別できる。

| 対象 | 以前は通り得た故障 | 変更後の判定 |
| --- | --- | --- |
| 通常素材の圧縮 | 必要数を9から10に変えても「8個では完成しない」は成立する | 8個が保存され、9個にすると製品1個ができて原料が尽きる。テスト用のビルド出力で必要数を10に変え、この判定だけが失敗することを確認した |
| アンカーの所有者別上限 | 設定値が0または8超だと検査せずに成功する | 独立バッチで検証可能な上限を設定し、稼働台数と制限台数を数えて設定を戻す |
| 設定と機械レシピ | 名前が一致したときだけ検査するため、対象レシピが消えると素通りする | 対象3件を完全なIDで取得し、型、既定値での同一性、炉殻の個数を確認する |
| アンドロイドの機械レシピ | 登録件数と検査件数が両方0でも等しい | 登録が1件以上あることと全件の検査を両方要求する |
| 質量合成 | 入力表や比較できる燃料が空でも違反が0件になる。加工経路が長いと12回の探索で打ち切る | 合成・加工・燃料の実例を必須とし、原価が収束するまで探索する。循環で収束しない場合も検査を失敗させる |
| 進捗定義 | 固定4件の外では、定義が実行時に読み飛ばされても見逃す | 固定4件の存在に加え、リソース上のSinguloの全進捗IDを実サーバーの登録内容と照合する |
| 無給電の焼成炉 | 製品を出さずに原料だけ消しても通る | 一定時間後に製品が空で、原料が1個残ることを確認する |
| 受動配管 | 水源が流水に変わってもブロック種だけなら水と判定される | 空の接続先は30 tick、満杯の接続先は40 tickで確認する。2本の配管それぞれについて水源の状態と受け側の水量を確認する |

個別判定は、各テストがどの条件に反応するかの論理評価である。意図的に故障を入れた実験は圧縮レシピに対して行った。失敗し得る条件があることだけで、すべての不具合に対する検出率や、テスト集合が数学的に最小であることは算定できない。

## 速度の比較

Windows x86_64、Java 21、Gradleキャッシュあり。実行時間はGameTestサーバーが記録する全件の経過時間を使った。テストはバッチ内で同時に進むため、個々のテスト時間を足すと実際の所要時間より長くなる。

| JVMの条件 | 通常GameTest数 | サーバー内の全件実行 |
| --- | ---: | ---: |
| 既定 | 1,205 | 70.2秒 |
| Parallel GC | 1,205 | 71.6秒 |
| JITをC1に限定 | 1,205 | 111.4秒 |
| 利用CPUを8に制限 | 1,204 | 73.0秒 |
| 既定、配管テスト統合後 | 1,204 | 66.4秒、72.3秒。質量合成の収束判定を加えた最終版は68.3秒 |

JVMは既定を採用した。小さな差には実行ごとのばらつきがある。Minecraftのワールドtick、イベント、レジストリ、任意MODを検査するため、計算だけを別言語で再現してもこの統合テストの代わりにはならない。

開始前後の検証では、JavaソースをUTF-8として検査した上で、GameTestを含む候補だけを字句解析する。同じファイルの相対パスを各メソッドごとに計算していた処理をまとめ、配布JARの検証には先に列挙したテスト一覧を再利用する。ローカルの同一ログ・JAR・テスト結果を旧版と新版で交互に検証した7回の中央値は531ミリ秒と207ミリ秒だった。欠落・重複・任意化・未完了の結果を引き続き拒否し、JSONの真偽値を整数に見立てた不正な証跡も検出する。

ソース列挙ではPythonの並列読み込み（2・4・8スレッド）とRust製ripgrepによる前処理も比較した。Pythonは逐次のバイト読み込みとUTF-8デコードが最短だった。ripgrepの候補抽出は高速だったが、GameTestという文字を含まない破損したJavaソースを追加すると正常終了した。同じ入力で異常を検出できる逐次版を採用した。

## 個別判定

各行はテストの実装にリンクする。右欄は合否を分ける判定式の抜粋で、複数ある場合は先頭と末尾を示す。共通ヘルパーに判定を委ねるケースにはヘルパー名を付けた。「維持」は今回調べた範囲で削除を正当化できなかったことを表す。

### AndroidCatalogGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidDeliversBismuthFromCopperRefiningCard](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidCatalogGameTests.java#L41) | 維持 | `console.encode()` ／ `chest.countItem(Items.RAW_COPPER) == 0 && tank.receiveTank().getFluidAmount() == 0` |
| [androidRecordsPlansAndCraftsEverySinguloTableRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidCatalogGameTests.java#L104) | 維持 | `ingredient.getItems().length > 0` ／ `checked > 0 && problems.isEmpty()` |

### AndroidGlassFootingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidGlassFootingFollowsTheAndroid](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidGlassFootingGameTests.java#L21) | 維持 | `!(android.flyable(g.getX(), g.getY(), g.getZ()))` ／ `!(android.hasWaterSurface())` |

### AndroidPlantingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidPlantingHonorsGroundAndCropProtection](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidPlantingGameTests.java#L31) | 維持 | `observed[0]` ／ `observed[0] && level.getBlockState(ground).is(Blocks.DIRT) && level.getBlockState(target).isAir()` |
| [androidPlantingRejectsContainersAndMultiblockItems](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidPlantingGameTests.java#L71) | 維持 | `!((boolean)accepts.invoke(null, block))` ／ `(boolean)accepts.invoke(null, block)` |

### AndroidProgramCombatGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [meleeGoalsReleaseWorkAndLifePoses](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L37) | 維持 | `checkGoalHandoff` 内 `goal.canContinueToUse()` ／ `checkGoalHandoff` 内 `android.state() == pose` |
| [removingStationRevokesItsRunningProgram](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L107) | 維持 | `a.programStatus() == AndroidProgram.P_WAITING && a.programLog().contains("ready")` ／ `a.orphan() && a.programStatus() == AndroidProgram.P_NONE && !a.program.runnable()` |
| [programGuardDefeatsMobsInsideTheZone](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L121) | 維持 | `husk != null` ／ `a.blockPosition().equals(h.absolutePos(POST.above()))` |
| [programGuardIgnoresMobsOutsideTheZone](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L137) | 維持 | `husk.isAlive() && husk.getHealth() == husk.getMaxHealth()` ／ `a.programStatus() == AndroidProgram.P_RUNNING \|\| a.programStatus() == AndroidProgram.P_WAITING` |
| [programGuardStopsWhenTheMobLeaves](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L156) | 維持 | `moved[0]` ／ `a.getTarget() == null` |
| [programGuardFiltersTargets](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L182) | 維持 | `cow[0] != null && !cow[0].isAlive()` ／ `husk[0].isAlive() && husk[0].getHealth() == husk[0].getMaxHealth()` |
| [programGoStandsRightOnTheSpot](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L214) | 維持 | `a.programStatus() == AndroidProgram.P_DONE && !a.programLog().contains("False") && a.programLog().split("True True", -1).length == 3` ／ `a.blockPosition().equals(h.absolutePos(POST)) && d.horizontalDistance() < 0.5` |
| [programTeammatesAnswerAMessage](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L236) | 維持 | `friend.programLog().equals("polling")` ／ `husk[0] != null && !husk[0].isAlive() && friend.programLog().contains("attack True")` |
| [programBroadcastHonorsReceiverMembershipAndCopiesLists](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L279) | 維持 | `Long.valueOf(2).equals(sent) && other.program.call("receive", List.of()) == null` ／ `pool.tryReserve(20)` |
| [programSetsLevers](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L317) | 維持 | `a.programStatus() == AndroidProgram.P_ERROR && a.programLine() == 6 && a.programMessage().contains("not_lever")` ／ `h.getBlockState(at).getValue(net.minecraft.world.level.block.LeverBlock.POWERED)` |
| [programStopsOnUnknownFilters](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramCombatGameTests.java#L342) | 維持 | `a.programStatus() == AndroidProgram.P_ERROR && a.programLine() == 2 && a.programMessage().contains("bad_filter")` |

### AndroidProgramGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [programCarriesItemsBetweenNamedChests](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L82) | 維持 | `a.programStatus() == AndroidProgram.P_DONE` ／ `count(to, Items.IRON_INGOT) == 6 && count(from, Items.IRON_INGOT) == 4` |
| [programSplitsBulkCargoAcrossAvailableSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L102) | 維持 | 失敗時のメッセージ「収納の見積もりが2枠の合計と違う」 ／ `stack.is(Items.IRON_INGOT) && stack.getCount() == 64` |
| [cargoMergeKeepsPickupProvenanceAndOverflow](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L127) | 維持 | `source.getCount() == 35 && rest.getCount() == 8` ／ `bag.pickups(slots[0]) == 4` |
| [programMiningCannotClaimAReplacedBlock](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L142) | 維持 | `a.programStatus() == AndroidProgram.P_DONE` ／ `a.programLog().contains("False 0")` |
| [programStopsOnFarOrUnknownPlaces](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L164) | 維持 | `a.programStatus() == AndroidProgram.P_ERROR && a.programLine() == 2 && a.programMessage().contains("too_far")` ／ `b.programStatus() == AndroidProgram.P_ERROR && b.programLine() == 3 && b.programMessage().contains("no_point")` |
| [programMinesWithTheUpgrade](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L181) | 維持 | `guard.programStatus() == AndroidProgram.P_ERROR` ／ `guard.programMessage().equals("sTrue 1")` |
| [programRespectsContainerProtection](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L210) | 維持 | `a.programStatus() == AndroidProgram.P_DONE` ／ `a.programMessage().equals("s0 0 0") && count(from, Items.DIAMOND) == 5` |
| [stationNamesProgramPointsFromCards](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L239) | 維持 | 失敗時のメッセージ「場所の名前が違う: 」 ／ `station.items().isItemValid(AndroidStationBlockEntity.SLOT_PROGRAM, card)` |
| [messageCopyStopsAtItsItemLimit](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidProgramGameTests.java#L265) | 維持 | `AndroidProgram.copy(full) instanceof io.github.genichimaruo.singulo.android.program.Values.PList` ／ `fullText.equals(AndroidProgram.copy(fullText))` |

### AndroidRanchGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [cullingUsesTendableCountsAndEncounterOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidRanchGameTests.java#L22) | 維持 | `goal.selectRanchTarget(level, keepTwo, pen) == null` ／ `goal.selectRanchTarget(level, keepOne, pen) == null` |
| [breedingUsesLivingCountsAndOtherPartners](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidRanchGameTests.java#L49) | 維持 | `goal.selectRanchTarget(level, breed, pen) == null` ／ `goal.selectRanchTarget(level, wrongFeed, pen) == null` |

### AndroidRecipeReachabilityGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [allLoadedSinguloRecipesHaveAnAcquisitionPath](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidRecipeReachabilityGameTests.java#L38) | 維持 | `recipe instanceof CraftingRecipe \|\| recipe instanceof AbstractCookingRecipe \|\| recipe instanceof StonecutterRecipe` ／ `pending.isEmpty()` |

### AndroidStationMenuGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [publicStationRequiresExplicitProgramPermission](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationMenuGameTests.java#L29) | 維持 | `menu.stillValid(player) && menu.clickMenuButton(player, AndroidStationBlockEntity.BUTTON_MODE_FOLLOW)` ／ `!(menu.stillValid(player))` |
| [stationCoalescesRestartsAndChecksTheGuardLink](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationMenuGameTests.java#L70) | 維持 | `forced[0] == 0` ／ `!(station.manages(guard.getUUID()))` |
| [programCardKeepsSavedTextWithinItsComponentLimit](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationMenuGameTests.java#L111) | 維持 | `ProgramCardItem.source(card).equals(limit)` ／ `!(card.has(SinguloComponents.PROGRAM.get()))` |
| [programSaveStaysWithTheOpenStation](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationMenuGameTests.java#L126) | 維持 | `ProgramCardItem.source(station.items().getStackInSlot(slot)).equals("# first")` ／ `ProgramCardItem.source(replacement.items().getStackInSlot(slot)).isEmpty()` |
| [stationMenuShowsCurrentPrintCost](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationMenuGameTests.java#L155) | 維持 | `assertPrintCost(helper, server, client, 40000)` ／ `assertPrintCost(helper, server, client, 20000)` |

### AndroidStationRecoveryGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [guardTransfersEquipmentWithMobLootDisabled](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationRecoveryGameTests.java#L28) | 維持 | `assertRepairKits(helper, replacement)` ／ 失敗時のメッセージ「転送した装備が地面にも落ちた」 |
| [guardReprintsAtHomeAfterNetherDeath](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationRecoveryGameTests.java#L56) | 維持 | `traveller != null && traveller.level() == nether` ／ `station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).isEmpty()` |
| [legacyGuardLinksToNewStationAfterHomeRemoval](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidStationRecoveryGameTests.java#L100) | 維持 | `old.isRemoved() && old.getBlockPos().equals(replacement.getBlockPos())` ／ `replacement.manages(guard.getUUID()) && replacement.getBlockPos().equals(guard.home())` |

### AndroidUpgradeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [upgradeRulesAndKits](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L41) | 維持 | `up.canRaise(AndroidUpgrades.HEALTH, AndroidKind.BLADE)` ／ `AndroidStationBlockEntity.isKit(improved) && AndroidStationBlockEntity.isKit(collapsar)` |
| [benchRaisesOneLevel](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L73) | 維持 | `bench.working()` ／ 失敗時のメッセージ「4段目にコラプサー・インゴットが要らない」 |
| [benchSwapResetsProgress](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L117) | 維持 | `bench.progress() > 0` ／ `bench.progress() == 0` |
| [stationPrintsWithTheMatchingKit](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L139) | 維持 | `androids(h).isEmpty()` ／ `copy.upgradeTier() == 3` |
| [attackUpgradeScalesDamage](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L184) | 維持 | `Math.abs(before - pig.getHealth() - 4 * 1.3F) < 0.01` |
| [weaponModificationsScaleEachKind](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L209) | 維持 | `kind.weaponLevels >= 2 && kind.weaponLevels <= 3` ／ `copy.weaponLevel() == 3 && copy.shots() == 3` |
| [katanaFollowUpCuts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L242) | 維持 | `k.cutAlong(h.getLevel(), from, to) == 1` ／ `loss[1] - loss[0] > 2 * KatanaAndroid.IAI_FOLLOW_DAMAGE * 0.9F` |
| [portablePrinterNeedsTheMatchingKit](../../src/gameTest/java/io/github/genichimaruo/singulo/android/AndroidUpgradeGameTests.java#L269) | 維持 | `PortableAndroidPrinterItem.kits(printer, 0) == 0` ／ `PortableAndroidPrinterItem.upgrades(printer, 0).health() == 1` |

### ChargerGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [tiersGrowInCapacitySpeedAndReach](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ChargerGameTests.java#L23) | 維持 | `tiers[0] == AndroidChargerItem.Tier.MK1 && tiers[1] == AndroidChargerItem.Tier.MK2 && tiers[2] == AndroidChargerItem.Tier.MK3` ／ `AndroidChargerItem.energy(mk3).getMaxEnergyStored() == AndroidChargerItem.Tier.MK3.capacity` |
| [ownerUsesTheBestCharger](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ChargerGameTests.java#L43) | 維持 | `AndroidChargerItem.find(player) == mk2` |
| [mk3TopsUpLowAndroidsWithoutCreatingPower](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ChargerGameTests.java#L60) | 維持 | `helped == 1 && gained > 0` ／ `low.state() == RuinAndroid.STATE_IDLE` |
| [wirelessChargeStopsAtFull](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ChargerGameTests.java#L90) | 維持 | `a.charge() == a.maxCharge()` ／ `spent <= RuinAndroid.CHARGER_FE_PER_TICK` |

### KatanaGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [pairInspectsAndExchangesNods](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L53) | 維持 | `rouge.state() == KatanaAndroid.STATE_MAINTENANCE && gun.gesture() == GunnerAndroid.GESTURE_INSPECT` ／ `rouge.gesture() == RuinAndroid.GESTURE_NOD && gun.gesture() == RuinAndroid.GESTURE_NOD` |
| [crossAimWaitsUntilRougeSheathes](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L70) | 維持 | `gun.covering(rouge)` ／ `foe.getHealth() <= 160` |
| [katanaIsHiddenLikeGunner](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L127) | 維持 | `AndroidKind.KATANA.origin == AndroidKind.Origin.HIDDEN` ／ `new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(AndroidKind.KATANA.memoryId()))).getRarity() == Rarity.EPIC` |
| [katanaHasBuiltInPackAndCostsMore](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L144) | 維持 | `k.builtInPack() && k.packOpen() && !blade.packOpen()` ／ `s.printFe() == AndroidStationBlockEntity.PRINT_FE * 3` |
| [iaiCutsAlongPathThenReleases](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L169) | 維持 | `to.z > first.getZ() + 1` ／ `k.markedCount() == 0` |
| [iaiStopsBeforeWall](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L193) | 維持 | `to.z < helper.absoluteVec(new Vec3(0, 0, 9)).z` |
| [katanaCutsAtThreeAndStepsFromTen](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L208) | 維持 | `k.state() == KatanaAndroid.STATE_CUT && near.getHealth() < 200` ／ `k.distanceTo(covered) < KatanaAndroid.STEP_REACH && !k.hasLineOfSight(covered) && covered.getHealth() == 200` |
| [katanaIaiHitsFromFourteenBlocks](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L242) | 維持 | `k.state() == KatanaAndroid.STATE_IAI_STANCE` ／ `k.state() == KatanaAndroid.STATE_IAI_ZANSHIN && k.stateTicks >= KatanaAndroid.IAI_RELEASE && !k.markedForTest(foe) && foe.getHealth() < 185` |
| [katanaSheathesWhenCalm](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L269) | 維持 | `!(k.drawn())` ／ `seen.contains(KatanaAndroid.STATE_SHEATHE)` |
| [katanaMaintainsItsBladeWhileIdle](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L283) | 維持 | `k.state() == KatanaAndroid.STATE_MAINTENANCE && k.stateTicks < KatanaAndroid.MAINTENANCE_DRAW` ／ `k.charge() == charge && k.state() == RuinAndroid.STATE_IDLE && !k.drawn()` |
| [katanaInterruptsMaintenanceForMovementAndCombat](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L310) | 維持 | `k.state() == RuinAndroid.STATE_IDLE && !k.drawn()` ／ `foe[0].getHealth() < 200` |
| [katanaFinishesDrawAndSheatheWhenTargetChanges](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L341) | 維持 | `k.state() == KatanaAndroid.STATE_DRAW && !k.drawn()` ／ `k.state() == RuinAndroid.STATE_IDLE && !k.drawn()` |
| [katanaSalutesAfterLastKillAndReengages](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L369) | 維持 | `!(first.isAlive())` ／ `newcomer[0].getHealth() < 200` |
| [katanaSalutesWithDrawnIaiBlade](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L410) | 維持 | `!(s == KatanaAndroid.STATE_VICTORY)` ／ `salutes[0] == 1` |
| [katanaReengagesAfterIaiPassKill](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L453) | 維持 | `k.state() == KatanaAndroid.STATE_IAI_FLASH && !first.isAlive()` ／ `newcomer[0].getHealth() < 200 && k.drawn()` |
| [katanaSheathesNormallyWhenIaiLeavesOpponent](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L482) | 維持 | `!(k.state() == KatanaAndroid.STATE_VICTORY \|\| k.state() == KatanaAndroid.STATE_IAI_VICTORY)` ／ `k.state() == KatanaAndroid.STATE_IDLE && k.drawn()` |
| [katanaFightsAndUsesIai](../../src/gameTest/java/io/github/genichimaruo/singulo/android/KatanaGameTests.java#L510) | 維持 | `seen.contains(KatanaAndroid.STATE_DRAW)` ／ `target.getHealth() < 200` |

### PortablePrinterStorageGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [printerKeepsSurplusAfterChangingMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/android/PortablePrinterStorageGameTests.java#L29) | 維持 | `storage != null && storage.receiveEnergy(Integer.MAX_VALUE, false) == 240000` ／ `storage.receiveEnergy(Integer.MAX_VALUE, false) == 80000` |
| [printerMenuTracksRefillAndSkipsDismantlingGuards](../../src/gameTest/java/io/github/genichimaruo/singulo/android/PortablePrinterStorageGameTests.java#L47) | 維持 | `guard.inventory().getItem(RuinAndroid.SLOT_REPAIR).getCount() == 4` ／ 失敗時のメッセージ「Repair stock went to a dismantling guard」 |
| [printerMenuLocksItsOffhandStack](../../src/gameTest/java/io/github/genichimaruo/singulo/android/PortablePrinterStorageGameTests.java#L77) | 維持 | `player.getOffhandItem() == opened && player.getInventory().getItem(9) == other` ／ 失敗時のメッセージ「An invalid menu altered a printer」 |

### ProgramTickBudgetGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [programTickBudgetRotatesAndResetsAfterIdle](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ProgramTickBudgetGameTests.java#L14) | 維持 | `admitted == limit` ／ `budget.tryAcquire(visits.length + 5)` |

### ShiftGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [shiftKindAndStrengths](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L71) | 維持 | `!(Set.of(AndroidKind.ruinKinds()).contains(AndroidKind.SHIFT))` ／ `s.workTicks(30) == 20` |
| [formFollowsRange](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L96) | 維持 | `ShiftAndroid.formFor(2) == ShiftAndroid.FORM_BLADE` ／ `copy.form() == ShiftAndroid.FORM_CANNON` |
| [slashSweepsTheFront](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L112) | 維持 | `front.getHealth() < 200 && side.getHealth() < 200` ／ `hits == 2` |
| [thrustPiercesALine](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L129) | 維持 | `near.getHealth() < 200 && far.getHealth() < 200` ／ `walled.getHealth() == 200` |
| [shotNeedsAClearLine](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L150) | 維持 | `s.shoot(helper.getLevel(), open, ShiftAndroid.SHOT_DAMAGE) && open.getHealth() < 200` ／ `walled.getHealth() == 200` |
| [combatShiftsFormsAndReachesSanpen](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L169) | 維持 | `seen[0] && seen[1] && seen[2]` ／ `s.state() != ShiftAndroid.STATE_SHIFT && ShiftAndroid.combat(s.state())` |
| [approachesForTheLastAffordableSlash](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L196) | 維持 | `target.getHealth() < 200 && s.form() == ShiftAndroid.FORM_BLADE` ／ `!s.active()` |
| [holdsCannonUntilLastFlashExpires](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L213) | 維持 | `s.state() == ShiftAndroid.STATE_SHOT && s.form() == ShiftAndroid.FORM_CANNON` ／ `s.lineFlash() == 0 && !s.active()` |
| [hangarFirstCacheHoldsTheShiftMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L238) | 維持 | `memoryCount == 1 && !kit.isEmpty()` ／ `station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).isEmpty()` |
| [awakenedNineTailsSometimesLeavesTheMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/android/ShiftGameTests.java#L281) | 維持 | `!(boss.dropShiftMemory(NineTails.SHIFT_MEMORY_CHANCE))` ／ `drops.size() == 1 && drops.get(0).getItem().getCount() == 1` |

### SparkGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [sparkIsHiddenLikeCielAndRouge](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L81) | 維持 | `AndroidKind.SPARK.origin == AndroidKind.Origin.HIDDEN` ／ `new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(AndroidKind.SPARK.memoryId()))).getRarity() == Rarity.EPIC` |
| [sparkHasRareStrengths](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L98) | 維持 | `s.builtInPack()` ／ `s.workTicks(30) == 20` |
| [arcChainsAcrossNearbyFoes](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L110) | 維持 | `hits == 2` ／ `s.arcPath().size() == 3` |
| [palmStrikesAndPushesBack](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L131) | 維持 | `hits == 1` ／ `front.getDeltaMovement().z > 0.3` |
| [fieldWearsDownAndSlowsFoesInside](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L146) | 維持 | `inside.getHealth() <= 200 - SparkAndroid.FIELD_DAMAGE * 2` ／ `s.fieldLeft() == 0` |
| [tenraiStrikesEveryVisibleFoeInRange](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L165) | 維持 | `hits == 3` ／ `s.boltTargets().size() == 3` |
| [combatReachesArcAndTenrai](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L187) | 維持 | `released == (s.stateTicks > SparkAndroid.STRIKE_HIT)` ／ `s.state() == SparkAndroid.STATE_ARC \|\| s.arcFlash() > 0` |
| [supplySharesPowerWithoutCreatingIt](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L215) | 維持 | `given > 0` ／ `s.supply(helper.getLevel()) == 0` |
| [boostShortensCielsRailCharge](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L239) | 維持 | `gun.boosted() && gun.boostedBy(s)` ／ `s.charge() < before` |
| [chargeEmpowersRougesDelayedCut](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L263) | 維持 | `rouge.sparkChargedBy(s)` ／ `afterPass - foe.getHealth() >= KatanaAndroid.IAI_DAMAGE + SparkAndroid.BLADE_BONUS - 0.01F` |
| [leviathanLeavesSparkMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/android/SparkGameTests.java#L288) | 維持 | `ErgosphereLeviathan.awardsSparkMemory(0.2499F)` ／ `AndroidStationBlockEntity.memoryKind(item.getItem()) == AndroidKind.SPARK` |

### WeaponModuleGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [moduleSlotMirrorsMainHand](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L65) | 維持 | `s.getItemBySlot(EquipmentSlot.MAINHAND).is(amp.getItem())` ／ `s.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty() && s.weaponModule() == null` |
| [amplifierMultipliesAndAddsSharpness](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L80) | 維持 | `Math.abs(plain - PALM * 1.6F) < EPS` ／ `sharpened > plain + 2.9F` |
| [heavyFavoursFinishingMoves](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L95) | 維持 | `Math.abs(palm(helper, s, z) - PALM) < EPS` ／ `Math.abs(before - z.getHealth() - SparkAndroid.TENRAI_DAMAGE * 2.2F) < EPS` |
| [specialisedModulesApplyTheirEffects](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L108) | 維持 | `Math.abs(s.getHealth() - (10 + dealt * 0.1F)) < EPS` ／ `pierced > blocked + 0.5F` |
| [wardenAndRapidModifiers](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L129) | 維持 | `AndroidWeaponModules.modifier(AndroidWeaponModuleItem.Kind.WARDEN, RuinAndroid.STATE_IDLE, boss) == 1.8F` ／ `!(s.rapidCooldown())` |
| [wardenModuleLetsOnlyItsGuardFightBosses](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L153) | 維持 | `!(s.bossHunter() \|\| s.hostile(boss) \|\| RuinAndroid.canHit(true, s, boss))` ／ `boss.getTarget() != s` |
| [stationFitsWeaponModuleOnPrint](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L173) | 維持 | `station.items().isItemValid(AndroidStationBlockEntity.SLOT_WEAPON, amp)` ／ 失敗時のメッセージ「印刷したアンドロイドに積まない」 |
| [portablePrinterFitsWeaponModulePerUnit](../../src/gameTest/java/io/github/genichimaruo/singulo/android/WeaponModuleGameTests.java#L192) | 維持 | `items.size() == 15` ／ 失敗時のメッセージ「Mk1 の武装モジュールが Mk2 の1組目の枠へ移らない」 |

### ProgramMemoryGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [programsShareTheirServerMemoryAllowance](../../src/gameTest/java/io/github/genichimaruo/singulo/android/program/ProgramMemoryGameTests.java#L15) | 維持 | `server.reserved() == image` ／ `restarted.line() == 2` |
| [programChargesRetainedValuesAcrossWaitAndReturn](../../src/gameTest/java/io/github/genichimaruo/singulo/android/program/ProgramMemoryGameTests.java#L57) | 維持 | `shared.run(pause, 100) == Vm.State.WAITING` ／ `Boolean.TRUE.equals(Values.binary(Values.EQ, 7L, 7L, work)) && work.extraSteps() == 0` |

### AndroidBucketCraftingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [preloadedWorkerCraftsWithNoExternalStorage](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidBucketCraftingGameTests.java#L60) | 維持 | `original.materials().getFirst().sample().is(Items.LAVA_BUCKET)` ／ `worker.tankAmount(lava) == 1125 && worker.tankAmount(water) == 375` |
| [realBucketAndTankOrderReturnsExactlyOneEmptyBucket](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidBucketCraftingGameTests.java#L147) | 維持 | `!shortPlan.ok() && ItemCount.get(shortPlan.missing, lava) == 1 && tank.receiveTank().getFluidAmount() == 999` ／ `console.orders().isEmpty() && chest.countItem(Items.OBSIDIAN) == 0` |
| [producedFluidBlocksDependentCraftUntilReady](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidBucketCraftingGameTests.java#L208) | 維持 | `plan.ok() && plan.steps.size() == 2` ／ `order.steps.get(1).after.equals(List.of(0))` |
| [bothOnboardTanksShareOneBalance](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidBucketCraftingGameTests.java#L223) | 維持 | `worker.tankFluids().size() == 2 && worker.personalLiquid(sample) == capacity + 1000L && worker.carryEmpty()` ／ 失敗時のメッセージ「Return moved fluid belonging to the worker」 |
| [failedCraftKeepsLiquidAndRetryConsumesItOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidBucketCraftingGameTests.java#L248) | 維持 | `!(boolean)craft.invoke(goal, level, null, null, at, recipe) && worker.tankAmount(fluid) == 999` ／ 失敗時のメッセージ「A changed recipe output consumed its physical inputs」 |

### AndroidEndpointApiGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [workshopOrderRunsAProcedureWithoutPatternInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L84) | 維持 | `receipt.state() == State.RUNNING` ／ `barrel.getItem(0).isEmpty() && ItemStack.matches(target, endpoint.delivery.getStackInSlot(0))` |
| [workshopOrderElectrolyzesEndpointWaterAndDeliversMeasuredGas](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L110) | 維持 | 失敗時のメッセージ「Preview did not preserve mB units or changed the input tank」 ／ 失敗時のメッセージ「Fluid type or mB balance changed」 |
| [addonWorkshopDiscoveryAndPreviewRespectOwnershipAndReservations](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L160) | 維持 | `AndroidWorkshops.isLocationCard(card) && AndroidWorkshops.readLocationCard(card).isEmpty()` ／ 失敗時のメッセージ「Discovery loaded a distant chunk」 |
| [fluidNetworkEndpointsShareStockAndRejectReplacements](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L201) | 維持 | `ItemCount.get(console.stock(), water) == 700` ／ `ItemCount.get(console.stock(), water) == 0` |
| [endpointLinksRequireOwnerRangeAndLoadedConsole](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L227) | 維持 | `AndroidWorkEndpoints.link(h.getLevel(), c.getBlockPos(), c.owner(), e.getBlockPos(), Direction.DOWN) == AndroidWorkEndpoints.Result.REJECTED` ／ 失敗時のメッセージ「Unlink failed」 |
| [linkPersistsAndReplacementCannotInheritSupply](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L249) | 維持 | `link(h, c) == AndroidWorkEndpoints.Result.LINKED` ／ `c.storagesAt(replacement.getBlockPos(), new java.util.HashSet<>()).isEmpty()` |
| [endpointOrderPinsIdentityAndReplaysWithoutDuplication](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L259) | 維持 | `receipt.state() == State.RUNNING` ／ `submit(h, c, UUID.randomUUID()).state() == State.REJECTED` |
| [endpointApiRejectsOffThreadCalls](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L272) | 維持 | `rejected` |
| [actualEndpointCraftWaitsForSpaceAndDeliversExactlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L281) | 維持 | `first.state() == State.RUNNING` ／ `submit(h, c, id).state() == State.COMPLETED && c.orders().isEmpty()` |
| [restrictedSourceNeverUsesSharedStockAndRejectsMultistage](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L300) | 維持 | `denied.state() == State.REJECTED && c.orders().isEmpty()` ／ `c.orders().getFirst().held.stream().allMatch((v)->v.point.equals(e.getBlockPos()))` |
| [itemOnlySourceDoesNotUseSharedLava](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L313) | 維持 | `denied.state() == State.REJECTED && console.orders().isEmpty()` ／ `accepted.state() == State.RUNNING && console.orders().getFirst().steps.getFirst().recipe.tankBuckets() == 0 && tank.receiveTank().getFluidAmount() == 1000` |
| [restrictedSourcePersistsAndIsPartOfRequestFingerprint](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L338) | 維持 | `first.state() == State.RUNNING` ／ `replacement.supply.getStackInSlot(0).getCount() == 8 && worker.carryEmpty()` |
| [malformedSourceAndDestinationNeverBecomeUnrestricted](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L357) | 維持 | `first.state() == State.RUNNING` ／ `ExternalOrderLedger.load(receiptTag, registries) == null` |
| [savedWorkerReferencesRespectSelection](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L379) | 維持 | `fabricator.alive() == 1` ／ `ExternalOrderLedger.load(receipt, registries) == null` |
| [savedWorkInventoriesKeepTheirLayouts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L412) | 維持 | `bench.buffer().getSlots() == last + 1 && bench.buffer().getStackInSlot(last).getCount() == 3` ／ `console.permit().getSlots() == 1 && console.permit().getStackInSlot(0).is(permit)` |
| [fullCarryDoesNotExtractFromNonReturnableEndpoint](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEndpointApiGameTests.java#L437) | 維持 | `first.state() == State.RUNNING` ／ `worker.inventory().getItem(slot).is(Items.COBBLESTONE) && worker.inventory().getItem(slot).getCount() == 64` |

### AndroidEscrowOrderGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [escrowNeverUsesSharedStockAndRejectionTransfersNothing](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L42) | 維持 | `!denied.acceptedNow() && denied.receipt().state() == State.REJECTED` ／ `AndroidEscrows.claim(h.getLevel(), c.owner(), id, false, 0, 1, false).isEmpty()` |
| [replayIsIdempotentAndChangedOfferIsRejected](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L59) | 維持 | `first.acceptedNow()` ／ `count(AndroidEscrows.snapshot(h.getLevel(), c.owner(), id).materials(), Items.OAK_LOG) == 1` |
| [twoEqualOutputsHaveSeparateWorkersAndCustody](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L71) | 維持 | `a.acceptedNow() && b.acceptedNow()` ／ 失敗時のメッセージ「Orders shared custody」 |
| [cancelledFetchedCargoReturnsOnlyActualItemsAndStaleLeaseCannotFetch](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L82) | 維持 | `accepted.acceptedNow()` ／ `AndroidEscrows.claim(h.getLevel(), c.owner(), id, false, 0, 64, false).isEmpty()` |
| [consoleReplacementDoesNotOwnOldEscrow](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L102) | 維持 | `accepted.acceptedNow()` ／ `count(AndroidEscrows.snapshot(h.getLevel(), owner, id).materials(), Items.OAK_LOG) == 1 && replacement.orders().isEmpty()` |
| [consoleAndWorkerBindingSurviveSaveRestore](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L113) | 維持 | `accepted.acceptedNow()` ／ `!offer(h, c, id, 1).acceptedNow() && c.orders().size() == 1` |
| [actualWorkerCraftsPrivateProductsAndOwnerReclaimsExactlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L122) | 維持 | `accepted.acceptedNow()` ／ `AndroidEscrows.acknowledge(h.getLevel(), c.owner(), id)` |
| [actualWorkerCraftsPrivateChainInOneRequest](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L137) | 維持 | `accepted.acceptedNow()` ／ `shared.getItem(0).getCount() == 32 && c.outbox().isEmpty()` |
| [machineEscrowRejectsBeforeTakingPrivateInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L171) | 維持 | 失敗時のメッセージ「Machine offer took ownership」 ／ `offer(h, c, id, 1).acceptedNow()` |
| [machineEscrowCannotClaimPreexistingProducts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L184) | 維持 | 失敗時のメッセージ「Machine recipe discovery was removed」 ／ 失敗時のメッセージ「Foreign output became claimable」 |
| [machineEscrowRejectsProcessingHiddenInsideCraftingChain](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L199) | 維持 | 失敗時のメッセージ「Crafting target bypassed machine restriction」 ／ `c.orders().isEmpty() && furnace.getItem(0).isEmpty() && AndroidEscrows.snapshot(h.getLevel(), c.owner(), id).phase() == AndroidEscrows.Phase.UNKNOWN` |
| [restoredEscrowMachineJobCannotTouchMachine](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L213) | 維持 | `accepted.acceptedNow()` ／ `furnace.getItem(0).isEmpty() && furnace.getItem(1).getCount() == 8 && furnace.getItem(2).getCount() == 2` |
| [privateCustodyKeepsFluidAmounts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L243) | 維持 | `AndroidEscrows.fluidOf(water).getAmount() == 1500` ／ `AndroidEscrows.fluidOf(rest).getAmount() == 200` |
| [workerEntitySaveRetainsRequestOwnerAndOriginalDimension](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L272) | 維持 | `accepted.acceptedNow()` ／ `c.getBlockPos().equals(restored.workConsole()) && restored.workOrder() == accepted.receipt().orderId()` |
| [workerDeathRecoversPrivateCargoWithoutDroppingIt](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L284) | 維持 | `accepted.acceptedNow()` ／ 失敗時のメッセージ「Death refund not exactly once」 |
| [unknownOwnerDeathPreservesCargoOnlyInForensicQuarantine](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L298) | 維持 | `accepted.acceptedNow()` ／ 失敗時のメッセージ「Quarantined material also dropped」 |
| [mismatchedOwnerRecoveryQuarantinesFluidAndClearsWorkerTanks](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L339) | 維持 | `accepted.acceptedNow()` ／ `AndroidEscrows.claim(h.getLevel(), wrongOwner, id, false, 0, 1200, false).isEmpty()` |
| [failureAfterCustodyBindingReturnsAcceptedRecoverableFailure](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowOrderGameTests.java#L376) | 維持 | `failing.injected` ／ `AndroidEscrows.acknowledge(h.getLevel(), owner, id)` |

### AndroidEscrowStorageGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [physicalCustodyStableSlotsAndOwnerRefund](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L15) | 維持 | `d.inputs(e).get(0).getCount() == 8` ／ `d.claim(owner, id, false, 0, 64).getCount() == 8 && d.acknowledge(owner, id)` |
| [escrowRoundtripAndMalformedRecordQuarantine](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L26) | 維持 | `loaded.inputs(loaded.find(id)).get(0).getCount() == 2` ／ `bad.save(new CompoundTag(), h.getLevel().registryAccess()).getList("records", Tag.TAG_COMPOUND).getCompound(0).equals(raw)` |
| [productsRespectSlotsAndSimulation](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L35) | 維持 | `handler.insertItem(0, new ItemStack(Items.STICK, 70), true).getCount() == 6 && d.products(e).isEmpty()` ／ `d.claim(owner, id, true, 0, 64).getCount() == 64 && d.claim(owner, id, true, 0, 64).isEmpty()` |
| [emergencyQuarantineRetainsCargoAcrossRepeatedSaves](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L42) | 維持 | `d.quarantineCargo(id, owner, UUID.randomUUID(), List.of(new ItemStack(Items.DIAMOND, 7)))` ／ `d.claim(owner, id, true, 0, 64).isEmpty()` |
| [returnCargoGrowsWithoutDiscardAndStaleHandlersStop](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L51) | 維持 | `d.returnCargo(e, new ItemStack(Items.DIAMOND, 128)).isEmpty()` ／ `d.acknowledge(owner, id) && handler.insertItem(0, new ItemStack(Items.DIAMOND), false).getCount() == 1` |
| [duplicateMalformedRecordBlocksOriginalCustody](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L61) | 維持 | `loaded.isKnown(id) && loaded.find(id) == null && loaded.claim(owner, id, true, 0, 64).isEmpty()` ／ `loaded.save(new CompoundTag(), h.getLevel().registryAccess()).getList("records", Tag.TAG_COMPOUND).size() == 2` |
| [unknownOwnerCargoAndWorkerFingerprintPersist](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L71) | 維持 | `d.quarantineCargo(id, null, UUID.randomUUID(), List.of(new ItemStack(Items.DIAMOND, 2)))` ／ `AndroidEscrowData.load(saved, h.getLevel().registryAccess()).find(id) == null` |
| [fluidClaimsSimulateTheSameMilliBucketsAsExecution](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L83) | 維持 | `AndroidEscrows.claim(h.getLevel(), owner, id, false, 0, 100, true).isEmpty()` ／ `AndroidEscrows.acknowledge(h.getLevel(), owner, id)` |
| [fluidCustodySplitsOverflowAndPreservesItAcrossSave](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L106) | 維持 | `d.returnCargo(e, FluidSamples.of(new FluidStack(Fluids.WATER, 200))).isEmpty()` ／ `d.acknowledge(owner, id)` |
| [fluidDrainsAggregateMatchingSlotsWithoutChangingSimulation](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidEscrowStorageGameTests.java#L133) | 維持 | `handler.drain(new FluidStack(Fluids.WATER, 800), FluidAction.SIMULATE).getAmount() == 800` ／ `handler.drain(new FluidStack(Fluids.WATER, 500), FluidAction.EXECUTE).isEmpty()` |

### AndroidItemSupplyGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [consoleStockKeepsComponentVariantsInSourceOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidItemSupplyGameTests.java#L30) | 維持 | `stock.size() == 4` ／ `stock.get(2).matches(largerSample) && stock.get(2).count == 1 && stock.get(3).matches(water) && stock.get(3).count == 1` |
| [sharedMachineSlotIsReservedAndCollectedThroughItsOutputFace](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidItemSupplyGameTests.java#L72) | 維持 | `ItemCount.get(console.stock(), ingot) == 0 && !console.plan(ingot, 1).ok()` ／ 失敗時のメッセージ「Pickup did not move the physical ingots and clear their reservation」 |

### AndroidLiquidSupplyGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [sharedTankFacesAndReservations](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidLiquidSupplyGameTests.java#L40) | 維持 | `LiquidStores.at(h.getLevel(), console.getBlockPos()).amount(lava) == 0` ／ `android.liquidAmount(lava) == 2000 && ItemCount.get(console.stock(), lava) == 0` |

### AndroidMachineCycleGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [recordedCardsCompleteEveryStandardMachineCycle](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineCycleGameTests.java#L34) | 維持 | `!recipes.isEmpty()` ／ `failures.isEmpty()` |

### AndroidMachineProcessingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [partlyFedMachineKeepsCraftsSeparateFromOutputItems](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L58) | 維持 | `step.inProgress == 0 && step.remaining() == 3 && step.parked == 3 && step.parkedOut == 12` ／ `step.done == 3 && step.parked == 0 && step.parkedOut == 0 && step.remaining() == 3` |
| [upgradedCompactorPreservesThreeSlotSaves](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L76) | 維持 | `machine.items().getStackInSlot(3).isEmpty()` ／ `ItemStack.matches(items.get(i), machine.items().getStackInSlot(i < 3 ? i : i + 1))` |
| [androidSuppliesTwoToolsAndCombinesRemainingCatalystLife](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L102) | 維持 | `c.encode()` ／ `recovered` |
| [androidRecordsAndRoutesEveryMachineRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L142) | 補強・空のレシピ一覧を拒否 | `!recipes.isEmpty()` ／ `checked.size() == recipes.size()` |
| [androidCompletesEveryTidalSpindleRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L240) | 維持 | `runSpecialCycles` 内 `recipes.size() >= minimumRecipes` ／ `runSpecialCycles` 内 `output.get().isEmpty() && Arrays.stream(worker.carrySlots()).anyMatch((slot)->ItemStack.matches(worker.inventory().getItem(slot), recipe.result()))` |
| [androidCompletesEveryJetForgeRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L251) | 維持 | `runSpecialCycles` 内 `recipes.size() >= minimumRecipes` ／ `runSpecialCycles` 内 `output.get().isEmpty() && Arrays.stream(worker.carrySlots()).anyMatch((slot)->ItemStack.matches(worker.inventory().getItem(slot), recipe.result()))` |
| [androidFiresEverySinguloFurnaceRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L302) | 維持 | `c.encode()` ／ `checked > 0` |
| [androidRefuelsFurnaceWithRecordedLavaBucketAndRecoversContainer](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L336) | 維持 | `card != null && card.fuel().is(Items.LAVA_BUCKET) && menu.getCarried().is(Items.LAVA_BUCKET)` ／ `drying.worker().inventory().countItem(Items.SPONGE) == 1 && drying.worker().inventory().countItem(Items.WATER_BUCKET) == 1` |
| [procedureCoordinatesRequireTheirRecordedDimension](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L416) | 維持 | `console.addStep() == null && console.encode()` ／ `console.order(order.id) == null` |
| [androidFillsTwoPrecisionBoardsFromOneRecordedOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L470) | 維持 | `console.encode()` ／ `chest.countItem(in.item.getItem()) + worker.inventory().countItem(in.item.getItem()) == 0` |
| [androidKeepsItsMaterialsWhenThePrecisionBoardIsOccupiedOrAnInputIsMissing](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L517) | 維持 | `console.encode()` ／ `recipe.assemblyPlan(machine.assemblyInputs()) != null && work.worker().carryEmpty()` |
| [preBoardAndroidPartialInsertionCannotDebitTheSameAssemblyAgain](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L553) | 維持 | `console.encode()` ／ `work.worker().inventory().countItem(in.item.getItem()) == in.count` |
| [androidRestoresItsMissingToolAndReusesItOnTheSameMachine](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L589) | 維持 | `c.encode()` ／ `state.used() == 2 && state.repairs() == 1` |
| [androidFreezesLavaAndWaterUsingSuppliedNitrogen](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L643) | 維持 | `c.encode()` ／ `tower.automationFluids().getFluidInTank(i).isEmpty()` |
| [androidCollectsBothElectrolysisProductsOnSeparateFaces](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L673) | 維持 | `c.encode()` ／ `a.liquidAmount(out) == FluidSamples.amount(out)` |
| [androidPrintsRequestedFoodFromOverlappingIngredients](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidMachineProcessingGameTests.java#L701) | 維持 | `printer.selected() == food.ordinal()` |

### AndroidOrderApiGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [ownerCountsAndDestinationsAreChecked](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L30) | 維持 | `denied.state() == State.REJECTED` ／ `c.orders().isEmpty()` |
| [replayCreatesExactlyOneOrderAndRejectsConflicts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L39) | 維持 | `first.state() == State.RUNNING` ／ `!AndroidOrders.acknowledge(h.getLevel(), c.getBlockPos(), c.owner(), id)` |
| [cancelIsExplicitPersistentAndAcknowledged](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L47) | 維持 | `submit(h, id, 8).state() == State.RUNNING` ／ `AndroidOrders.acknowledge(h.getLevel(), c.getBlockPos(), c.owner(), id) && status(h, id).state() == State.UNKNOWN` |
| [runningReceiptSurvivesReloadWithoutDuplicatingWork](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L58) | 維持 | `first.state() == State.RUNNING` ／ `again.state() == State.RUNNING && again.orderId() == first.orderId() && c.orders().size() == 1` |
| [missingOrderNeverMeansCompleted](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L65) | 維持 | `status(h, id).state() == State.FAILED` ／ `AndroidOrders.status(h.getLevel(), c.getBlockPos().above(), c.owner(), id).state() == State.UNAVAILABLE` |
| [terminalHistoryIsBoundedAndNotSilentlyEvicted](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L73) | 維持 | `rejected.state() == State.REJECTED && rejected.reason().startsWith("receipt_limit")` ／ `submit(h, UUID.randomUUID(), 8).state() == State.RUNNING` |
| [apiRejectsOffThreadCallsBeforeWorldAccess](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L87) | 維持 | `rejected` |
| [snapshotIsOwnerOnlyAndDetached](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L96) | 維持 | `snap.state() == AndroidOrders.SnapshotState.AVAILABLE && snap.activeCount() == 1 && snap.historyCount() == 0` ／ `copy.receipts().size() == 1` |
| [snapshotCapacityIncludesOtherOwnersWithoutExposingReceipts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L116) | 維持 | `snap.receipts().size() == 1 && snap.historyCount() == 1 && snap.remainingReceiptCapacity() == 0` ／ `AndroidOrders.snapshot(h.getLevel(), c.getBlockPos(), c.owner()).remainingReceiptCapacity() == 1` |
| [snapshotMissingOrderIsReadOnlyFailure](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L129) | 維持 | `snap.activeCount() == 0 && snap.historyCount() == 1 && snap.receipts().getFirst().state() == State.FAILED` ／ `before.equals(c.saveWithoutMetadata(h.getLevel().registryAccess()))` |
| [snapshotUnavailableAndThreadConstraints](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L138) | 維持 | `missing.state() == AndroidOrders.SnapshotState.UNAVAILABLE && missing.receipts().isEmpty() && missing.remainingReceiptCapacity() == 0` ／ `rejected` |
| [actualCraftAndDeliveryProducesPersistentCompletion](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidOrderApiGameTests.java#L153) | 維持 | `submit(h, id, 8).state() == State.RUNNING` ／ `status(h, id).state() == State.COMPLETED && submit(h, id, 8).state() == State.COMPLETED` |

### AndroidRecipeApiGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [recipeAccessRequiresOwnerAndAvailableConsole](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidRecipeApiGameTests.java#L20) | 維持 | `ok.state() == AndroidOrders.SnapshotState.AVAILABLE && ok.recipes().isEmpty()` ／ `missing.state() == AndroidOrders.SnapshotState.UNAVAILABLE` |
| [recipeValuesDefensivelyCopyStacksAndPositions](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidRecipeApiGameTests.java#L34) | 維持 | 失敗時のメッセージ「Snapshot leaked mutable state」 ／ `rejected` |
| [linkedRecipeIsExportedWithoutExposingInternalStacks](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidRecipeApiGameTests.java#L49) | 維持 | `snapshot.recipes().size() == 1` ／ `archive.materials().stream().anyMatch((material)->material.sample().is(log) && material.count() == 1 && material.toolUsesPerCraft() > 0)` |

### AndroidWormholeOrderGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [manufacturesMatchedPairs](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/AndroidWormholeOrderGameTests.java#L41) | 維持 | `!orphanPlan.ok()` ／ `chest.countItem(item("exotic_matter", 1).getItem()) == 0 && chest.countItem(item("wormhole_mouth_casing", 1).getItem()) == 0` |

### DroneAutomationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidStockExcludesOutboundCargoAndSealedCrates](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/DroneAutomationGameTests.java#L29) | 維持 | `stock.size() == 1 && stock.get(0).item.is(Items.IRON_INGOT) && stock.get(0).count == 7` ／ `console.stock().get(0).count == 7` |
| [androidDeliveryKeepsOverflowUntilDroneCargoHasSpace](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/DroneAutomationGameTests.java#L53) | 維持 | `delivery.insert(new ItemStack(Items.IRON_INGOT, 40)).isEmpty()` ／ `box.isEmpty() && port.items().getStackInSlot(DronePortBlockEntity.SLOT_CARGO + 1).getCount() == 26` |
| [emptyCrateRecoveryHonorsFacesSimulationAndReload](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/DroneAutomationGameTests.java#L77) | 維持 | `view.getStackInSlot(0).isEmpty()` ／ `restored.androidItems(Direction.EAST).extractItem(0, 16, true).isEmpty()` |
| [crateAutoEjectDoesNotEnableCargoAutoEject](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/DroneAutomationGameTests.java#L97) | 維持 | `port.items().getStackInSlot(0).getCount() == 6` ／ `port.items().getStackInSlot(DronePortBlockEntity.SLOT_RECEIVE).getCount() == 7` |

### LiquidStoresOverflowGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [largeMultipleTanks](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/LiquidStoresOverflowGameTests.java#L18) | 維持 | `stores.amount(sample) == 3000000000L` ／ `stores.amount(sample) == Integer.MAX_VALUE` |

### OptimizationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [consoleShowsOutstandingTargetsAndIntermediateProducts](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/OptimizationGameTests.java#L23) | 維持 | `entries.size() == 4` ／ `row.getLong("making") == expected && row.contains("making") == (expected > 0)` |
| [blockedPathRetriesAreBoundedAndRecover](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/OptimizationGameTests.java#L71) | 維持 | `queries == 60` ／ `retry.allow(target.east(), 609, 10)` |
| [cachedStorageRemainsLiveAndInvalidates](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/OptimizationGameTests.java#L87) | 維持 | `first != null && first.getStackInSlot(0).getCount() == 3` ／ `port.adjacentItems.get(Direction.EAST).getStackInSlot(0).getCount() == 9` |
| [denseReadyQueueAvoidsRepeatedDependencyScans](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/OptimizationGameTests.java#L129) | 維持 | `order.readySteps() == first` ／ `job.type() == WorkJob.Type.CRAFT && job.batch().getFirst().step() == 257` |
| [commonViewsAreSharedWithoutLeakingViewerCandidates](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/OptimizationGameTests.java#L175) | 維持 | `reads[0] == 20` ／ `reopened.shouldSend(view)` |
| [cachedDoubleChestIsNotCountedTwice](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/OptimizationGameTests.java#L210) | 維持 | `stores.size() == 1 && count == 10` |

### ScalingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [fourThousandItemsWithSixHundredRecipes](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L33) | 維持 | `plan.ok() && plan.steps.size() == 2` ／ `saved != null && saved.count == 4096 && saved.steps.size() == 2 && !saved.ready(saved.steps.get(1))` |
| [futureSurplusIsNotReservedFromExistingStock](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L51) | 維持 | `plan.ok()` ／ `ItemCount.get(plan.fromStock, new ItemStack(Items.OAK_LOG)) == 2` |
| [multipliedMaterialCountsCannotWrapToZero](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L65) | 維持 | `!(plan.ok())` |
| [branchingPlansHaveBoundedWork](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L74) | 維持 | `!(plan.ok())` ／ `plan.steps.size() <= 1024` |
| [rackCacheSeesEditsAndDoesNotLoadRemoteProcedures](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L101) | 維持 | `!(level.isLoaded(remote))` ／ `second.isEmpty()` |
| [sixteenStandingOrdersReadStockOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L128) | 維持 | `console.reads == 1 && console.orders().isEmpty()` |
| [rejectedAreaDoesNotConsumeStackedCards](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L149) | 維持 | `result == net.minecraft.world.InteractionResult.FAIL && cards.getCount() == 8` ／ `first.equals(AreaCardItem.first(cards)) && AreaCardItem.second(cards) == null` |
| [timeFieldsMatchNaiveQueriesAcrossFiveHundredSites](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L166) | 維持 | `io.github.genichimaruo.singulo.machine.TimeFields.state(level, at) == 0` ／ `io.github.genichimaruo.singulo.machine.TimeFields.state(level, moved) == 0` |
| [threeHundredMachinesShareDecodedRecipes](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L198) | 維持 | `entries.size() == 600` ／ `plan.ok() && plan.steps.size() == 2 && plan.fromStock.getFirst().count == 512` |
| [hundredWorkersDoNotShareAnActiveWorkbench](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L252) | 維持 | `job.type() == WorkJob.Type.CRAFT && !job.batch().isEmpty()` ／ `occupied.add(batch.location())` |
| [largeAreaSearchIsBoundedAndPreservesLayerPriority](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/ScalingGameTests.java#L285) | 維持 | `calls[0] <= WorkAreaSearch.PER_TICK` ／ `!(search.pending())` |

### SharedSupplyReservationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [twoConsolesReserveSeparatePhysicalIngots](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/SharedSupplyReservationGameTests.java#L63) | 維持 | `a.console.start(player, target, 9, List.of(a.worker.getUUID()), null) == null` ／ `ItemCount.get(b.console.available(), iron) == 1` |
| [twoConsolesCannotReserveTheSameTank](../../src/gameTest/java/io/github/genichimaruo/singulo/android/work/SharedSupplyReservationGameTests.java#L115) | 維持 | `first.held(null, lava) == 1000` ／ `b.orders().getFirst().held(null, lava) == 1000` |

### CableNetworkGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [nearbySourcePaysFirstEvenWhenDistantSourcePushesFirst](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L45) | 維持 | `s.farPort.receiveEnergy(100000, true) == 2000` ／ `s.far.energy().getEnergyStored() == 98000 && s.sink.energy().getEnergyStored() == before + 6000` |
| [sourcePriorityDoesNotDependOnWhichSourceTicksFirst](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L59) | 維持 | `paid == 4000` ／ `s.sink.energy().getEnergyStored() == s.sink.energy().getMaxEnergyStored()` |
| [farSourceSupplementsNearestRouteBottleneckAndLoss](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L70) | 維持 | `expected == paid && paid == 4002` ／ `100000 - s.far.energy().getEnergyStored() + 100000 - s.near.energy().getEnergyStored() == 6002` |
| [equalDistanceSourcesUseStablePositionOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L84) | 維持 | `paid == 0 && a.energy().getEnergyStored() == 2000 && b.energy().getEnergyStored() == 5000` |
| [depletedNearbySourceDoesNotReserveUnavailablePower](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L97) | 維持 | `s.farPort.receiveEnergy(100000, true) == 6000` ／ `paid == 6000 && s.sink.energy().getEnergyStored() == s.sink.energy().getMaxEnergyStored()` |
| [cuttingCableClearsLitLinesImmediatelyAndStopsDelivery](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L112) | 維持 | `a.flow() > 0 && b.flow() > 0` ／ `sink.energy().getEnergyStored() == afterCut[0]` |
| [machineLightChangesKeepCachedNetworkAndCableDisplay](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L131) | 維持 | `cable.flow() > 0` ／ `cable.network == before && before.isValid() && cable.flow() > 0` |
| [placingPipeBesideLitCableKeepsDisplay](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L148) | 維持 | `a.flow() > 0 && b.flow() > 0` ／ `before != null && !before.isValid()` |
| [handoverSourceRemovalClearsLightImmediately](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L169) | 維持・入力 `new BlockPos(1, 1, 2)` | `handoverRemoval` 内 `a.flow() > 0 && b.flow() > 0` ／ `handoverRemoval` 内 `a.flow() == 0 && b.flow() == 0` |
| [handoverUnlitBranchCutClearsLightImmediately](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L173) | 維持・入力 `new BlockPos(3, 2, 2)` | `handoverRemoval` 内 `a.flow() > 0 && b.flow() > 0` ／ `handoverRemoval` 内 `a.flow() == 0 && b.flow() == 0` |
| [abandonedHandoverExpiresAndPowerCanResume](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L192) | 維持 | `a.flow() > 0 && b.flow() > 0` ／ `a.flow() == 0 && b.flow() == 0` |
| [localBreakDisplayClearsBothSidesWithoutWaitingForPacket](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L214) | 維持 | `a.flow() > 0 && b.flow() > 0` ／ `a.flow() == 0 && b.flow() == 0 && !a.flowsOut(Direction.EAST)` |
| [directInteriorEntryKeepsExistingTickBudgetWhenSplittingSegment](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L228) | 維持 | `first.receiveEnergy(900000, false) == 900000` ／ `cable.network == before && before.isValid() && before.segmentCount() == 3 && sink.energy().getEnergyStored() == 1000000` |
| [longStraightRunUsesOneSegmentAndNoPerCableTicker](../../src/gameTest/java/io/github/genichimaruo/singulo/cable/CableNetworkGameTests.java#L245) | 維持 | `cap.receiveEnergy(1000, false) == 1000` ／ `((CableBlock)cable.getBlockState().getBlock()).getTicker(h.getLevel(), cable.getBlockState(), SinguloBlockEntities.CABLE.get()) == null` |

### ProgramAssistGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [programAssistReadsTheCursorContext](../../src/gameTest/java/io/github/genichimaruo/singulo/client/ProgramAssistGameTests.java#L16) | 維持 | `c.inString() && c.prefix().equals("fur") && c.call() != null && c.call().name().equals("take") && c.call().argument() == 0` ／ `c.inComment()` |
| [programAssistSuggestsWordsPlacesAndItems](../../src/gameTest/java/io/github/genichimaruo/singulo/client/ProgramAssistGameTests.java#L32) | 維持 | `words.size() >= 2 && words.get(0).label().equals("counter") && words.stream().anyMatch((w)->w.label().equals("count_at"))` ／ `!kinds.isEmpty() && kinds.get(0).insert().equals("hostile")` |
| [programAssistFlagsUnknownPlaces](../../src/gameTest/java/io/github/genichimaruo/singulo/client/ProgramAssistGameTests.java#L56) | 維持 | `bad.size() == 1 && (int)bad.get(0)[0] == 2 && bad.get(0)[1].equals("furnace")` |

### MekanismQioGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [firstInsertionSnapshot](../../src/gameTest/java/io/github/genichimaruo/singulo/compat/mekanism/MekanismQioGameTests.java#L54) | 維持 | `handler.insertItem(0, new ItemStack(Items.STONE, 5), false).isEmpty()` ／ `count.get() == 18 && handler.getStackInSlot(0).getCount() == 18` |
| [weakHandlerCache](../../src/gameTest/java/io/github/genichimaruo/singulo/compat/mekanism/MekanismQioGameTests.java#L72) | 維持 | `first == MekanismQio.handler(helper.getLevel(), frequency)` ／ `otherId != firstId && restored.id(other) == otherId && restored.id((IQIOFrequency)frequency(new AtomicLong(0))) == firstId` |
| [dashboardSecurity](../../src/gameTest/java/io/github/genichimaruo/singulo/compat/mekanism/MekanismQioGameTests.java#L95) | 維持 | `!MekanismQio.publicAccess(helper.getLevel(), absolute)` ／ `MekanismQio.publicAccess(helper.getLevel(), absolute)` |

### DroneFlightScalingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [dispatchBurstScansTheFleetOnlyOncePerTick](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneFlightScalingGameTests.java#L28) | 維持 | `net.returning(null, 20).isEmpty()` ／ `net.flightsAt(target, 21).size() == 1100 && table.sweeps == 2` |
| [dispatchLookupsPreserveRoutesOwnersOrderAndSnapshots](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneFlightScalingGameTests.java#L47) | 維持 | `before.equals(List.of(first, guest)) && net.flightsAt(gate, 10).equals(List.of(guest))` ／ `net.returning(otherOwner, 11).isEmpty()` |
| [remoteWatchFindsEachFlightByItsHomeSlot](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneFlightScalingGameTests.java#L119) | 維持 | `found == 4 * size` ／ `net.visitor(Level.NETHER, station, original.unit) == null && net.flightOf(station, original.unit) == replacement` |

### DronePathGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [distantCruiseWaypointContinuesTheFlight](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DronePathGameTests.java#L22) | 維持 | `route != null && route.partial && route.points.size() <= DroneRoute.CRUISE_LEG / 4 + 3` ／ `!(level.isLoaded(BlockPos.containing(goal)))` |
| [droneCruiseSpeedStopsAtTheCapAndBrakesBeforeTightSegments](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DronePathGameTests.java#L49) | 維持 | `index <= 2` ／ `approach.cruiseSpeed(remaining, cap) == expected` |
| [droneRouteRespectsClosedRoomsAndReopenedDoors](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DronePathGameTests.java#L80) | 維持 | `NativeAcceleration.available()` ／ `DroneRoute.search(level, outside, goal) == null` |

### DroneWormholeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [visitingDroneDoesNotReplaceLocalFlightAfterReload](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneWormholeGameTests.java#L20) | 維持 | `net.flightOf(station, 0) == local` ／ `restored.flightOf(station, 0) == null && restored.flight(visitor.id) == savedVisitor` |
| [localStationCannotClaimOrDetachVisitingDrone](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneWormholeGameTests.java#L45) | 維持 | `net.flight(visitor.id) == visitor && visitor.virtual` ／ `stationPos.equals(visitor.station) && net.flight(visitor.id) == visitor` |
| [missingRemoteEndpointsReturnVirtualCargoHome](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneWormholeGameTests.java#L69) | 維持 | `level.shouldTickBlocksAt(missing)` ／ `returned != null && returned.stage == DroneNetwork.DELIVER && source.equals(returned.target()) && ItemStack.matches(cargo, returned.crate)` |
| [breakingRemotePortReturnsCargoWithoutDroppingIt](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneWormholeGameTests.java#L110) | 維持 | `net.flight(visitor.id) == visitor && visitor.stage == DroneNetwork.RETURN && gate.equals(visitor.target()) && ItemStack.matches(cargo, visitor.crate)` |
| [replacedRemotePortRejectsArrivingItemCrate](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneWormholeGameTests.java#L133) | 維持 | `!(replacement.dock(visitor))` ／ `visitor.stage == DroneNetwork.RETURN && gate.equals(visitor.target()) && ItemStack.matches(cargo, visitor.crate)` |
| [returningThroughMouthDeliversFailedCargoToSource](../../src/gameTest/java/io/github/genichimaruo/singulo/drone/DroneWormholeGameTests.java#L155) | 維持 | `DroneWormhole.cross(level, net, visitor, null)` ／ 失敗時のメッセージ「Return crossing retired the drone without delivering its intact cargo back to the source」 |

### PanelReceiverRegressionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [partialPowerPreservesPayerOrderAcrossPanelCosts](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L26) | 維持 | `funds.pay(3, 20) == 3` ／ `java.util.Arrays.equals(balances, new long[]{0, 0, 0, 0, 2, 6, -1})` |
| [savedPoweredPanelsStopWithoutEnergy](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L51) | 維持 | `!(helper.getBlockState(PANEL).getValue(GravityPanelBlock.POWERED))` ／ `!(helper.getBlockState(PANEL.east()).getValue(RayleighPanelBlock.LIT))` |
| [sharedScansHandlePanelSplitsAndJoins](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L82) | 維持 | `leader.scans > firstScans && follower.scans == otherScans` ／ `left.leader() != right.leader() && left.activePanels() == 3 && right.activePanels() == 3` |
| [savedRayleighPanelsStopWithoutEnergy](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L117) | 維持 | `!(helper.getBlockState(PANEL).getValue(RayleighPanelBlock.LIT))` |
| [unloadingReceiverStopsItsLoadedPanels](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L126) | 維持 | `ZeroGravity.inZone(helper.getLevel(), p.getX() + 0.5, p.getY(), p.getZ() + 0.5)` ／ `!(ZeroGravity.inZone(helper.getLevel(), p.getX() + 0.5, p.getY(), p.getZ() + 0.5))` |
| [impactGeneratorReservesActualPanelDemand](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L141) | 維持 | `receiver.surplus() == expected` |
| [fastLandingInsideWeightlessZoneDoesNotHurt](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L156) | 維持 | `zombie.onGround()` ／ `controlZombie.getHealth() < health` |
| [saturatedDemandDoesNotCreateFreePower](../../src/gameTest/java/io/github/genichimaruo/singulo/gravity/PanelReceiverRegressionGameTests.java#L190) | 維持 | `receiver.activePanels() == 1` |

### ExplorerCompassGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [compassDistinguishesRotatedLegacyAndExpandedRuinStarts](../../src/gameTest/java/io/github/genichimaruo/singulo/item/ExplorerCompassGameTests.java#L29) | 維持 | `manager.get(templateId).orElseThrow().getSize().equals(size)` ／ `entrance.equals(expanded ? Optional.of(expected) : Optional.empty())` |
| [compassPointsAboveTheHangarFreightShaft](../../src/gameTest/java/io/github/genichimaruo/singulo/item/ExplorerCompassGameTests.java#L65) | 維持 | `manager.get(templateId).orElseThrow().getSize().equals(new Vec3i(58, 36, 88))` ／ `entrance.equals(Optional.of(origin.offset(-78, 0, 29).atY(found.getY())))` |
| [androidLabCacheTunesTheCompassToTheHangar](../../src/gameTest/java/io/github/genichimaruo/singulo/item/ExplorerCompassGameTests.java#L86) | 維持 | `!(ExplorerCompassItem.targets(compass).contains("hangar"))` ／ `item.useOn(use) == net.minecraft.world.InteractionResult.FAIL` |

### ObservatoryScanGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [observatoryScanPreservesLayerOrderTierAndCap](../../src/gameTest/java/io/github/genichimaruo/singulo/machine/ObservatoryScanGameTests.java#L53) | 維持 | 失敗時のメッセージ「Incorrect tier or sphere boundary at tier 」 ／ `beyond.ores.isEmpty() && beyond.ruins.isEmpty()` |

### CreativeFluidTrashGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [trashAcceptsAllFluidsFromEveryFace](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/CreativeFluidTrashGameTests.java#L33) | 維持 | `sink != null && sink.getTanks() == 1` ／ `sink.getFluidInTank(0).isEmpty() && sink.drain(fluid, FluidAction.EXECUTE).isEmpty() && sink.drain(Integer.MAX_VALUE, FluidAction.EXECUTE).isEmpty()` |
| [trashItemDisposesFluidInContainerFillingSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/CreativeFluidTrashGameTests.java#L51) | 維持 | `simulated.isSuccess() && source.getFluidAmount() == 54321` ／ `handler != null && handler.getFluidInTank(0).isEmpty() && handler.drain(Integer.MAX_VALUE, FluidAction.EXECUTE).isEmpty()` |
| [trashPlacementPreservesTankAndReturnsEmptyBucket](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/CreativeFluidTrashGameTests.java#L67) | 維持 | `h.getLevel().getBlockState(pos.east()).is(SinguloBlocks.CREATIVE_FLUID_TRASH.get()) && port.receiveTank().getFluidAmount() == 5432` ／ `player.getItemInHand(hand).is(Items.BUCKET) && h.getLevel().getFluidState(pos.east(2)).isEmpty()` |
| [pumpAndPipeDisposeIntoCreativeTrash](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/CreativeFluidTrashGameTests.java#L91) | 維持 | `source.receiveTank().isEmpty() && spent[0] == 413` |

### FluidPipeScalingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [saturatedInletSkipsUnusedPathsAndReopensNextCycle](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPipeScalingGameTests.java#L26) | 維持 | `inlet.fill(water, IFluidHandler.FluidAction.SIMULATE) == capacity` ／ `inlet.fill(water, IFluidHandler.FluidAction.SIMULATE) == 0 && inlet.fill(water, IFluidHandler.FluidAction.EXECUTE) == 0` |
| [locallyReachableWaterStillFlowsAfterNitrogenSaturatesTrunk](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPipeScalingGameTests.java#L54) | 維持 | `turbine.tank().getFluidInTank(0).getAmount() == 10000` ／ `water.getFluid() == Fluids.WATER && water.getAmount() == 1000` |
| [saturatedPipeTransfersWithoutCachingEveryEndpointPair](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPipeScalingGameTests.java#L88) | 維持 | `measure` 内 `received == charge` ／ `measure` 内 `network.cachedPathCount() < bank * bank` |

### FluidPumpGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [pumpPlacementAndOutputControls](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L73) | 維持 | `state.getValue(FluidPumpBlock.INTAKE) == face.getOpposite()` ／ `handle.drain(500, FluidAction.SIMULATE).getAmount() == 500 && battery.energy().getEnergyStored() == 500` |
| [pumpTransfersAvailableVolumeAndChargesOnlyDelivery](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L107) | 維持 | `pump.energy().getMaxEnergyStored() == 0 && pump.energy().receiveEnergy(150002, true) == 150000 && source.getFluidAmount() == 110000 && tank.isEmpty()` ／ `pump.energy().receiveEnergy(1, false) == 1 && tank.getFluidAmount() == before + 1001` |
| [fractionalPumpCostSurvivesPickupAndSmallTransfers](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L144) | 維持 | `outlet.drain(1, FluidAction.SIMULATE).getAmount() == 1 && outlet.drain(1, FluidAction.EXECUTE).getAmount() == 1` ／ `restored.outlet(Direction.WEST).drain(1, FluidAction.EXECUTE).isEmpty()` |
| [pumpRetainsShortFillAcrossHarvest](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L178) | 維持 | `pump.energy().receiveEnergy(500, true) == 124 && source.getFluidAmount() == 5000` ／ `changesMind.getFluidAmount() + sink.getFluidAmount() == 5000` |
| [pumpFillsMultipleOutletsAndHandlesMaxFluidAmount](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L210) | 維持 | `pump.energy().receiveEnergy(120000, true) == 635 && source.getFluidAmount() == 112345` ／ `pump.energy().receiveEnergy(11428457, false) == 11428457 && (long)destination.getFluidAmount() + second.getFluidAmount() == 2400000112L` |
| [horizonDuctDeliversTwoPointOneBillionMbEveryTick](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L247) | 維持 | `source.getFluidAmount() == Integer.MAX_VALUE - volume && sink.getFluidAmount() == volume` ／ `source.getFluidAmount() == Integer.MAX_VALUE && stored == cost` |
| [pumpFeedsPipeWithinItsBottleneck](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L299) | 維持 | `delivered <= 10000 && now + source.getFluidAmount() == 31789 && charged == expected && charged == quoted` ／ `target.getFluidAmount() == 31789` |
| [smallCableOfferFeedsMachineBeforeNearerPump](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L319) | 維持 | `wire.receiveEnergy(100, true) == 70 && sink.isEmpty() && machine.energy().getEnergyStored() == capacity - 70` ／ `wire.receiveEnergy(100, false) == 70 && machine.energy().getEnergyStored() == capacity && sink.isEmpty() && pump.energy().getEnergyStored() == 0` |
| [adjacentThermoelectricGeneratorKeepsUnusedPower](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L338) | 維持 | `machine.energy().getEnergyStored() == capacity && generator.energy().getEnergyStored() == 50` ／ `machine.energy().getEnergyStored() == capacity && sink.isEmpty() && generator.energy().getEnergyStored() == 15` |
| [pumpSharesTickPriceAcrossPullPushAndReload](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L360) | 維持 | `pump.energy().receiveEnergy(99, false) == 0 && source.getFluidAmount() == 1000` ／ `pump.energy().receiveEnergy(99, false) == 0 && pump.energy().receiveEnergy(100, false) == 100 && sink.getFluidAmount() == 501` |
| [worldSourceRequiresOneWholeBucketOffer](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L391) | 維持 | `pump.energy().receiveEnergy(104, true) == 0 && pump.energy().receiveEnergy(104, false) == 0` ／ 失敗時のメッセージ「A bucket-sized offer did not pick up exactly one source」 |
| [legacyChargeIsSpentOnceAndNeverRefilled](../../src/gameTest/java/io/github/genichimaruo/singulo/pipe/FluidPumpGameTests.java#L408) | 維持 | `pump.energy().receiveEnergy(500, false) == 0 && pump.energy().getMaxEnergyStored() == 0` ／ `pump.energy().receiveEnergy(1000, false) == 5 && sink.getFluidAmount() == 1000 && pump.energy().receiveEnergy(1000, false) == 0` |

### RecipePatchGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [examplePackUpdatesVanillaFluidAndAssemblyRecipes](../../src/gameTest/java/io/github/genichimaruo/singulo/recipe/RecipePatchGameTests.java#L69) | 維持 | 失敗時のメッセージ「Example patch lost a field or did not reach the machine recipe」 ／ 失敗時のメッセージ「Recipe inspection did not provide the path and copyable source」 |
| [configPacksDiscoverFoldersAndZipsAndRespectWorldSelection](../../src/gameTest/java/io/github/genichimaruo/singulo/recipe/RecipePatchGameTests.java#L117) | 維持 | `repository.getAvailableIds().isEmpty() && !Files.exists(folder)` ／ `repository.getSelectedIds().isEmpty()` |
| [patchesFollowPackPriorityAndKeepResourceConditions](../../src/gameTest/java/io/github/genichimaruo/singulo/recipe/RecipePatchGameTests.java#L160) | 維持 | 失敗時のメッセージ「Patch priority, removal or ingredient replacement failed」 ／ `RecipeTweaks.adjust(growth, manager.machine(growth)).time() == 7` |

### FacilityReconstructionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [oldRotatedFacilityRequiresWarningAndRebuildsOnlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/FacilityReconstructionGameTests.java#L40) | 維持 | `reloaded != null && reloaded.isValid()` ／ `level.structureManager().getStructureWithPieceAt(glass, ruin).isValid()` |
| [oldAndroidBossRoomReusesTheSavedRotationAndAnchor](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/FacilityReconstructionGameTests.java#L139) | 維持 | `room.isBossAnchor(level, anchor)` ／ `held.getCount() == 1 && RuinReconstruction.plan(level, anchor, true) == null` |
| [recipeTogglesAtCraftingEntry](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/FacilityReconstructionGameTests.java#L210) | 維持 | 失敗時のメッセージ「Configured recipe did not craft the expected device」 ／ `level.getRecipeManager().getRecipeFor(type, input, level).isPresent()` |

### NineTailsArenaGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [cylinderFieldBlocksCrossingAndGuardsWalls](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsArenaGameTests.java#L34) | 維持 | `ArenaShield.crosses(h.getLevel(), mid, mid.add(4, 0, 0))` ／ `!(ArenaShield.protectedFloor(h.getLevel(), wall))` |
| [cylinderFieldPatchesTheFloorAndLiftsDiggers](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsArenaGameTests.java#L65) | 維持 | `h.assertBlockPresent(SinguloBlocks.ARENA_HOLOGRAM.get(), hole)` ／ `h.getBlockState(pool).is(Blocks.WATER)` |
| [arenaReloadRejectsInvalidGeometry](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsArenaGameTests.java#L109) | 維持 | `!(arena.up())` ／ `boss.home() == null && boss.center().equals(boss.position())` |
| [jammedGuardIsFrozenSafeAndResumesWithoutTheBoss](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsArenaGameTests.java#L146) | 維持 | `guard.jammed()` ／ `TargetingConditions.forCombat().test(zombie, guard)` |
| [jammedGuardSavesItsJammer](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsArenaGameTests.java#L186) | 維持 | `copy.jammed() && source.equals(copy.jammedBy())` |

### NineTailsGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [nineTailsCanRepeatTheOnlyWeightedAttack](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L45) | 維持 | `NineTails.drawMove(only, suspend, actual) == suspend` ／ `NineTails.drawMove(choices, suspend, actual) == others.get(expected.nextInt(others.size()))` |
| [nineTailsHovers](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L90) | 維持 | `Math.abs(above - NineTails.HOVER) < 0.25` |
| [nineTailsLosesTailsAndUnmasks](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L102) | 維持 | `b.tails() == 9 && b.phase() == 1` ／ `b.isDeadOrDying()` |
| [nineTailsDiesToKillCommand](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L138) | 維持 | `b.isDeadOrDying() && b.phase() == 1` |
| [nineTailsSweepsHaveHeights](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L150) | 維持 | `standing.getHealth() < standing.getMaxHealth()` ／ `airborne[0].getHealth() == airborne[0].getMaxHealth()` |
| [nineTailsRisesToAPerchedTarget](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L185) | 維持 | `top[0] - ground > 4.2` |
| [nineTailsShotsFlyAndHit](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L208) | 維持 | `!h.getLevel().getEntitiesOfClass(NineTailsOrb.class, b.getBoundingBox().inflate(16)).isEmpty()` ／ `h.getLevel().getEntitiesOfClass(NineTailsOrb.class, b.getBoundingBox().inflate(16)).isEmpty()` |
| [nineTailsSparesGuardAndroids](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L224) | 維持 | `guard.getHealth() == guard.getMaxHealth()` |
| [nineTailsDashRespectsItsWidthAndCover](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L256) | 維持 | `untouched(inside)` ／ `!untouched(inside) && untouched(outside) && untouched(screened)` |
| [nineTailsGravityWellLocksAndDrawsBeforeCrush](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L278) | 維持 | `Math.abs(drawn.position().subtract(cast).horizontalDistance() - 3) < 0.05` ／ `airborne.getY() > cast.y + 2.5 && !untouched(airborne)` |
| [nineTailsBellGateLeavesGapsAndStopsAtCover](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L317) | 維持 | `b.move() == NineTails.Move.BELL_GATE` ／ `b.position().subtract(b.origin()).horizontalDistance() < 0.05` |
| [nineTailsBellPealAlternatesOuterAndInner](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L343) | 維持 | `!untouched(outer) && untouched(inner) && untouched(evades)` ／ `!untouched(inner) && untouched(evades) && untouched(outside)` |
| [nineTailsBellSuspendCanBeBracedOrLeft](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L364) | 維持 | `untouched(standing)` ／ `untouched(aim) && untouched(crouched) && crouched.onGround()` |
| [nineTailsBellCascadeLocksEachOfThreeMarks](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L390) | 維持 | `untouched(first) && untouched(runner)` ／ `untouched(runner) && finalRim.getHealth() < first.getHealth()` |
| [nineTailsBellCascadeCanBeOutrun](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L427) | 維持 | `untouched(runner) && escaped > NineTails.CASCADE_FINISH_RADIUS` |
| [nineTailsBellBreakerTravelsThroughJumpsWithAnOpenBack](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L447) | 維持 | `untouched(front) && untouched(far)` ／ `!untouched(far) && untouched(center) && untouched(back) && untouched(covered)` |
| [nineTailsWhirlHitsAllAroundAndThrowsOutward](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L475) | 維持 | `untouched(front) && untouched(behind)` ／ `pushed > 3.6` |
| [nineTailsPunishesHuggingWithAWhirl](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L494) | 維持 | `b.move() == NineTails.Move.TAIL_WHIRL` |
| [nineTailsPrefersMovesForTheRange](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L513) | 維持 | `NineTails.affinity(NineTails.Move.TAIL_WHIRL, 2) > NineTails.affinity(NineTails.Move.TAIL_WHIRL, 6)` ／ `NineTails.affinity(NineTails.Move.THRUST, 6) > NineTails.affinity(NineTails.Move.THRUST, 2)` |
| [nineTailsRaysRiseAndBurnTheTarget](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L524) | 維持 | `untouched(target)` ／ `target.isOnFire()` |
| [nineTailsSoloWithSpectatorsFiresFiveRays](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L547) | 維持・入力 `1, false` | `checkSalvo` 内 `assertSalvoPorts(h, b, expected)` ／ `assertRayShares` 内 `share >= total / players.size() && share <= (total + players.size() - 1) / players.size()` |
| [nineTailsDuoSplitsSevenRays](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L552) | 維持・入力 `2, false` | `checkSalvo` 内 `assertSalvoPorts(h, b, expected)` ／ `assertRayShares` 内 `share >= total / players.size() && share <= (total + players.size() - 1) / players.size()` |
| [nineTailsTrioSplitsNineRaysAndLosesBrokenPorts](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L557) | 維持・入力 `3, true` | `checkSalvo` 内 `assertSalvoPorts(h, b, expected)` ／ `assertRayShares` 内 `share >= total / players.size() && share <= (total + players.size() - 1) / players.size()` |
| [nineTailsLargerPartySharesNineRays](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L562) | 維持・入力 `4, false` | `checkSalvo` 内 `assertSalvoPorts(h, b, expected)` ／ `assertRayShares` 内 `share >= total / players.size() && share <= (total + players.size() - 1) / players.size()` |
| [nineTailsJetHeatsOnlyTheContactFace](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L687) | 維持 | `level.getBlockState(pos).is(pair[1])` ／ `level.getBlockState(air).is(Blocks.FIRE) && level.getBlockState(pos).is(Blocks.OAK_PLANKS)` |
| [nineTailsRaysAimAboveTheFootingWhileAirborne](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L738) | 維持 | `Math.abs(b.aim().y - torso) < 0.05` |
| [nineTailsRaysReadMovementButCommitTheFirstMarks](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L762) | 維持 | `lead > 1.6 && lead < 3.6` ／ `chase.length() <= NineTails.RAY_SPEED + 0.001 && chase.dot(goal) > NineTails.RAY_SPEED * 0.85` |
| [nineTailsFocusedRayGrazesOnlyInsideItsMarkedRadius](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L809) | 維持 | `!untouched(grazing) && grazing.isOnFire()` ／ `untouched(clear) && !clear.isOnFire()` |
| [nineTailsRaysClearTheMaskedBody](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L839) | 維持・入力 `false` | `checkRayPerch` 内 `toCenter.length() > 9.5 && toCenter.length() < 11.5 && inward.dot(toCenter.normalize()) > 0.98` ／ `atMoveTick` 内 `b.moveTicks() == t` |
| [nineTailsRaysClearTheFiveTailBody](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L844) | 維持・入力 `true` | `checkRayPerch` 内 `toCenter.length() > 9.5 && toCenter.length() < 11.5 && inward.dot(toCenter.normalize()) > 0.98` ／ `atMoveTick` 内 `b.moveTicks() == t` |
| [nineTailsRayWarningStopsOnTheActualWall](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L890) | 維持 | `previous.keySet().stream().allMatch((p)->h.getLevel().getBlockState(p).is(Blocks.STONE_BRICKS))` ／ `b.rayFace(subject[0]) == Direction.UP && b.rayPoint(subject[0]).subtract(surface[0]).dot(Vec3.atLowerCornerOf(face[0].getNormal())) < -2` |
| [nineTailsRayCannotBurnThroughASlab](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L944) | 維持 | `b.rayFace(0) == Direction.UP && b.rayPoint(0).y - sheltered.getY() > 2.4` ／ `untouched(sheltered) && !sheltered.isOnFire()` |
| [nineTailsShieldDeflectsFrontProjectilesOnly](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L978) | 維持 | `b.shieldUp()` ／ `b.getHealth() < b.getMaxHealth()` |
| [nineTailsShieldParriesFrontMeleeOnly](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L1005) | 維持 | `!b.hurt(b.damageSources().mobAttack(front), 10)` ／ `!b.shieldUp()` |
| [nineTailsAlwaysDeflectsBlackHoleBombs](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L1037) | 維持 | `bombs[0].deflectedBy(b)` ／ 失敗時のメッセージ「打ち返した爆弾が九尾の近くで開いた」 |
| [nineTailsDoesNotDrown](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsGameTests.java#L1070) | 維持 | `b.isEyeInFluidType(net.neoforged.neoforge.common.NeoForgeMod.WATER_TYPE.value())` ／ `b.getHealth() == b.getMaxHealth()` |

### NineTailsOrbGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [nineTailsOrbFollowsTheVisibleLine](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsOrbGameTests.java#L22) | 維持 | `!miss.isRemoved() && corner.getHealth() == corner.getMaxHealth()` ／ `hit.isRemoved() && near.getHealth() < near.getMaxHealth() && far.getHealth() == far.getMaxHealth()` |
| [nineTailsOrbRespectsThinCover](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsOrbGameTests.java#L41) | 維持 | `shot.isRemoved() && covered.getHealth() == covered.getMaxHealth()` |

### NineTailsRewardGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [portableJammerScalesWithDefendersHomeRuin](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsRewardGameTests.java#L58) | 維持 | `android.saveWithoutId(new CompoundTag()).getInt("jam_ticks") == expected` ／ `factoryUnit.saveWithoutId(new CompoundTag()).getInt("jam_ticks") == 120` |
| [portableJammerStopsRuinEnemiesForTenSeconds](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsRewardGameTests.java#L109) | 維持 | `hostile.jammed()` ／ `PortableJammerItem.energy(jammer).getEnergyStored() == left` |
| [portableJammerReachAndSavedTime](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsRewardGameTests.java#L155) | 維持 | `n == 1 && near.jammed() && !far.jammed()` ／ `droneCopy.jammed()` |
| [portableJammerTakesCharge](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsRewardGameTests.java#L179) | 維持 | `energy != null && energy.canReceive()` ／ `PortableJammerItem.usesLeft(stack) == PortableJammerItem.USES` |
| [awakenedNineTailsUsesTheFusionCore](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/NineTailsRewardGameTests.java#L191) | 維持 | `"awakening_fusion_core".equals(GuardianCoreBlockEntity.awakeningCoreId("hangar"))` ／ `loot != LootTable.EMPTY` |

### RougeMemoryGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [rougeMemoryRequiresWinningAwakenedBoss](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/RougeMemoryGameTests.java#L62) | 維持 | `!(boss.rougeMemoryAwarded())` ／ `memories(helper.getLevel(), boss).isEmpty()` |
| [rougeMemoryAppearsOnceAtSlashedProjectionAfterReload](../../src/gameTest/java/io/github/genichimaruo/singulo/ruin/RougeMemoryGameTests.java#L88) | 維持 | `boss.rougeMemoryAwarded()` ／ `Math.abs(pos.x - boss.getX()) < 0.01 && Math.abs(pos.z - boss.getZ()) < 0.01 && pos.y > boss.getY() && pos.y < boss.getY() + boss.getBbHeight()` |

### AcceleratorVisualGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [acceleratorPulseFollowsClosedTrack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AcceleratorVisualGameTests.java#L23) | 維持 | `Math.hypot(point.x() - wrapped.x(), point.z() - wrapped.z()) < 1.0E-8` ／ 失敗時のメッセージ「Pulse position or direction jumps at a corner」 |
| [acceleratorControllerRepairsTracksAndLinksSidePort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AcceleratorVisualGameTests.java#L72) | 維持 | `machine.structureSize() == 8` ／ `controller.equals(port.controllerPos())` |
| [acceleratorConnectsBreaksAndReconnects](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AcceleratorVisualGameTests.java#L119) | 維持 | `check` 内 `helper.getBlockState(p).getValue(AcceleratorPartBlock.SEGMENT) == expected` |

### AndroidCollectGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidsCollectDropsAndStoreThemInAChest](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AndroidCollectGameTests.java#L59) | 維持 | `flesh == 5 && bone == 3` ／ `a.inventory().countItem(Items.ROTTEN_FLESH) == 13 && a.inventory().countItem(Items.DIAMOND) == 1` |
| [androidAutoStashKeepsEditedCargoAfterReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AndroidCollectGameTests.java#L86) | 維持 | `guard.inventory().countItem(Items.ROTTEN_FLESH) == 15 && guard.inventory().countItem(Items.BONE) == 4 && guard.inventory().countItem(Items.STONE) == 74` ／ `chest.countItem(Items.ROTTEN_FLESH) == 16 && chest.countItem(Items.BONE) == 7` |
| [androidsKeepPickupsWhenStoringIsOffAndSkipThrownItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AndroidCollectGameTests.java#L154) | 維持 | `a.storeMode() == RuinAndroid.STORE_OFF` ／ `chest.isEmpty()` |

### AndroidGlassPathGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [passableGlassIsNeitherAvoidedNorClimbed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AndroidGlassPathGameTests.java#L28) | 維持 | `check` 内 `ok` |
| [androidWalksThroughGateGlassWithoutJumping](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AndroidGlassPathGameTests.java#L56) | 維持 | `highest[0] < floor + 0.1` ／ `android.getX() > h.absolutePos(new BlockPos(4, 1, 1)).getX()` |

### AntechamberGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [relaysOpenTheBulkheadOnlyWhenAllAreRunning](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L76) | 維持 | `!first.active() && first.hostilesNear(level)` ／ `RuinRelayBlockEntity.facilityLock(level, helper.absolutePos(a)) == null` |
| [containmentHaulerGuardsTheHangarRelay](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L140) | 維持 | `guard instanceof ContainmentHauler` ／ `relay.active()` |
| [haulerStallsWhenItRamsAWall](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L163) | 維持 | `rammer.state() == ContainmentHauler.STATE_RAM` ／ `Math.abs(ratio - ContainmentHauler.STUNNED_DAMAGE) < 0.05` |
| [haulerStompRingSparesThoseInTheAir](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L193) | 維持 | `hauler.rings() == 0 && hauler.state() == ContainmentHauler.STATE_IDLE` ／ `airborne.getHealth() == airborne.getMaxHealth()` |
| [hullRepairerRecallsDronesAndUnlocksTheRelay](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L210) | 維持 | `relay.summon(level, null)` ／ `relay.guardDefeated()` |
| [extractionRelayChargesFromWhatFallsIn](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L231) | 維持 | `blocks.isRemoved() && relay.charge() == 256` ／ `!kept.isRemoved()` |
| [drainRelayEmptiesOnlyConnectedWater](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L265) | 維持 | `helper.getBlockState(new BlockPos(3, 2, 2)).isAir()` ／ `helper.getBlockState(isolated).is(Blocks.WATER)` |
| [anomalyFieldsAffectWhatIsAbove](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L307) | 維持 | `probe.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && probe.hasEffect(MobEffects.DIG_SLOWDOWN)` ／ `lifted.hasEffect(MobEffects.LEVITATION)` |
| [brakeStopsOnlyItsOwnSegment](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L330) | 維持 | `helper.getBlockState(brake).getValue(DragBrakeBlock.ENGAGED)` ／ `helper.getBlockState(new BlockPos(x, 1, 5)).getValue(FrameDragFloorBlock.ACTIVE)` |
| [intrudersRaiseTheAlarmInsteadOfBeingTeleported](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L358) | 維持 | `level.getBlockState(gate).is(SinguloBlocks.BULKHEAD.get()) && !level.getBlockState(gate).getValue(BulkheadBlock.OPEN)` ／ `level.getBlockState(brokenGlass).is(SinguloBlocks.PRESSURE_GLASS.get())` |
| [sealedPressureGlassHoldsLikeTheHull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L437) | 維持 | `helper.getBlockState(at).getDestroyProgress(player, helper.getLevel(), abs) == 0` ／ `helper.getBlockState(at).getDestroyProgress(player, helper.getLevel(), abs) > 0` |
| [antechamberTemplatesHoldRelaysAndBulkheads](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L457) | 維持 | `template.isPresent()` ／ `glass.size() > 600 && glass.stream().allMatch((i)->i.state().getValue(PressureHullBlock.SEALED))` |
| [hangarTemplateHoldsRelaysBulkheadAndViewports](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L485) | 維持 | `template.isPresent()` ／ `cores.size() == 1` |
| [hangarIntrudersRaiseTheAlarm](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AntechamberGameTests.java#L508) | 維持 | `level.getBlockState(gate).is(SinguloBlocks.BULKHEAD.get()) && !level.getBlockState(gate).getValue(BulkheadBlock.OPEN)` ／ `level.getBlockState(brokenGlass).is(SinguloBlocks.PRESSURE_GLASS.get())` |

### AssemblerPowerGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [addonCatalystPaysTierCostAndReturnsItsOwnShell](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L46) | 維持 | `io.github.genichimaruo.singulo.item.CatalystHelper.tierOf(fresh) == 4 && pay > 0` ／ 失敗時のメッセージ「Assembling with an addon catalyst lost its product or custom shell」 |
| [assemblerExternalFacesRejectAllInputsAndExposeProducts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L95) | 維持 | 失敗時のメッセージ「An external face accepted an input」 ／ `ItemStack.matches(output, recipe.result())` |
| [assemblerWaitsForSpentCatalystSpaceWithoutLosingLifespan](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L127) | 維持 | 失敗時のメッセージ「Full spent output consumed energy or catalyst lifespan」 ／ 失敗時のメッセージ「Wrong product, lost shell, or duplicated catalyst after reload and retry」 |
| [assemblerRecoversLegacyInputsAndDropsAllRemainingContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L155) | 維持 | 失敗時のメッセージ「A complete legacy bulk recipe still ran」 ／ `found == expected.getCount()` |
| [assemblerMk2RunsContinuouslyWithExternalPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L251) | 維持・入力 `"neutrino_scanner_module_2", false` | `craft` 内 `index >= 0` ／ `craft` 内 `machine.assemblyGrid().getStackInSlot(i).isEmpty()` |
| [assemblerMk3RunsContinuouslyWithExternalPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L256) | 維持・入力 `"neutrino_scanner_module_3", false` | `craft` 内 `index >= 0` ／ `craft` 内 `machine.assemblyGrid().getStackInSlot(i).isEmpty()` |
| [assemblerOverclockedMk3RunsContinuouslyWithExternalPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L261) | 維持・入力 `"neutrino_scanner_module_3", true` | `craft` 内 `index >= 0` ／ `craft` 内 `machine.assemblyGrid().getStackInSlot(i).isEmpty()` |
| [assemblerPowerReloadPreservesOldAndExpandedBuffers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblerPowerGameTests.java#L266) | 維持 | `restored.energy().getEnergyStored() == stored` ／ `!machine.energy().consume(200000)` |

### AssemblyMenuGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [expandedAssemblyStockSurvivesClicksReloadRemovalAndBreaking](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblyMenuGameTests.java#L42) | 維持 | 失敗時のメッセージ「Unexpected expanded stack limits」 ／ `drops.stream().mapToInt(ItemStack::getCount).sum() == 192 && drops.stream().allMatch((s)->s.getCount() <= 64)` |
| [clicksDragShiftAndCloseConservePhysicalAssemblyParts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/AssemblyMenuGameTests.java#L127) | 維持 | `menu.getCarried().isEmpty() && menu.getSlot(menu.assemblySlot(0)).getItem().getCount() == 64` ／ `extra.getCount() == 1 && reopened.getSlot(empty).getItem().getCount() == 16 && reopened.stackLimit(empty, new ItemStack(Items.IRON_PICKAXE)) == 1` |

### BalanceGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [coreControllerFromModulesOnAssemblyBoard](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L60) | 維持 | `m.items().getStackInSlot(m.type().outputSlot()).is(item("reactor_core_controller"))` |
| [timeCrystalModuleNeedsThirtyMinutesOfLife](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L70) | 維持 | `fresh.items().insertItem(fresh.type().catalystSlot(), good, false).isEmpty()` ／ `weak.items().getStackInSlot(weak.type().outputSlot()).isEmpty()` |
| [fullGeneratorWaitsWithoutWearingCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L98) | 維持 | `engine.status() == CatalystDeviceBlockEntity.Status.STANDBY` ／ `engine.status() == CatalystDeviceBlockEntity.Status.RUNNING` |
| [anchorsPerPlayerAreLimited](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L119) | 補強・設定で素通りする経路を除去 | `running == limit && limited == 1` |
| [defaultSettingsKeepDatapackRecipes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L149) | 補強・3つの対象IDを必須化 | `value instanceof MachineRecipe` ／ `recipe.result().getCount() == 24` |
| [expertShellFitsTank](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L182) | 維持 | `nitrogen(r) > 0 && nitrogen(r) <= MachineType.TANK_CAPACITY` ／ `nitrogen(strange) <= MachineType.TANK_CAPACITY` |
| [supportedLifetimeCanProduceModule](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L200) | 維持 | `r.plan(List.of(fresh, new ItemStack(item("optical_lattice_substrate")), new ItemStack(item("steel_plate"), 2))) != null` ／ `r.plan(List.of(worn, new ItemStack(item("optical_lattice_substrate")), new ItemStack(item("steel_plate"), 2))) == null` |
| [zeroShellCoolantAppliesToAlternative](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L222) | 維持 | `adjusted(helper, "degenerate_compactor/degenerate_matter_shell_from_strange_matter").fluidIngredients().isEmpty()` ／ `nitrogen(adjusted(helper, "degenerate_compactor/degenerate_matter_shell_from_strange_matter")) == 2000` |
| [awakenedVictoryOpensDueVault](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L240) | 維持 | `warden != null` ／ `!(sealed)` |
| [loweredAnchorLimitIsEnforced](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L272) | 維持 | `anchors.stream().filter((a)->a.loadedRadius() >= 0).count() == 3` ／ `active == 1` |
| [timeCrystalModulesContinueIntoTheNextCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L308) | 維持 | `m.items().insertItem(m.type().catalystSlot(), new ItemStack(item("time_crystal_catalyst"), 2), false).isEmpty()` ／ `UsesHelper.remaining(m.catalyst()) == 2 * max - 72000` |
| [higherTierCatalystPaysRecipes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L327) | 維持 | `core != null` ／ `both != null && both.uses()[0] == 0 && both.uses()[1] == need && both.speed() == 1` |
| [machineKeyCatalystIsPaidFromTheSlot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L346) | 維持 | `m.items().insertItem(m.type().catalystSlot(), new ItemStack(item("bose_condensate_catalyst")), false).isEmpty()` ／ `UsesHelper.remaining(m.catalyst()) == max - 24000 * 8 / 10` |
| [automationMergesPartlyUsedCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceGameTests.java#L367) | 維持 | `rest.isEmpty()` ／ `UsesHelper.remaining(m.magazine().loaded()) == 20000` |

### BalanceRevisionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [probeOverflowSurvivesReloadAndDrainsExactlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L41) | 維持 | `!cargo.isEmpty()` ／ `repeated == expected` |
| [probeCooldownAndFullOutputSpendNoEnergyOrLife](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L72) | 維持 | `probe.status() == CatalystDeviceBlockEntity.Status.WAITING && probe.energy().getEnergyStored() == 50000 && UsesHelper.remaining(probe.catalyst()) == life` ／ 失敗時のメッセージ「Full output consumed power or catalyst」 |
| [probeVisitsOnlyOneTargetPerMission](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L95) | 維持 | `probe.registerFrom(player) == 3` ／ `visited == completed` |
| [probeResearchRequiresCoreAndManualRuinsStayManual](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L112) | 維持 | `low.registerFrom(player) == 1` ／ `next == 1 && high.status() == CatalystDeviceBlockEntity.Status.RUNNING` |
| [smesRecipesRequireTheirMeaningfulShapedLayout](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L134) | 維持 | `recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe` ／ `!recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, stacks), h.getLevel())` |
| [smesUpgradePreservesChargeWithoutReturningTheConsumedCell](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L160) | 維持 | `recipe instanceof io.github.genichimaruo.singulo.recipe.SmesUpgradeRecipe && recipe.matches(input, h.getLevel())` ／ `cell.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTag().getInt("energy") == 7500000` |
| [upgradingPackedSmesRetainsBothChargingSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L182) | 維持 | `module.is(SinguloBlocks.SMES_MODULE.get().asItem()) && module.getMaxStackSize() == 1` ／ 失敗時のメッセージ「Charging slot items or their individual charges changed during upgrade」 |
| [researchMissionCanFinishOnTheLastCoreUse](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L226) | 維持 | `next > h.getLevel().getGameTime()` |
| [underTierProbeKeepsFractionalProgress](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L246) | 維持 | `saved.getDouble("progress") == 10` ／ `restored.saveWithoutMetadata(h.getLevel().registryAccess()).getDouble("progress") == 10.5` |
| [reconstructedPartsAndPrimordialSeedKeepTheirUnlockInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BalanceRevisionGameTests.java#L266) | 維持 | `coreRecipe.plan(parts) == null` ／ `plan != null && plan.uses()[4] == 1 && UsesHelper.remaining(sample) == life` |

### BlockItemTooltipGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [allPipeItemsShowTheirCapacity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlockItemTooltipGameTests.java#L29) | 維持 | `line(h, lines, "tooltip.singulo.fluid_pipe.capacity").getArgs()[0].equals(String.format("%,d", capacities[i]))` |
| [emptyVaultItemShowsCapacity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlockItemTooltipGameTests.java#L50) | 維持 | `line(h, lines, "tooltip.singulo.horizon_vault.capacity").getArgs()[0].equals(String.format("%,d", HorizonVaultBlockEntity.CAPACITY))` |
| [filledVaultItemShowsStoredTypeAndLongCount](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlockItemTooltipGameTests.java#L59) | 維持 | `args[0].equals(stored.getHoverName()) && args[1].equals(String.format("%,d", count))` |
| [fluidPortItemShowsBothTanksAndSharedMarkers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlockItemTooltipGameTests.java#L75) | 維持 | `args[0].equals(fluid.getHoverName()) && args[1].equals(String.format("%,d", fluid.getAmount()))` |

### BlueprintGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [controllerRecipesConsumePartOfTheirOwnBlueprint](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L29) | 維持 | `!recipes.isEmpty()` ／ `required` |
| [blueprintCoolingTower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L69) | 維持・入力 `Blueprints.Kind.COOLING_TOWER, 10, new BlockPos(5, 1, 5), Direction.EAST, 10` | `check` 内 `got == expect` |
| [blueprintAccelerator](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L74) | 維持・入力 `Blueprints.Kind.PARTICLE_ACCELERATOR, 8, new BlockPos(7, 1, 2), Direction.SOUTH, 8` | `check` 内 `got == expect` |
| [blueprintCavity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L79) | 維持・入力 `Blueprints.Kind.CASIMIR_CAVITY, 5, new BlockPos(2, 3, 7), Direction.EAST, 5` | `check` 内 `got == expect` |
| [blueprintFurnace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L84) | 維持・入力 `Blueprints.Kind.DEGENERATE_FURNACE, 7, new BlockPos(4, 2, 2), Direction.NORTH.getOpposite(), 7` | `check` 内 `got == expect` |
| [blueprintReactor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L89) | 維持・入力 `Blueprints.Kind.PENROSE_REACTOR, 13, new BlockPos(7, 1, 7), Direction.NORTH, 13` | `check` 内 `got == expect` |
| [blueprintShieldTower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L94) | 維持・入力 `Blueprints.Kind.SHIELD_TOWER, 9, new BlockPos(7, 1, 7), Direction.NORTH, 9` | `check` 内 `got == expect` |
| [blueprintTipler](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L99) | 維持・入力 `Blueprints.Kind.TIPLER_CYLINDER, 9, new BlockPos(7, 1, 7), Direction.NORTH, 9` | `check` 内 `got == expect` |
| [blueprintWormholeGenerator](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L104) | 維持・入力 `Blueprints.Kind.WORMHOLE_GENERATOR, 5, new BlockPos(7, 1, 7), Direction.NORTH, 5` | `check` 内 `got == expect` |
| [genesisPartsKeepTheirClicks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L110) | 維持 | `Blueprints.formedSize(helper.getLevel(), c, Blueprints.Kind.GENESIS_ENGINE) == 7` ／ `Blueprints.controllerOf(helper.getLevel(), pylon) == null` |
| [partsFindTheirFormedController](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L121) | 維持 | `p != null && c.equals(Blueprints.controllerOf(helper.getLevel(), p))` ／ `Blueprints.controllerOf(helper.getLevel(), p) == null` |
| [multiblockPortOnPanelsOnly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L149) | 維持 | `Blueprints.formedSize(helper.getLevel(), c, Blueprints.Kind.CASIMIR_CAVITY) == 5` ／ `Blueprints.formedSize(helper.getLevel(), c, Blueprints.Kind.CASIMIR_CAVITY) == 0` |
| [coolingTowerHeights](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintGameTests.java#L165) | 維持 | `Blueprints.formedSize(helper.getLevel(), helper.absolutePos(rel), Blueprints.Kind.COOLING_TOWER) == 7` ／ `Blueprints.formedSize(helper.getLevel(), helper.absolutePos(rel2), Blueprints.Kind.COOLING_TOWER) == 13` |

### BlueprintRecipeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [blueprintStaysAfterCrafting](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintRecipeGameTests.java#L47) | 維持 | `recipe.isPresent()` ／ `skyRecipe.isPresent() && skyRecipe.get().value().assemble(sky, level.registryAccess()).is(SinguloBlocks.RAYLEIGH_PANEL.get().asItem())` |
| [placedLabLightsAreOn](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BlueprintRecipeGameTests.java#L80) | 維持 | `helper.getBlockState(floor).getValue(LabPoweredBlock.POWERED)` |

### BossFairnessGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [tideEffectsEndWhenLeavingOrWhenBossGoes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L81) | 維持 | `p.getAttribute(Attributes.GRAVITY).hasModifier(TIDE_GRAVITY)` ／ `Math.abs(p.getAttributeValue(Attributes.GRAVITY) - 0.08) < 1.0E-6` |
| [tideSparesPlayersOutsideTheShield](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L111) | 維持 | `!(p.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER).hasModifier(TIDE_FALL))` |
| [reloadKeepsParticipantsInside](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L131) | 維持 | `before < 15` ／ `after < 15` |
| [outsidersNeitherScaleNorHoldTheFight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L156) | 維持 | `b.participants() == 1` ／ `b.isRemoved()` |
| [lateJoinersAddHealthButNotRewards](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L176) | 維持 | `solo.participants() == 6` ／ `reloaded.rewardParticipants() == 3` |
| [highHealthSettingsSurviveReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L202) | 維持 | `before > 100000 * LastArchivist.NORMAL_HEALTH_FACTOR * 120 && Math.abs(after - before) / before < 0.001` ／ `Math.abs(wReloaded.effectiveMaxHealth() - wBefore) / wBefore < 0.001` |
| [temporaryFloorRestoresWater](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L240) | 維持 | `!(helper.getLevel().getBlockState(pos).is(Blocks.WATER))` ／ `level.getBlockState(wrongLayer).is(holo.getBlock())` |
| [archivistRewardsUseTheLockedCount](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L275) | 維持 | `b.participants() == 6 && b.rewardParticipants() == 1` ／ `n == BossScaling.lootRolls(1)` |
| [graceEntrantsAreReleasedToo](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L302) | 維持 | `b.tideTicks() == 0` ／ `late.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == 1` |
| [legacySaveAdoptsPlayersWhoLogInInside](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L343) | 維持 | `bodyDistance(first, c) < 15` ／ `bodyDistance(walker, c) > 15` |
| [partyHitsAreAcceptedPerPlayer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L389) | 維持 | `soloAccepted == 6` ／ `partyLost > soloLost` |
| [eachPlayerKeepsTheirOwnHurtWindow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L436) | 維持 | `b.hurt(sources.playerAttack(one), 10)` ／ `!(b.hurt(sources.generic(), 5))` |
| [shellMitigationCannotBeSkippedByRepeating](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L491) | 維持 | `r.hurt(sources.playerAttack(a), 20)` ／ `r.hurt(sources.playerAttack(a), 20) && r.shell() == 5` |
| [playerHitsLeaveTheSharedWindowAlone](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossFairnessGameTests.java#L524) | 維持 | `first.hurt(sources.generic(), 30)` ／ `!(second.hurt(sources.generic(), 30))` |

### BossGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [savedBossPhasesStayWithinAttackTables](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L54) | 維持 | `archivist.phase() == 3` ／ `warden.phase() == 3` |
| [ruinDronesKeepReadableIdsAfterReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L70) | 維持 | `expected.equals(repairer.saveWithoutId(new CompoundTag()).getList("drones", Tag.TAG_INT_ARRAY))` ／ `expected.equals(saved.get("drones")) && expected.equals(saved.get("killed"))` |
| [wardenEmergesBeforeFighting](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L114) | 維持 | `warden != null && warden.emergeTicks() == HorizonWarden.EMERGE_TICKS && warden.isNoAi()` ／ `warden.getHealth() == warden.getMaxHealth()` |
| [consoleWakesWardenWhileVaultSealed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L126) | 維持 | `warden != null` ／ `console.activate(helper.getLevel(), null) == null` |
| [wardenPhasesFollowHealth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L142) | 維持 | `warden.phase() == 2` ／ `warden.phase() == 3` |
| [defeatOpensVaultWithSeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L158) | 維持 | `!vault.isSealed()` ／ `seed` |
| [awakeningCoreSummonsStrongerWarden](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L177) | 維持 | `console.activate(helper.getLevel(), null) == null` ／ `console.activateAwakened(helper.getLevel(), null) == null` |
| [abandonedAwakenedFightReturnsCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L193) | 維持 | `!(warden.isRemoved())` ／ 失敗時のメッセージ「記録核が返ってこない」 |
| [wardenReturnsToSealWithoutChallengers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L213) | 維持 | `!(warden.isRemoved())` ／ `vault(helper).isSealed()` |
| [regeneratedVaultIsSealedAgain](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L232) | 維持 | `!vault.isSealed()` ／ `vault.isSealed()` |
| [singularityZoneDealsFullDamageThroughArmor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L258) | 維持 | `zombie.getArmorValue() >= 20` ／ `zombie.getHealth() <= twoHits + 0.01F && zombie.getHealth() >= twoHits - 4.01F` |
| [gravityAttackPullsThenLifts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L277) | 維持 | `pull.x * toWarden.x + pull.z * toWarden.z > 0` ／ `zombie.getDeltaMovement().y >= 1.39` |
| [wardenShootsBoltsAtDistance](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L291) | 維持 | `!warden.shootBolt(near)` ／ `!helper.getLevel().getEntitiesOfClass(HorizonBolt.class, new net.minecraft.world.phys.AABB(helper.absolutePos(CONSOLE)).inflate(8)).isEmpty()` |
| [tidalDamageIgnoresArmorAndWardenIsBoss](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L304) | 維持 | `SinguloDamageTypes.tidal(helper.getLevel(), null).is(DamageTypeTags.BYPASSES_ARMOR)` ／ `!GravityGauntletItem.canAffect(warden)` |
| [phaseTwoReflectsProjectilesAtShooter](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L316) | 維持 | `warden.phase() == 2` ／ `skeleton.getHealth() < skeleton.getMaxHealth()` |
| [gravityGripSlamsWithFallDamage](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L344) | 維持 | `lost >= held + fall` |
| [wardenDeathPlaysOut](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L363) | 維持 | `!(warden.isRemoved())` ／ `warden.isRemoved()` |
| [wardenPiercesFromPhaseTwo](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L376) | 維持 | `!(warden.piercing())` ／ `warden.phase() == 2 && warden.piercing()` |
| [terminusRecordWakesArchivist](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L392) | 維持 | `a != null && a.emergeTicks() == LastArchivist.EMERGE_TICKS` ／ `console.activateArchivist(helper.getLevel(), null) == null` |
| [archivistPhasesFollowHealth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L407) | 維持 | `a.phase() == 2` ／ `a.phase() == 3` |
| [archivistDeathLeavesHaloAndAfterglowWings](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L424) | 維持 | `wings.getEquipmentSlot() == EquipmentSlot.CHEST` ／ `!helper.getLevel().getEntitiesOfClass(ItemEntity.class, console.inflate(24), (e)->e.getItem().is(wings)).isEmpty()` |
| [abandonedArchivistReturnsRecord](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L448) | 維持 | `a.isRemoved()` ／ 失敗時のメッセージ「終焉の記録が返ってこない」 |
| [anomalyShrinksWhileWardenAwake](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L463) | 維持 | `console.anomalyScale(now) == 1` ／ `console.anomalyScale(t + SealConsoleBlockEntity.ANOMALY_RETURN_TICKS) == 1` |
| [archivistSealsTheChamber](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L484) | 維持 | `io.github.genichimaruo.singulo.ruin.ArenaShield.active(a.getUUID())` ／ `!(io.github.genichimaruo.singulo.ruin.ArenaShield.active(a.getUUID()))` |
| [archivistPatchesTheFloor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L505) | 維持 | `helper.getLevel().getBlockState(hole).is(SinguloBlocks.ARENA_HOLOGRAM.get())` ／ `!(io.github.genichimaruo.singulo.ruin.ArenaShield.protectedFloor(helper.getLevel(), solid))` |
| [archivistSwallowsBlackHoleBombs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L531) | 維持 | `bomb.isRemoved()` ／ `helper.getLevel().getEntitiesOfClass(io.github.genichimaruo.singulo.reactor.MicroBlackHole.class, a.getBoundingBox().inflate(40)).isEmpty()` |
| [wardenScalesWithChallengers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L553) | 維持 | `Math.abs(warden.effectiveMaxHealth() - expected) < 1.0` ／ `warden.getHealth() == warden.getMaxHealth()` |
| [wardenBossBarSurvivesPartyFightReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossGameTests.java#L566) | 維持 | `warden.phase() == 2` ／ `bar.getName().equals(warning) && bar.getColor() == BossEvent.BossBarColor.RED` |

### BossPotionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [bossesIgnoreHarmfulEffectsAndHealFromBothInstantPotions](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossPotionGameTests.java#L25) | 維持 | `boss != null` ／ `SinguloItems.HIDDEN.contains(egg)` |

### BossRewardGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [bossLootNeverDespawnsOrMerges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L73) | 維持 | `loot != null` ／ `ordinary.getItem().getCount() == 10` |
| [bossExperienceGoesStraightToChallengers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L94) | 維持 | `boss.isDeadOrDying()` ／ `helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, around).isEmpty()` |
| [bossExperienceTotalIsSplitNotMultiplied](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L118) | 維持 | `want % 2 == 1` ／ `creative.totalExperience == beforeC` |
| [bossExperienceIsSharedWithoutPerPlayerLoot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L152) | 維持 | `got == want` |
| [bossExperienceRepairsMendingGear](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L179) | 維持 | `worn.getDamageValue() < 200` ／ `p.totalExperience - before < want` |
| [bossExperienceInAnEmptyRoomIsProtected](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L204) | 維持 | `!orbs.isEmpty()` ／ `total == want` |
| [protectedOrbValuesNeverMatchVanilla](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L231) | 維持 | `BossLoot.VANILLA_ORB_VALUES.contains(ExperienceOrb.getExperienceValue(t))` ／ `sum == total` |
| [protectedOrbsSurviveVanillaOrbsNearby](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L252) | 維持 | `tag.getShort("Age") < 0` ／ `ordinaryXp == vanillaTotal` |
| [riftOnlyHitsTheWarnedLines](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L298) | 維持 | `ErgosphereLeviathan.riftHits(c, angle, line.add(along.scale(ErgosphereLeviathan.RIFT_REACH - 0.3)))` ／ `!(ErgosphereLeviathan.riftHits(c, angle, c.add(across.scale(ErgosphereLeviathan.RIFT_SPACING / 2))))` |
| [boltKeepsItsDamageAcrossSaves](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L323) | 維持 | `restored.damage() == 7 && restored.armored()` ／ `old.damage() == HorizonBolt.DAMAGE && !old.armored()` |
| [fatalSlamIsLoggedAsDeath](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRewardGameTests.java#L345) | 維持 | `p.isDeadOrDying()` ／ `count(log, "player_died", "test_slam") - deathsBefore == 1` |

### BossRoomGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [coreWakesSentinelForResearchVault](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L78) | 維持 | `boss instanceof EchoSentinel` ／ `((RuinCacheBlockEntity)helper.getBlockEntity(VAULT)).isSealed()` |
| [coreSleepsWhileVaultOpen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L95) | 維持 | `core.awaken(helper.getLevel()) == null` |
| [coreRestoresRoomProps](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L106) | 維持 | `core.tank().size() == 6` ／ `helper.assertBlockPresent(Blocks.PURPLE_STAINED_GLASS, CORE.offset(2, 3, 0))` |
| [sentinelProjectorsShieldIt](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L128) | 維持 | `max == EchoSentinel.health()` ／ `Math.abs(before - s.getHealth() - 20) < 0.01F` |
| [awakenedXpSurvivesDataMerge](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L152) | 維持 | `before == after && after == reloaded` ／ `before == 500 * 3` |
| [sentinelStaysInItsRoom](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L179) | 維持 | `dx <= EchoSentinel.ROOM_HALF + EchoSentinel.ROOM_SLACK && dz <= EchoSentinel.ROOM_HALF + EchoSentinel.ROOM_SLACK` ／ `bx <= EchoSentinel.ROOM_HALF + 0.01` |
| [sentinelSummonsOneHitEchoes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L204) | 維持 | `echoes.size() == EchoSentinel.MINIONS` ／ `((RuinCacheBlockEntity)helper.getBlockEntity(VAULT)).isSealed()` |
| [sentinelDefeatUnsealsVault](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L230) | 維持 | `!(((RuinCacheBlockEntity)helper.getBlockEntity(VAULT)).isSealed())` ／ `core.activeBoss(helper.getLevel()) == null` |
| [remnantShellAbsorbsHits](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L247) | 維持 | `r.getMaxHealth() == GravityRemnant.health() && r.shell() == GravityRemnant.SHELL_PIECES` ／ `Math.abs(before - r.getHealth() - 20) < 0.01F` |
| [remnantLiftsAndSlams](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L268) | 維持 | `pig.getDeltaMovement().y > 1.0` ／ `pig.getHealth() < health` |
| [remnantDefeatUnsealsVault](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L288) | 維持 | `r != null` ／ `dropped(helper, item("degenerate_nucleus")) == 3` |
| [remnantShattersItsTank](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L303) | 維持 | `helper.assertBlockPresent(SinguloBlocks.RUIN_GLASS.get(), CORE.offset(2, 3, 0))` ／ `helper.assertBlockPresent(Blocks.PURPLE_STAINED_GLASS, CORE.offset(2, 3, 0))` |
| [sentinelProjectorsFireLances](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L325) | 維持 | `s.startLance(pig)` ／ `pig.getHealth() < health` |
| [sentinelCircleHitsOnlyInside](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L347) | 維持 | `inside.getHealth() < health` ／ `outside.getHealth() == health` |
| [sentinelDeathPlaysOut](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L369) | 維持 | `!(s.isRemoved())` ／ `s.isRemoved()` |
| [remnantDeathPlaysOut](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L386) | 維持 | `!(r.isRemoved())` ／ `r.isRemoved()` |
| [echoCoreSummonsAwakenedSentinel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L415) | 維持 | `core.awaken(helper.getLevel()) == null` ／ `core.awakenAwakened(helper.getLevel(), null, stack("awakening_echo_core")) == null` |
| [awakenedRemnantKeepsHealthBeyondCap](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L433) | 維持 | `boss instanceof GravityRemnant && boss.awakened()` ／ `r.wellOpen() && r.wellRadius() == GravityRemnant.AWAKENED_WELL_RADIUS` |
| [awakenedSentinelReprojects](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L450) | 維持 | `intact == EchoSentinel.AWAKENED_REPROJECT` ／ `s.intactProjectors().isEmpty()` |
| [awakenedSentinelDropsRewards](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L474) | 維持 | `!(((RuinCacheBlockEntity)helper.getBlockEntity(VAULT)).isSealed())` ／ `dropped(helper, item("sentinel_core")) == 4` |
| [abandonedAwakenedRoomFightReturnsCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L490) | 維持 | `!(boss.isRemoved())` ／ `dropped(helper, item("awakening_gravity_core")) == 1` |
| [coreWakesLeviathanForSunkenReactor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L511) | 維持 | `boss instanceof ErgosphereLeviathan` ／ `Math.abs(l.effectiveMaxHealth() - health) < 1.0` |
| [leviathanBodyFollowsHead](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L527) | 維持 | `gap <= want + 0.3 && gap >= want * 0.5` |
| [leviathanTailIsWeakPoint](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L547) | 維持 | `body > 0 && Math.abs(tail / body - ErgosphereLeviathan.TAIL_FACTOR / ErgosphereLeviathan.BODY_FACTOR) < 0.2` |
| [leviathanDefeatUnsealsVaultAndSinks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L566) | 維持 | `!(((RuinCacheBlockEntity)helper.getBlockEntity(VAULT)).isSealed())` ／ `l.isRemoved()` |
| [ergosphereCoreSummonsAwakenedLeviathan](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L584) | 維持 | `boss instanceof ErgosphereLeviathan && boss.awakened()` ／ `Math.abs(boss.effectiveMaxHealth() - expected) < 1.0` |
| [leviathanMoltsAtTwoThirds](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L596) | 維持 | `l.isAlive() && l.getHealth() >= l.getMaxHealth() * 2.0F / 3 - 0.1F` ／ `l.form() == 2 && !l.transforming()` |
| [guardianScalesWithChallengers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L618) | 維持 | `Math.abs(boss.effectiveMaxHealth() - expected) < 1.0` ／ `boss.participants() == 3 && Math.abs(boss.effectiveMaxHealth() - expected) < 1.0` |
| [guardianDropsPerChallenger](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BossRoomGameTests.java#L637) | 維持 | `n == 2 * io.github.genichimaruo.singulo.ruin.BossScaling.lootRolls(2)` |

### BugFix0111GameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [alternativesRespectTheActualCraftingSlot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L48) | 維持 | `(Boolean)method.invoke(console, recipe, grid, 0, broad)` ／ `slots.get(0) == broad && slots.get(1).getItems().length == 1` |
| [generatedRoomLightsUseTheirLevers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L77) | 維持 | `lights.size() == 8` ／ `level.getBlockState(light.pos()).getValue(RoomLightBlock.LIT)` |
| [controllersShareHeightAcrossMixedPanels](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L96) | 維持 | `second.height() == 9` ／ `first.height() == 3` |
| [controllersShareAndKeepTheirHeight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L117) | 維持 | `second.height() == 9` ／ `again != null && again.height() == 9` |
| [arenaFixturesHoldDuringEmergence](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L155) | 維持 | `level.getBlockState(pa).getDestroyProgress(player, level, pa) > 0` ／ `level.getBlockState(pl).getDestroyProgress(player, level, pl) == 0` |
| [receiverHoldsNoBuffer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L183) | 維持 | `ZeroGravity.inZone(level, abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5)` ／ `!(level.getBlockState(abs).getValue(io.github.genichimaruo.singulo.gravity.GravityPanelBlock.POWERED))` |
| [androidsFlyInZeroGravity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L214) | 維持 | `ZeroGravity.inZone(helper.getLevel(), up.x, up.y, up.z)` ／ `android.position().distanceToSqr(up) < 1.5` |
| [androidsSwimWithoutDrowning](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L280) | 維持 | `a.getAirSupply() == a.getMaxAirSupply()` ／ `a.charge() < at[1]` |
| [androidsSurfaceToChargeWithoutLand](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L309) | 維持 | `s == RuinAndroid.STATE_SOLAR \|\| s == RuinAndroid.STATE_FLOAT_REST` ／ `Math.abs(a.getY() - a.floatY()) < 0.4` |
| [androidsChargeOnSeabedUnderCeiling](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L323) | 維持 | `a.state() == RuinAndroid.STATE_SEABED_REST` ／ `a.getY() < helper.absolutePos(new BlockPos(3, 1, 3)).getY() + 0.3` |
| [androidsIgnoreZeroGravity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L342) | 維持 | `ZeroGravity.weightless(zombie)` ／ `!(androidFloated[0])` |
| [androidChoosesItsRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L367) | 維持 | `m.selectedRecipe() != null && m.selectedRecipe().getPath().equals("singularity_encapsulator/artificial_star_core")` |
| [onlyFacilitySpawnsDropLoot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L378) | 維持 | `printed.getLootTable().equals(RuinAndroid.FACILITY_LOOT)` ／ `tag.getBoolean("facility_spawned")` |
| [roomLightFollowsRedstone](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L401) | 維持 | `!(helper.getBlockState(light).getValue(RoomLightBlock.LIT))` ／ `helper.getBlockState(light).getValue(RoomLightBlock.LIT)` |
| [reactorConsoleTurnsWithItsRoom](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BugFix0111GameTests.java#L416) | 維持 | `found.size() == 1` ／ `state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) == rotation.rotate(Direction.NORTH)` |

### BuildingVariantGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [variantsCopyTheirBaseAndAppearInNewStructures](../../src/gameTest/java/io/github/genichimaruo/singulo/test/BuildingVariantGameTests.java#L29) | 維持 | `GeneratedContent.BLOCK_VARIANTS.size() == 50` ／ `template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), net.minecraft.world.level.block.Blocks.QUARTZ_STAIRS).isEmpty()` |

### CableCapacityGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [unusedCopperBranchDoesNotThrottleSuperconductingRoute](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableCapacityGameTests.java#L31) | 維持 | `cap.getMaxEnergyStored() == 1000000` ／ `cap.receiveEnergy(100000, false) == 100000 && sink.energy().getEnergyStored() == 100000` |
| [activeCopperBranchIsLimitedWithoutThrottlingMainRoute](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableCapacityGameTests.java#L46) | 維持 | `main.energy().getEnergyStored() == main.energy().getMaxEnergyStored() - 50000 && branch.energy().getEnergyStored() == 0` ／ `50000L + branch.energy().getEnergyStored() <= paid` |
| [sharedCableBudgetIncludesAllSourcesAndResetsNextTick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableCapacityGameTests.java#L68) | 維持 | `ca.receiveEnergy(100000, true) == 2000 && cb.receiveEnergy(100000, true) == 2000` ／ `cb.receiveEnergy(100000, false) == 2000` |
| [simulationSharesTrunkBudgetBetweenDestinations](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableCapacityGameTests.java#L90) | 維持 | `cap.receiveEnergy(100000, true) == 2000` ／ `received > 0 && received <= 2000` |
| [disjointRoutesDoNotShareOneNetworkWideBudget](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableCapacityGameTests.java#L106) | 維持 | `first >= 50000 && a.energy().getEnergyStored() == first` ／ `second >= 50000 && b.energy().getEnergyStored() == second` |
| [coolingTowerReceivesFullSuperconductingPowerBesideCopperBranch](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableCapacityGameTests.java#L125) | 維持 | `tower.structureSize() == 7` ／ `paid == expected && tower.energy().getEnergyStored() == expected` |

### CableShapeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [straightCableKeepsProfile](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CableShapeGameTests.java#L22) | 維持 | `mid.getValue(CableBlock.STRAIGHT) == CableProfile.Straight.Z` ／ `end.getValue(CableBlock.STRAIGHT) == CableProfile.Straight.NONE` |

### CapacityUpgradeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [capacityTiersNeverChargeIdleBaseBeyondOriginalBuffer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CapacityUpgradeGameTests.java#L24) | 維持 | `machine.energy().getMaxEnergyStored() == 100000` ／ `accepted == Math.min(expected, 4000000) && machine.energy().getEnergyStored() == 0` |
| [capacityRemovalAndDowngradePreserveSurplusWithoutNegativeReception](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CapacityUpgradeGameTests.java#L42) | 維持 | `machine.energy().getEnergyStored() == 20000000 && machine.energy().receiveEnergy(Integer.MAX_VALUE, false) == 0` ／ `restored.energy().consume(19950000) && restored.energy().receiveEnergy(100000, false) == 50000 && restored.energy().getEnergyStored() == 100000` |
| [capacitySlotShiftClickCoexistsWithOverclockAndPreservesLegacyIndices](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CapacityUpgradeGameTests.java#L62) | 維持 | 失敗時のメッセージ「Shift-click moved wrong slot or multiple upgrades」 ／ 失敗時のメッセージ「Old inventory migration shifted or duplicated slots」 |
| [capacityUpgradeRecipesRequireExactlyThePreviousTier](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CapacityUpgradeGameTests.java#L97) | 維持 | `holder.value().ingredients().stream().anyMatch((i)->i.count() == 1 && i.ingredient().test(CapacityUpgrades.item(previous)))` ／ `holder.value().energy() <= MachineType.PRECISION_ASSEMBLER.energyCapacity()` |
| [capacityInsufficientStopsMk3WithoutConsumingMaterialsOrEnergy](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CapacityUpgradeGameTests.java#L112) | 維持 | 失敗時のメッセージ「Undersized buffer bypassed recipe energy demand」 ／ `input == null ? placed.isEmpty() : placed.getCount() == 1 && input.ingredient().test(placed)` |
| [capacityUpgradeDoesNotReduceLargeMachinesOrAcceptWrongItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CapacityUpgradeGameTests.java#L134) | 維持 | `machine.energy().getMaxEnergyStored() == machine.type().energyCapacity()` ／ 失敗時のメッセージ「Dedicated slot accepted ordinary items or multiple modules」 |

### CatalystPersistenceGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [reloadPreservesLoadedReserveAndBlockedCatalystReturns](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CatalystPersistenceGameTests.java#L15) | 維持 | `restored.items().getStackInSlot(slot).getCount() == 1 && UsesHelper.remaining(restored.magazine().loaded()) == max - 17 && restored.magazine().hasReturns()` ／ `ItemStack.matches(restored.items().getStackInSlot(spentSlot), shell) && !restored.magazine().hasReturns()` |

### ChargeSlotGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [smesSharesItsInputRateAcrossSources](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ChargeSlotGameTests.java#L24) | 維持 | `target.energy().getEnergyStored() > 0` ／ `west.energy().getEnergyStored() + east.energy().getEnergyStored() == 6 * rate` |
| [smesSharesItsOutputAcrossPullPushAndCharging](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ChargeSlotGameTests.java#L51) | 維持 | `front.extractEnergy(rate, true) == rate` ／ `front.extractEnergy(rate, false) == 0 && ItemCharging.fraction(scanner) == 0` |
| [smesChargesItemsInItsChargeSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ChargeSlotGameTests.java#L74) | 維持 | `!(slots.isItemValid(SmesCellBlockEntity.CHARGE_IN, new ItemStack(Items.STONE)))` ／ `!(automation.extractItem(SmesCellBlockEntity.CHARGE_OUT, 1, true).isEmpty())` |

### CollapsarGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [liningOnlyFitsProcessingMultiblocks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L41) | 維持 | `Shapes.acceptsLining(kind)` ／ `!(Blueprints.matches(casing, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState(), false, true))` |
| [liningKeepsTheTowerFormedAndIsCounted](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L63) | 維持 | `tower.structureSize() == 7` ／ `tower.structureSize() == 0 && tower.liningCount() == 0` |
| [vaultEmptyHandExtractsThroughPlayerInteraction](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L96) | 維持 | `vault.count() == 36 && player.getInventory().countItem(Items.COBBLESTONE) == 64` ／ `vault.count() == 112 && player.getInventory().countItem(Items.COBBLESTONE) == 0` |
| [stackedVaultsJoinTheVaultBelow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L132) | 維持 | `!(h.getBlockState(high).getValue(DOWN))` ／ `!(h.getBlockState(low).getValue(DOWN))` |
| [vaultSendsEmptinessToClients](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L148) | 維持 | `shown.count() == 2` ／ `shown.count() == 0 && shown.type().isEmpty()` |
| [vaultStoresOneItemAndRejectsTheRest](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L167) | 維持 | `!(vault.accepts(packed))` ／ `placed.count() == Long.MAX_VALUE && rest.getCount() == 54` |
| [wormholeDroneCrossesToAnotherDimensionAndBack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L252) | 維持 | `a.partner() == b && b.partner() == a` ／ `flightOf(netB, station) == null && !netA.isAway(station, 0) && rescued != null && rescued.stage == DroneNetwork.RETURN && rescued.virtual` |
| [wormholeDroneLoadsTheUnloadedFarMouth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L391) | 維持 | `!(nether.isLoaded(far))` ／ `nether.isLoaded(far)` |
| [wormholeShortcutInTheSameDimension](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L453) | 維持 | `a.partner() == b && b.partner() == a` ／ `DroneWormhole.distance(level, a.getBlockPos().above(2), b.getBlockPos().above(2)) < 15` |
| [projectorOnFormedControllerDoesNotOpenTheScreen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CollapsarGameTests.java#L479) | 維持 | `tower.structureSize() == 7` ／ `projector.getItem().onItemUseFirst(projector, other) == net.minecraft.world.InteractionResult.PASS` |

### ConduitCoverGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [savedConduitInlayUsesHostMaterialAndCanBeRemoved](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L47) | 維持 | 失敗時のメッセージ「A nested conduit did not use the host cable\'s properties」 ／ `ConduitCover.takeOne(level, pos).is(pipe.getBlock().asItem()) && cover(h) == ConduitCover.State.FRAME` |
| [toolBoundInlayNeedsTheRightTool](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L77) | 維持 | `cover(h) == ConduitCover.State.BLOCK` ／ `ConduitCover.breakCover(h.getBlockState(AT), level, pos, player) && cover(h) == ConduitCover.State.FRAME` |
| [inlayLendsItsWitherProofing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L107) | 維持 | `h.getBlockState(AT).canEntityDestroy(level, pos, wither)` ／ `(lowered == resistance) == proof` |
| [glowingInlayLightsTheCover](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L143) | 維持 | `level.getLightEmission(pos) == 0` ／ `off.is(Items.GLOWSTONE) && level.getLightEmission(pos) == 0` |
| [coverTakesGlassAndStaysSeeThrough](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L165) | 維持 | `ConduitCover.accepts(ok.defaultBlockState()) && ConduitCover.stateFor(ok.defaultBlockState()) == ConduitCover.State.GLASS` ／ `first.is(Items.GLASS) && cover(h) == ConduitCover.State.FRAME` |
| [coverFitsInlaysAndComesBack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L198) | 維持 | 失敗時のメッセージ「Solid blocks (with or without a facing) were refused」 ／ `!(h.getBlockState(AT).isCollisionShapeFullBlock(level, pos))` |
| [frameFirstThenCable](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L269) | 維持 | 失敗時のメッセージ「Placed frame was not a light-passing hollow box」 ／ `ConduitCover.leaveFrame(level, pos) && h.getBlockState(AT).is(SinguloBlocks.COVER_FRAME.get()) && h.getBlockState(AT).getFluidState().isSource()` |
| [coveredConduitsReturnTheirCover](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitCoverGameTests.java#L319) | 維持 | `cover(h) == ConduitCover.State.BLOCK` ／ `cover(h) == ConduitCover.State.FRAME && holder.coverState() != null && holder.coverState().is(Blocks.STONE) && other.getCount() == 2` |

### ConduitWaterGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [everyConduitKeepsWaterThroughBucketsAndRemoval](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitWaterGameTests.java#L46) | 維持 | `block.defaultBlockState().getFluidState().isEmpty()` ／ `h.getBlockState(at).is(Blocks.WATER) && level.getFluidState(pos).isSource()` |
| [underwaterCablePowersPumpAndPipeCarriesOnlyLava](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ConduitWaterGameTests.java#L73) | 維持 | `sink.sendTank().isEmpty() && source.receiveTank().getFluidAmount() == 1000` ／ `h.getBlockState(at).getFluidState().isSourceOfType(Fluids.WATER)` |

### ControlGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [cableRecordsOnlyTheActualPath](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L38) | 維持 | `middle.flow() > 0` ／ `branch.flow() == 0` |
| [powerSwitchStopsMachine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L65) | 維持 | `m.status() == MachineBlockEntity.Status.OFF` ／ `!(m.automationFluids().drain(new FluidStack(SinguloFluids.get("hydrogen"), 1000), IFluidHandler.FluidAction.SIMULATE).isEmpty())` |
| [freeRecipesAreRecognized](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L85) | 維持 | `any` ／ `recipes.stream().filter((h)->h.value().station().equals(MachineType.KILN.id())).noneMatch((h)->MachineBlockEntity.isFree(h.value()))` |
| [electrolyzerOutputsEachGasOnItsOwnFace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L98) | 維持 | `m.sideChannels() == 1 + m.type().tanks()` ／ `side == null \|\| side.drain(1000, IFluidHandler.FluidAction.SIMULATE).isEmpty()` |
| [guardsDoNotHurtEachOther](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L135) | 維持 | `!(drone.hurt(warden.damageSources().mobAttack(warden), 10))` ／ `zombie.hurt(warden.damageSources().mobAttack(warden), 1)` |
| [wardenDeflectsBlackHoleBomb](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L151) | 維持 | `bomb.deflectedBy(warden)` ／ `!(holeNear)` |
| [breezeCannotDeflectBlackHoleBomb](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ControlGameTests.java#L169) | 維持 | `!(bomb.isAlive())` ／ 失敗時のメッセージ「ブリーズに当たった所でブラックホールが開かない（はね返された）」 |

### CosmicChamberGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [cosmicSpindleRunsFromSeparateCablePipeAndHopperConnections](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L39) | 維持 | `be.ready()` ／ `input.isEmpty() && source.automationFluids().drain(500, FluidAction.SIMULATE).isEmpty()` |
| [cosmicMiningAndImmediateReplacementCannotReuseOldViewerInventory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L62) | 維持・入力 `true` | `checkOldViewerAfterReplacement` 内 `old.stillValid(viewer) && !breaker.gameMode.isCreative()` ／ `build` 内 `be.ready()` |
| [cosmicWorldDestructionAndReplacementCannotReuseOldViewerInventory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L66) | 維持・入力 `false` | `checkOldViewerAfterReplacement` 内 `old.stillValid(viewer) && !breaker.gameMode.isCreative()` ／ `build` 内 `be.ready()` |
| [cosmicClientMenuPredictsSpindleSlotsBeforeBlockEntityArrives](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L104) | 維持 | `menu.slots.size() == 40` ／ `!(menu.getSlot(3).mayPlace(item("tidal_filament", 1)))` |
| [cosmicControllerDropPacksLongEnergyExactlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L118) | 維持 | `drops.size() == 1 && drops.get(0).getCount() == 1 && drops.get(0).getMaxStackSize() == 1` ／ `data != null && data.copyTag().getLong("stored") == 7123456789012L` |
| [cosmicWrenchClosesOtherViewerAndPreservesReservedWork](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L127) | 維持 | `h.getBlockState(C).isAir() && viewer.containerMenu == viewer.inventoryMenu` ／ `h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1)).isEmpty()` |
| [reservoirAndOutputPortUseAvailableCapacityEachTick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L145) | 維持 | `level.getGameTime() % 5 != 0 && (level.getGameTime() + output.getBlockPos().asLong()) % 8 != 0` ／ `reservoir.tank().isEmpty()` |
| [cosmicReservoirSimulatesAndRejectsMixing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L169) | 維持 | `h.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, be.getBlockPos(), null) == null` ／ `menu.value(6) == 15998766 && menu.value(11) == BuiltInRegistries.FLUID.getId(Fluids.WATER) + 1` |
| [cosmicBrokenStructureStopsImmediatelyAndKeepsContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L185) | 維持 | `be.fluidFor(null).drain(7000, FluidAction.EXECUTE).isEmpty()` ／ `be.fluidFor(null).drain(7000, FluidAction.EXECUTE).getAmount() == 7000` |
| [cosmicAccumulatorSharesTickBudgetWithoutGeneratingPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L214) | 維持 | `h.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, be.getBlockPos(), null) == null` ／ `input.receiveLong(-1, false) == 0 && output.extractLong(-1, false) == 0` |
| [cosmicAccumulatorPersistsLongCapacity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L226) | 維持 | `copy.stored() == 8000000000000L` ／ `be.energyFor(null).receiveLong(Long.MAX_VALUE, false) == 0` |
| [cosmicPushReservationCannotOverfillOnReentrantReceive](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L233) | 維持 | `injected[0] == 1000000000L && be.stored() == be.capacity()` |
| [cosmicSpindleCoreConsumesSeedAndStartupOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L248) | 維持 | `be.core() && be.stored() == 0 && be.items().getStackInSlot(2).getCount() == 1` ／ `be.stored() == 10000000000L && be.items().getStackInSlot(2).getCount() == 1` |
| [cosmicSpindleReservedWorkSurvivesReloadPowerPauseAndFullOutput](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L257) | 維持 | `be.reserved().getCount() == 4 && be.items().getStackInSlot(0).isEmpty() && be.items().getStackInSlot(1).isEmpty() && be.tank().isEmpty()` ／ `be.reserved().isEmpty() && be.items().getStackInSlot(3).getCount() == 4` |
| [cosmicSpindleStretchesVanillaMaterials](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L276) | 維持 | `be.items().insertItem(0, new ItemStack(net.minecraft.world.item.Items.WHITE_WOOL, 1), false).isEmpty()` ／ 失敗時のメッセージ「Blaze powder was not pressed 4 → 1 rod」 |
| [cosmicSpindleFullOutputDoesNotConsumeInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L292) | 維持 | `be.reserved().isEmpty() && be.items().getStackInSlot(0).getCount() == 1 && be.tank().getFluidAmount() == 500 && be.stored() == 1000000000L` |
| [cosmicPortsFollowTheirMode](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L300) | 維持 | `west.equals(h.absolutePos(C).west())` ／ `!be.ready()` |
| [cosmicControllerLightsWhileHoldingContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L321) | 維持 | `!h.getBlockState(C).getValue(lit)` ／ `h.getBlockState(C).getValue(lit)` |
| [cosmicThinPartsCollideLikeTheirModels](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L336) | 維持 | `Math.abs(box.minX * 16 - (double)c[1]) < 1.0E-6 && Math.abs(box.minY * 16 - (double)c[2]) < 1.0E-6 && Math.abs(box.maxX * 16 - (double)c[3]) < 1.0E-6 && Math.abs(box.maxY * 16 - (double)c[4]) < 1.0E-6` |
| [cosmicFacilitiesPlayFormationEffect](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CosmicChamberGameTests.java#L352) | 維持 | `io.github.genichimaruo.singulo.multiblock.FormationEffect.queuedNear(h.getLevel(), h.absolutePos(C), 16)` |

### CreativeTabGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [registeredCreativeItemsFollowGeneratedOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/test/CreativeTabGameTests.java#L14) | 維持 | `new HashSet<>(actual).size() == actual.size()` ／ `!eggs \|\| id.endsWith("_spawn_egg")` |

### DroneGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [droneCrateRangeFollowsBatteryTier](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L74) | 維持 | `DroneCrateItem.range(1) == 160 && DroneCrateItem.range(2) == 760 && DroneCrateItem.range(3) == 3160` ／ `ItemStack.isSameItemSameComponents(packed, new ItemStack(SinguloItems.PACKING_CRATE.get()))` |
| [dispatchChoosesNearestDroneAndPreservesTieOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L100) | 維持 | 失敗時のメッセージ「Closer returning drone did not receive the new job」 ／ `DroneStationBlockEntity.call(level, port, owner, to) == null && loaded.stage == DroneNetwork.RETURN` |
| [dronePortPacksCargoAndPaysByDistance](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L149) | 維持 | `a.currentProblem() == DronePortBlockEntity.S_NO_CARGO` ／ `a.currentProblem() == DronePortBlockEntity.S_NO_DRONE && !a.send()` |
| [dronePortRejectsOutOfRangeAndForeignTargets](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L181) | 維持 | `a.problem() == DronePortBlockEntity.S_OUT_OF_RANGE && !a.send()` ／ `a.problem() == DronePortBlockEntity.S_NO_DESTINATION` |
| [droneCarriesCrateBetweenPorts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L202) | 維持 | `sent[0]` ／ `highest[0] >= 2.0` |
| [jetDroneDeliversFaster](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L248) | 維持 | `arrive[1] < arrive[0] * 0.7` ／ `drones.size() == 1 && drones.get(0).kind() == DroneKind.JET` |
| [stationPrintsTheKindOfItsMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L284) | 維持 | `drones.size() == 1 && drones.get(0).printed()` ／ 失敗時のメッセージ「Memory slot rejects a kind」 |
| [packedCratesStayOutOfContainerItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L302) | 維持 | `empty.canFitInsideContainerItems()` ／ `!(shulker.canPlaceItemThroughFace(0, packed, null))` |
| [brokenStationReturnsKitsOfFlyingDrones](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L315) | 維持 | `kits == 2` ／ `net.flight(back.id) == null && out.station == null` |
| [cancelRefundsEvenWhenStorageIsFull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L337) | 維持 | `a.send()` ／ `a.energy().receiveEnergy(1000, false) == 0` |
| [guardDroneRemembersItsDockAfterReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L358) | 維持 | `loaded.hasRestriction() && loaded.getRestrictCenter().equals(dock) && loaded.getRestrictRadius() == GuardDockBlockEntity.HOME_RADIUS` |
| [rotatedPortUpdatesAndroidFaces](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L373) | 維持 | `before == port.androidItems(net.minecraft.core.Direction.EAST)` ／ `before != port.androidItems(net.minecraft.core.Direction.EAST)` |
| [stationAutomationOnlyAcceptsKits](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L389) | 維持 | `handler != null` ／ `handler.insertItem(DroneStationBlockEntity.SLOT_PHASE, new ItemStack(item("drone_phase_upgrade")), true).getCount() == 1` |
| [redirectedVirtualFlightUsesItsKindSpeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L408) | 維持 | `f.arriveAt - now == expect` ／ `f.progress == 0 && f.progress(now) < 0.01F` |
| [unpackingInCreativeKeepsOverflow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L431) | 維持 | `left == 5` |
| [brokenDestinationCancelsStagedShipment](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L448) | 維持 | `a.send()` ／ `count(a, DronePortBlockEntity.SLOT_CARGO, DronePortBlockEntity.CARGO, Items.IRON_INGOT) == 9` |
| [virtualPickupMaterializesAtALoadedPort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L471) | 維持 | `!(a.staged().isEmpty())` ／ `!(ours(h, new BlockPos(1, 1, 1)).isEmpty())` |
| [flightIndexFollowsChanges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L501) | 維持 | `net.flightOf(s, 1) == f && net.flightOf(s, 0) == null && net.flights().contains(f)` ／ `!net.flights().contains(f)` |
| [virtualFlightMaterializesAndUnloads](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L526) | 維持 | `count(b, DronePortBlockEntity.SLOT_RECEIVE, DronePortBlockEntity.RECEIVE, Items.EMERALD) == 12` ／ `f.stage == DroneNetwork.RETURN && f.crate.isEmpty()` |
| [brokenDestinationReroutesOrDropsPackedCrate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L545) | 維持 | `f.to.equals(from) && f.from.equals(to) && !f.crate.isEmpty()` ／ `drops.size() == 1 && DroneCrateItem.contents(drops.get(0).getItem()).get(0).getCount() == 30` |
| [removingDestinationDuringPickupReturnsLoadedCrate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L569) | 維持 | `source.send()` ／ `flight == null \|\| flight.crate.isEmpty()` |
| [arrivedCrateKeepsOverflow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L595) | 維持 | `count(b, DronePortBlockEntity.SLOT_RECEIVE, DronePortBlockEntity.RECEIVE, Items.STONE) == 9 * 64 && left == 64 - 36` ／ `h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty()` |
| [dronePortAutoEjectsReceivedItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L615) | 維持 | `chest.isEmpty()` ／ `port.sidedItems(net.minecraft.core.Direction.DOWN).extractItem(DronePortBlockEntity.SLOT_RECEIVE + 1, 5, true).isEmpty()` |
| [droneEntersRoomThroughDoorway](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L661) | 維持 | `sent[0]` ／ `count(b, DronePortBlockEntity.SLOT_RECEIVE, DronePortBlockEntity.RECEIVE, Items.REDSTONE) == 20` |
| [phaseUpgradeReachesSealedRoom](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L689) | 維持 | `count(b, DronePortBlockEntity.SLOT_RECEIVE, DronePortBlockEntity.RECEIVE, Items.LAPIS_LAZULI) == 0` ／ `!(glowWhileLoading[0])` |
| [arrivedCratesStack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L732) | 維持 | `a.items().getStackInSlot(DronePortBlockEntity.SLOT_CRATES).getCount() == 5` ／ `stacks == 1 && total == 2` |
| [dronePortCrateOnlyFace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L764) | 維持 | `below.insertItem(DronePortBlockEntity.SLOT_CRATES, new ItemStack(SinguloItems.PACKING_CRATE.get(), 4), false).isEmpty()` ／ `port.items().getStackInSlot(DronePortBlockEntity.SLOT_CRATES).getCount() == 4` |
| [productionUpgradesAddOneDroneEach](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L788) | 維持 | `station.units() == 1` ／ `rest.getCount() == 1 && station.items().getStackInSlot(DroneStationBlockEntity.SLOT_PRODUCTION).getCount() == 2` |
| [droneChainsToTheNextWaitingJob](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L805) | 維持 | `sent[0]` ／ `chained[0]` |
| [dismantledDroneReturnsItsKit](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L846) | 維持 | `drones.size() == 1 && drones.get(0).idle()` ／ `drones.size() == 1 && station.items().getStackInSlot(DroneStationBlockEntity.SLOT_KIT).getCount() == 1` |
| [dronePortAutoSendsAtThreshold](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L885) | 維持 | `DronePortBlockEntity.AUTO_THRESHOLDS[a.autoMode()] == 64` ／ `h.absolutePos(new BlockPos(6, 1, 1)).equals(a.stagedTo() != null ? a.stagedTo() : a.shipments().get(0).to)` |
| [guardDockDropsDroneMemoryOnlyForPlayerKills](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L918) | 維持 | `wave.size() == dock.waveSize()` ／ `drops.size() == 1` |
| [upperKindsDropOnlyFromUpperFacilities](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L940) | 維持 | `seen[1].equals(java.util.EnumSet.of(DroneKind.ROTOR))` ／ `drops.size() == 1` |
| [guardDockWithoutPlayerKillsDropsNoMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L972) | 維持 | `dock.aliveDrones() == 0` ／ `h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(dockPos)).inflate(4), (e)->e.getItem().is(item("drone_memory"))).isEmpty()` |
| [emptyCratesCanReturnAsCargoWithoutUsingTheReserve](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneGameTests.java#L988) | 維持 | `net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(input, new ItemStack(SinguloItems.PACKING_CRATE.get(), 5), false).isEmpty()` ／ `a.cancel() && a.items().getStackInSlot(0).getCount() == 2` |

### DroneRegressionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [cargoSurvivesVirtualArrivalAfterStationBreak](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneRegressionGameTests.java#L15) | 維持 | `f.station == null` ／ `received == 5 && net.flight(f.id) == null` |
| [distantFlightDoesNotLoadDestinationChunk](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneRegressionGameTests.java#L48) | 維持 | `level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) == null` ／ `!(loaded)` |
| [droneStopsWhenWallIsBuiltAcrossCachedRoute](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneRegressionGameTests.java#L64) | 維持 | `!(crossed)` |
| [nonOwnerCannotChangeDronePortSidesThroughPayload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DroneRegressionGameTests.java#L84) | 維持 | `!(port.mayOperate(player))` ／ `port.sides().packed() == before` |

### DyeStationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [dyeStationCostFollowsTheColor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DyeStationGameTests.java#L25) | 維持 | `Arrays.equals(RgbDyeStationBlockEntity.cost(16711680), new int[]{4, 0, 0, 0, 0})` ／ `Arrays.equals(RgbDyeStationBlockEntity.cost(8421504), new int[]{0, 0, 0, 2, 2})` |
| [dyeStationTurnsDyesIntoInkAndDyes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/DyeStationGameTests.java#L36) | 維持 | `!(RgbDyeStationBlockEntity.accepts(RgbDyeStationBlockEntity.RED, new ItemStack(Items.BLUE_DYE)))` ／ `red == 1 && helmet` |

### EnergyStorageGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [highGenerationSaturatesWithoutOverflowOrExtraNotifications](../../src/gameTest/java/io/github/genichimaruo/singulo/test/EnergyStorageGameTests.java#L13) | 維持 | `energy.getEnergyStored() == 200000000 && changes[0] == 1` ／ `energy.getEnergyStored() == 199999940 && changes[0] == 3` |

### ExtrasGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [microBlackHoleSwallowsAndVanishes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtrasGameTests.java#L35) | 維持 | `zombie.isRemoved()` ／ `hole.isRemoved()` |
| [microBlackHoleResistsExternalRemoval](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtrasGameTests.java#L50) | 維持 | `!(hole.isRemoved())` ／ `holes.get().isEmpty()` |
| [rogueBlackHoleEvaporates](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtrasGameTests.java#L76) | 維持 | `helper.assertBlockNotPresent(SinguloBlocks.ROGUE_BLACK_HOLE.get(), pos)` |
| [rogueBlackHoleLifetimeIsAboutSixHours](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtrasGameTests.java#L86) | 維持 | `Math.abs(seconds / 3600 - 6) < 0.1` |
| [settingsCardCopiesSides](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtrasGameTests.java#L95) | 維持 | `to.itemSides().packed() == from.itemSides().packed()` |

### ExtremeBalanceGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [externalRecipeUsesItsOwnStageAndKeepsJsonValues](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L50) | 維持 | `r.time() == 25 && r.energy() == 420 && raw.time() == 100` ／ `r.time() == Integer.MAX_VALUE && r.energy() == 0` |
| [transportLimitsRemainLongAndIndependent](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L76) | 維持 | 失敗時のメッセージ「Conduit limits narrowed or crossed tiers」 |
| [androidOversizedTanksAndChargeCanBeUsedAfterDowngrade](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L96) | 維持 | `android.maxCharge() == Integer.MAX_VALUE && android.charge() == Integer.MAX_VALUE` ／ 失敗時のメッセージ「Downgrade lost stock or charge」 |
| [droneCapsuleSurvivesSmallerPortAndShippingCostCannotWrap](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L122) | 維持 | `!DroneCrateItem.canReach(1, 1) && DroneCrateItem.cost(2) == Integer.MAX_VALUE` ／ 失敗時のメッセージ「Shrinking a capsule or port destroyed remaining cargo」 |
| [forgeKeepsSavedPhaseScaleAndDedicatedTankSurplus](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L171) | 維持 | 失敗時のメッセージ「Configured forge preview or tank differs」 ／ `forge.duration(JetForgeBlockEntity.FOCUS) == 90` |
| [extremeStockSurvivesDowngradeAndDropsOnePackedMachine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L206) | 維持 | `machine.items().insertItem(slot, item("assembly_stock_upgrade", Integer.MAX_VALUE), false).isEmpty()` ／ `restored.assemblyGrid().getStackInSlot(0).getCount() == Integer.MAX_VALUE && restored.items().getStackInSlot(slot).getCount() == Integer.MAX_VALUE` |
| [overclockBatchChargesEachOperationAndHandlesBothSpeedExtremes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L243) | 維持 | `m.energy().getMaxEnergyStored() == Integer.MAX_VALUE` ／ 失敗時のメッセージ「Very slow overclock or saturated FE/t did not work」 |
| [repeatedFluidIngredientsReserveEachMillibucketOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L280) | 維持 | `diagnosis.kind() == MachineDiagnosis.Kind.MISSING && diagnosis.lines().contains(missing)` ／ `fluids.getFluidInTank(0).isEmpty() && machine.items().getStackInSlot(machine.type().outputSlot()).getCount() == 1` |
| [bulkRecipePaysRealItemAndFluidQuantities](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L322) | 維持 | `io.insertItem(0, item("zinc_dust", 1000007), false).isEmpty()` ／ `io.getStackInSlot(out).getCount() == 600 && io.getStackInSlot(0).isEmpty()` |
| [largeGeneratorRateAndRecipeNumbersRoundTrip](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L387) | 維持 | `reactor.energy().getEnergyStored() == Integer.MAX_VALUE && reactor.slotsData().getInt(GeneratorSlotsMenu.D_RATE_WHOLE) == Integer.MAX_VALUE` ／ 失敗時のメッセージ「Numeric labels grew beyond their display width」 |
| [hugeBossHealthAccumulatesSubPixelHitsAndScalesAttacks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ExtremeBalanceGameTests.java#L423) | 維持 | `boss.effectiveMaxHealth() > 1.0E9 && boss.getHealth() == boss.getMaxHealth()` ／ `target.isDeadOrDying()` |

### FactoryGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [linesShieldTheFoundry](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L106) | 維持 | `f.lineCount() == 4` ／ 失敗時のメッセージ「封印核がラインを元の向きで直さない」 |
| [foundryDefeatUnsealsVault](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L133) | 維持 | `helper.getBlockState(new BlockPos(5, CONVEYOR_Y, CONVEYOR_Z)).getValue(FactoryConveyorBlock.RUNNING)` ／ `!(helper.getBlockState(hull).getValue(io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock.SEALED))` |
| [conveyorsCarryAndReverse](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L163) | 維持 | `box.getX() > startX + 1.0` ／ `s.getValue(FactoryConveyorBlock.FACING) == Direction.WEST` |
| [laserSkimsTheFloor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L189) | 維持 | `low.getHealth() < low.getMaxHealth()` ／ `high.getHealth() >= high.getMaxHealth()` |
| [pressSlamsAndSlows](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L209) | 維持 | `in.getHealth() < in.getMaxHealth() && in.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)` ／ `out.getHealth() >= out.getMaxHealth()` |
| [armGrabsAndThrows](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L227) | 維持 | `z.getHealth() < z.getMaxHealth()` ／ `rise[0] > 0.5` |
| [linesPrintMassAndPrototypes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L247) | 維持 | `mass.size() == FoundryOverseer.MAX_MASS` ／ 失敗時のメッセージ「量産型に試作機の型が混じった」 |
| [foundryCoreSummonsAwakened](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L281) | 維持 | `core.awaken(helper.getLevel()) == null` ／ `Math.abs(boss.effectiveMaxHealth() - expected) < 1.0` |
| [compassFindsFactoryAfterResearchBuilding](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryGameTests.java#L302) | 維持 | `!(io.github.genichimaruo.singulo.item.ExplorerCompassItem.targets(compass).contains("android_lab"))` ／ `io.github.genichimaruo.singulo.item.ExplorerCompassItem.targetId(compass).equals("culture_facility")` |

### FactoryLoadGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [circulatingSmesCellsConserveEnergyAndAppearOnMonitor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryLoadGameTests.java#L24) | 維持 | `level.getBlockState(pos).getValue(AbstractMachineBlock.LIT)` ／ `snapshot.stored() == expected` |

### FactoryMonitorGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [monitorSendsNearestStationsAndCountsAllTheirEnergy](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryMonitorGameTests.java#L31) | 維持 | 失敗時のメッセージ「Station energy or capacity missing from the totals」 ／ 失敗時のメッセージ「Monitor did not keep the nearest stations」 |
| [monitorTracksBrokenAndRepairedGenesisEngine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryMonitorGameTests.java#L74) | 維持 | `core.formed()` ／ `!(snapshot.stalled().stream().anyMatch((e)->e.pos().equals(core.getBlockPos())))` |
| [monitorListsStalledMachinesAndDrones](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryMonitorGameTests.java#L106) | 維持 | `s.stalled().stream().anyMatch((e)->e.pos().equals(h.absolutePos(b)) && e.state() == MachineReport.State.BROKEN)` ／ 失敗時のメッセージ「The snapshot changes when sent」 |

### FactoryOperationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [fuelCellConsumesOnlyWhatFitsInBuffer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryOperationGameTests.java#L39) | 維持 | `cell.energy().getEnergyStored() == 50000 && cell.rate() == 4800 && cell.hydrogen().getFluidAmount() == 9000 && cell.oxygen().getFluidAmount() == 4500` |
| [automatedCapsulePourDebitsTheUsedStack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryOperationGameTests.java#L59) | 維持 | `tank.getFluidAmount() == tank.getCapacity() && FluidCapsuleItem.fluid(capsule).getAmount() == 800` ／ `tank.getFluidAmount() == 800 && ItemStack.isSameItemSameComponents(capsule, empty)` |
| [fuelCellPowersMachineBeforeDirectPump](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryOperationGameTests.java#L81) | 維持 | `machine.energy().getEnergyStored() == 200 && sink.sendTank().isEmpty()` ／ `sink.sendTank().getFluidAmount() > 0` |
| [energyExportDoesNotLoadAdjacentChunk](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryOperationGameTests.java#L104) | 維持 | `!level.isLoaded(pos.east())` ／ `reactor.state() == PenroseReactorBlockEntity.State.UNFORMED` |
| [reactorSharesOutputLimitAcrossPushAndPull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryOperationGameTests.java#L132) | 維持 | `output.extractLong(100, false) == 0` ／ `TimeFields.state(level, fieldProbe) == 0 && !PenroseReactorBlockEntity.runningPositions(level).contains(reactor.getBlockPos())` |
| [surveyReceivesFullHorizonDuctRate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FactoryOperationGameTests.java#L170) | 維持 | `inlet.fill(water, FluidAction.EXECUTE) == Integer.MAX_VALUE` ／ `display.flowRate() == 4000000000L` |

### FluidLogisticsGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [pipeTiersCarryMoreAndConnectToEachOther](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L59) | 維持 | `tiers[i].capacity() > tiers[i - 1].capacity() && tiers[i].profile().tube >= tiers[i - 1].profile().tube` ／ `stats != null && stats[0] == 4` |
| [longPipeRunCollapsesIntoOneStretch](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L79) | 維持 | `stats != null && stats[0] == 15 && stats[1] == 1 && stats[2] == 2` ／ `taker.automationFluids().getFluidInTank(0).getAmount() + taker.automationFluids().getFluidInTank(1).getAmount() >= 2000` |
| [narrowestPipeLimitsTheFlow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L108) | 維持 | `now + from[lane].receiveTank().getFluidAmount() == 64000` ／ `biggest[1] == 64000` |
| [pipeFillSimulatesSharedCapacityWithoutMovingFluid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L138) | 維持 | `handler != null && handler.fill(offer, IFluidHandler.FluidAction.SIMULATE) == 7000` ／ 失敗時のメッセージ「A full transfer cycle created fluid or exposed a drain」 |
| [fluidCapsulesStackOnlyWhenEmpty](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L162) | 維持 | `DroneCrateItem.isFluid(empty) && DroneCrateItem.tier(empty) == 1 && !DroneCrateItem.packed(empty)` ／ `DroneCrateItem.displayTier(new ItemStack(SinguloItems.LARGE_BATTERY_FLUID_CAPSULE.get())) == 6 && DroneCrateItem.range(3) == 3160` |
| [capsulePoursBeforeFluidPortOpensItsMenu](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L177) | 維持 | `port.sendTank().getFluidAmount() == 64000 && FluidCapsuleItem.fluid(player.getMainHandItem()).getAmount() == 500` ／ `ItemStack.isSameItemSameComponents(emptied, fresh)` |
| [sourcePumpCountsSharedTankRoomOnlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L225) | 維持 | `h.getBlockState(water).getFluidState().isSource()` ／ `port.sendTank().getFluidAmount() == 64000` |
| [sourcePumpDoesNotSumDifferentReservoirPortWrappers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L249) | 維持 | `reservoir.ready()` ／ `reservoir.tank().getFluidAmount() == reservoir.tankCapacity() - 500` |
| [fluidPortPacksCancelsAndKeepsToFluidPorts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L277) | 維持 | `targets.equals(List.of(h.absolutePos(new BlockPos(5, 1, 1))))` ／ 失敗時のメッセージ「Cancel did not restore fluid, capsule and power」 |
| [droneCarriesFluidCapsuleBetweenPorts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L305) | 維持 | `sent[0]` ／ `DroneNetwork.get(h.getLevel()).flightOf(h.absolutePos(STATION), 0) == null` |
| [flowingPipeShowsItsFluid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L336) | 維持 | 失敗時のメッセージ「Flow not shown: state 」 |
| [brokenFluidPortKeepsItsTanks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L355) | 維持 | `drops.size() == 1` ／ `placed.sendTank().getFluidAmount() == 12000 && placed.receiveTank().getFluidAmount() == 90000` |
| [wrenchTakesBackAPipeRun](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidLogisticsGameTests.java#L380) | 維持 | `h.getBlockState(new BlockPos(x, 1, 2)).isAir()` ／ `player.getInventory().countItem(SinguloBlocks.VACUUM_JACKETED_PIPE.get().asItem()) == 4` |

### FluidPipeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [fluidPipeSurveyReportsActualDirectionAndBlockedState](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L82) | 維持 | `pipe.visualState() == 1 && pipe.visualAmount() > 0` ／ `pipe.visualState() == 2 && pipe.visualAmount() == 0 && pipe.inMask() == 0 && pipe.outMask() == 0` |
| [everyFluidTravelsToWhatUsesIt](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L107) | 維持 | `amount(from.automationFluids(), fluid) == 0` ／ `noReceiver.isEmpty()` |
| [heliumReachesCoolingTowerThroughPort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L163) | 維持・入力 `Blueprints.Kind.COOLING_TOWER, new BlockPos(2, 1, 2), 7, 1, SinguloFluids.get("helium")` | `deliverThroughPort` 内 `target.structureSize() == size` ／ `deliverThroughPort` 内 `amount(target.automationFluids(), fluid) == 500` |
| [lavaReachesCoolingTowerThroughPort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L168) | 維持・入力 `Blueprints.Kind.COOLING_TOWER, new BlockPos(2, 1, 2), 7, 1, Fluids.LAVA` | `deliverThroughPort` 内 `target.structureSize() == size` ／ `deliverThroughPort` 内 `amount(target.automationFluids(), fluid) == 500` |
| [axionReachesCasimirCavityThroughPort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L173) | 維持・入力 `Blueprints.Kind.CASIMIR_CAVITY, new BlockPos(7, 2, 3), 5, 3, SinguloFluids.get("axion_condensate")` | `deliverThroughPort` 内 `target.structureSize() == size` ／ `deliverThroughPort` 内 `amount(target.automationFluids(), fluid) == 500` |
| [coolingTowerOutputLeavesThroughPort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L179) | 維持 | `tower.structureSize() == 7` ／ `receiver.sendTank().getFluidAmount() == 700 && amount(tower.automationFluids(), nitrogen) == 0` |
| [transferConservesFluid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L211) | 維持 | `amount(giver.automationFluids(), Fluids.WATER) + amount(taker.automationFluids(), Fluids.WATER) == 3000` ／ `amount(taker.automationFluids(), Fluids.WATER) == 3000` |
| [unusedFluidDoesNotEnterInputTank](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L226) | 維持 | `amount(taker.automationFluids(), SinguloFluids.get("hydrogen")) == 0` ／ `amount(giver.automationFluids(), SinguloFluids.get("hydrogen")) == 1000` |
| [inputTanksAreNotDrained](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L242) | 維持 | `amount(empty.automationFluids(), Fluids.WATER) == 0` ／ `amount(cryo.tank(), SinguloFluids.get("liquid_nitrogen")) <= nitrogen && amount(empty.automationFluids(), SinguloFluids.get("liquid_nitrogen")) == 0` |
| [storesDoNotSloshBetweenEachOther](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L264) | 維持 | `ta.amount() == 3000 && tb.amount() == 1000` ／ `ta.amount() == 0 && tb.amount() == 4000` |
| [pipeLeavesAdjacentWaterSourceInPlace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L291) | 統合・空と満杯の独立配管 | `capacity > 0 && full.fill(new FluidStack(Fluids.WATER, capacity), IFluidHandler.FluidAction.EXECUTE) == capacity` ／ `h.getBlockState(fullSource).getFluidState().isSourceOfType(Fluids.WATER)` |
| [cuttingThePipeStopsTheFlow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L317) | 維持 | `amount(taker.automationFluids(), Fluids.WATER) == 0` ／ `amount(taker.automationFluids(), Fluids.WATER) == 500` |
| [machineSwitchControlsPipeFlow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L334) | 維持 | `amount(giver.automationFluids(), Fluids.WATER) == 600` ／ `amount(taker.automationFluids(), Fluids.WATER) == 600` |
| [machineSideSettingsAreRespected](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FluidPipeGameTests.java#L352) | 維持 | `amount(taker.automationFluids(), Fluids.WATER) == 0` ／ `!h.getBlockState(firstPipe).getValue(io.github.genichimaruo.singulo.cable.CableBlock.CONNECTIONS.get(Direction.WEST))` |
| fullReceiverLeavesSourceInPlace | 独立ケースを削除 | 同じ初期条件・40 tick後の判定を上記の `pipeLeavesAdjacentWaterSourceInPlace` に移した。 |

### FoodPrinterGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [malformedPasteIsEmpty](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FoodPrinterGameTests.java#L24) | 維持 | `decoded.kind() == -1 && decoded.amount() == 0` ／ `item.getBarColor(c) == FoodPaste.COLORS[kind]` |
| [foodPrinterTurnsIngredientsIntoPaste](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FoodPrinterGameTests.java#L64) | 維持 | `FoodPaste.kindOf(new ItemStack(Items.COOKED_BEEF)) == FoodPaste.PROTEIN` ／ `items.getStackInSlot(FoodPrinterBlockEntity.INGREDIENT + FoodPaste.SWEET).getCount() == 1` |
| [foodPrinterPrintsWithPasteAndPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FoodPrinterGameTests.java#L112) | 維持 | `printer.printing() == steak.ordinal() && printer.progress() == steak.ticks() / 2` ／ `printer.selected() == FoodPrinterBlockEntity.AUTO` |
| [foodPrinterRefillsWhatIsShort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FoodPrinterGameTests.java#L152) | 維持 | `printer.paste(FoodPaste.SWEET) == 6 && printer.paste(FoodPaste.PROTEIN) == 0` ／ `printer.state() == FoodPrinterBlockEntity.S_NO_POWER` |
| [foodPrinterAutomationAndBreakingKeepPaste](../../src/gameTest/java/io/github/genichimaruo/singulo/test/FoodPrinterGameTests.java#L195) | 維持 | `automation.insertItem(FoodPrinterBlockEntity.CARTRIDGE + FoodPaste.SWEET, cartridge(FoodPaste.SWEET, 20), false).isEmpty()` ／ `kept` |

### GalaxyTraitsGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [materialsShapeTheGalaxyAndSeedsMakeMore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GalaxyTraitsGameTests.java#L28) | 維持 | `GalaxyTraits.dye(red) == DyeColor.RED && GalaxyTraits.form(red) == GalaxyTraits.SPIRAL` ／ `tag.getBoolean("reborn")` |

### GenesisGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [formsAndKindlesWithSeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L39) | 維持 | `core.formed() && core.stage() == GenesisCoreBlockEntity.CRADLE` ／ `first == max && second == 0` |
| [missingPylonStaysUnformed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L58) | 維持 | `!(core.formed())` ／ `core.stage() == GenesisCoreBlockEntity.UNFORMED` |
| [redstoneStopsTheFeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L71) | 維持 | `core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed()))` ／ `core.feeding()` |
| [screenTogglesFeedAndHandsOutput](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L91) | 維持 | `core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed()))` ／ `player.getInventory().countItem(Items.DIAMOND) == 5` |
| [completedCoreRemembersAndPicksFromScreen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L117) | 維持 | `core.template().is(Items.DIAMOND)` ／ `moved.template().is(Items.EMERALD)` |
| [hugeInputSettingStillAccepts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L159) | 維持 | `core.energy().receiveLong(1, false) == 1` |
| [templateIsThePlainItem](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L179) | 維持 | `core.chooseTemplate(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), fancy)` ／ `core.template().is(Items.DIAMOND) && !core.template().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)` |
| [legacyTemplateLoadsAsPlainItem](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L198) | 維持 | `core.template().is(Items.TRIDENT) && ItemStack.isSameItemSameComponents(core.template(), new ItemStack(Items.TRIDENT))` ／ `GenesisCoreBlockEntity.remembersUniverse(drop)` |
| [synthesisCostScalesByRarity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L234) | 維持 | `stone != null && stone.tier() == 0` ／ `base >= 1000000000L` |
| [synthesizedItemsNeverFeedAProfit](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GenesisGameTests.java#L265) | 補強・合成表、加工表、比較対象を必須化 | `!cost.isEmpty() && !steps.isEmpty()` ／ `bad.isEmpty()` |

### GlassFamilyGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [differentGlassesHideSharedFaces](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GlassFamilyGameTests.java#L24) | 維持 | `pair[0].skipRendering(pair[1], Direction.EAST) && pair[1].skipRendering(pair[0], Direction.WEST)` ／ `collapsarStar.skipRendering(mixed, Direction.NORTH) && mixed.skipRendering(collapsarStar, Direction.SOUTH)` |

### GlassStairsWaterGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [glassStairsHoldWaterInTheOpenPart](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GlassStairsWaterGameTests.java#L22) | 維持 | `GlassJoin.filledOctants(north) == 63` ／ `glass == ((GlassJoin.filledOctants(north) >> i & 1) != 0)` |
| [glassWallsHoldWaterAroundThePostAndArms](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GlassStairsWaterGameTests.java#L70) | 維持 | `wall instanceof GlassJoin.Wall` ／ `h.getLevel().getFluidState(h.absolutePos(at)).is(Fluids.WATER)` |
| [glassWallsCapOnlyTowardOtherWalls](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GlassStairsWaterGameTests.java#L96) | 維持 | `m.getValue(net.minecraft.world.level.block.WallBlock.EAST_WALL) != net.minecraft.world.level.block.state.properties.WallSide.NONE` ／ `(wall.caps(w, h.getLevel(), h.absolutePos(west)) >> Direction.EAST.get2DDataValue() & 1) == 0` |
| [androidGlassWallsStackWithoutSeams](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GlassStairsWaterGameTests.java#L125) | 維持 | `gate.seamless() && barrier.seamless()` ／ `GlassJoin.Wall.continuesInto(post, span, Direction.UP, Direction.UP, 0.5, 0.5)` |

### GravityPanelGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [receiverPowersNearestPanelsFirst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L32) | 維持 | `be.panels() == 5` ／ `powered(helper, new BlockPos(x, 1, 1)) == want` |
| [panelsStopWhenReceiverIsRemoved](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L54) | 維持 | `powered(helper, panel)` ／ `!(powered(helper, panel))` |
| [impactGeneratorAbsorbsFallAndPowersPanels](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L78) | 維持 | `pig.getHealth() == health` ／ `powered(helper, new BlockPos(3, 1, 2)) && powered(helper, new BlockPos(4, 1, 2))` |
| [oneOfSeveralReceiversPowersAllPanels](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L109) | 維持 | `powered(helper, new BlockPos(x, 1, 1))` ／ `r[0].panels() == 6 && r[0].activePanels() == 6` |
| [nearestReceiverPaysForEachPanel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L129) | 維持 | `r[0].supplyingPanels() == 3 && r[1].supplyingPanels() == 3` |
| [fartherReceiverCoversWeakSupply](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L145) | 維持 | `powered(helper, new BlockPos(x, 1, 1))` ／ `r[0].supplyingPanels() == 1 && r[1].supplyingPanels() == 5` |
| [impactGeneratorFeedsCables](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L164) | 維持 | `cap != null && cap.canExtract() && !cap.canReceive()` ／ `kiln.energy().getEnergyStored() > 0 && be.stored() < 5000` |
| [impactGeneratorOutputIsSharedAcrossFaces](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L185) | 維持 | `sent == io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity.PUSH_PER_TICK` ／ `next > 0 && next <= 3L * io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity.PUSH_PER_TICK` |
| [panelsJoinOnlyTheSameKind](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L214) | 維持 | `a.getValue(GravityPanelBlock.CONNECTIONS.get(Direction.EAST))` ／ `!(a.getValue(GravityPanelBlock.CONNECTIONS.get(Direction.WEST)))` |
| [standingOnPoweredPanelChangesGravityUntilLanding](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GravityPanelGameTests.java#L227) | 維持 | `GravityEffects.current(stand) == GravityPanelBlock.Kind.LOW` ／ `GravityEffects.current(stand) == null` |

### GuideGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [decodedRecordsUnlockInOrder](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L26) | 維持 | `AncientRecords.decoded(player).equals(GeneratedContent.RECORDS.subList(0, 2))` ／ `rec.isEmpty()` |
| [advancementsAreLoaded](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L44) | 補強・全進捗を実サーバーの登録内容と照合 | `h != null` ／ `advancements.get(id) != null` |
| [milestonesMatchAndDoNotRequireParents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L75) | 維持 | `done(player, "foundry")` ／ `done(player, "awakened_foundry")` |
| [memoryAdvancementsUseAnyAndAllCorrectly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L91) | 維持 | `!(done(player, "android_prototypes"))` ／ `done(player, "android_memory")` |
| [hiddenCollectionRemembersEachAndroidMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L115) | 維持 | `achievement.value().display().orElseThrow().isHidden()` ／ `progress.isDone()` |
| [offlineMilestonesSurviveSaveAndAreDeliveredOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L138) | 維持 | `saved.getList("pending", net.minecraft.nbt.Tag.TAG_COMPOUND).stream().anyMatch((t)->((net.minecraft.nbt.CompoundTag)t).getUUID("owner").equals(owner))` ／ 失敗時のメッセージ「通知後にも本人の保留データが残った」 |
| [printingAndDeliveryEmitOwnerMilestones](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L166) | 維持 | `!(done(player, "android_printed") \|\| done(player, "android_delivery"))` ／ `done(player, "android_delivery")` |
| [normalBossCreditsSurvivingChallengers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GuideGameTests.java#L199) | 維持 | `done(first, "foundry") && done(second, "foundry")` ／ `!(done(creative, "foundry"))` |

### GunnerGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [gunnerIsCreativeOnly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L52) | 維持 | `AndroidKind.GUNNER.origin == AndroidKind.Origin.HIDDEN` ／ `!(SinguloItems.TAB_ORDER.stream().anyMatch((i)->i.getId().getPath().equals(id)))` |
| [awakenedFoundryDropsGunnerMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L69) | 維持 | `new net.minecraft.world.item.ItemStack(memory).getRarity() == net.minecraft.world.item.Rarity.EPIC` ／ `withMemory >= 1 && withMemory < kills` |
| [gunnerHasPerksAndCostsMore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L99) | 維持 | `g.packOpen() && !blade.packOpen()` ／ `s.printFe() == fe * 3 / 2` |
| [railgunPiercesLine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L129) | 維持 | `hit == 2` ／ `aside.getHealth() == 200` |
| [railgunStopsAtWall](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L146) | 維持 | `hit == 1 && first.getHealth() < 200` ／ `preview.distanceTo(g.railTo()) < 0.001` |
| [gunnerFightsWithPistolAndRailgun](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L167) | 維持 | `seen.contains(GunnerAndroid.STATE_SHOT)` ／ `target.getHealth() < 200` |
| [pistolBurstHitsEveryShot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L194) | 維持 | `g.shoot(helper.getLevel(), target)` ／ `health[shot] - health[shot + 1] == 4` |
| [gunnerReturnsMovingPartsAfterLosingTarget](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L220) | 維持 | `gun.state() == GunnerAndroid.STATE_RAIL_ASSEMBLE` ／ `gun.state() == GunnerAndroid.STATE_IDLE` |
| [gunnerFinishesRecoilBeforeVictoryTwirl](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L234) | 維持 | `gun.state() == GunnerAndroid.STATE_RAIL_CHARGE` ／ `gun.state() == GunnerAndroid.STATE_IDLE && gun.gesture() == GunnerAndroid.GESTURE_TWIRL` |
| [pistolNeedsLineOfSight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/GunnerGameTests.java#L251) | 維持 | `g.shoot(helper.getLevel(), target)` ／ `target.getHealth() == after` |

### HarnessGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [scopeCleansOnSuccessAndOnlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HarnessGameTests.java#L12) | 維持 | `calls.equals(List.of(2, 1))` |
| [scopeCleansRemainingResourcesWhenCleanupThrows](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HarnessGameTests.java#L21) | 維持 | `calls.equals(List.of(1))` |
| [failedFixtureReleasesItsLoggedInPlayer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HarnessGameTests.java#L34) | 維持 | `h.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player` ／ `h.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == null && player.isRemoved()` |

### HazardGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [strangeletConvertsBlocksAndBottleContainsIt](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HazardGameTests.java#L39) | 維持 | `s.converted() >= 1` ／ `drops.stream().anyMatch((e)->e.getItem().is(SinguloBlocks.SIMPLE.get("strange_matter").get().asItem()))` |
| [handheldScannerKeepsMarkAndHiddenOrderAtCap](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HazardGameTests.java#L70) | 維持 | `ores.size() + ruins.size() == NeutrinoScannerItem.MAX_MARKS && hidden > 0` ／ `result.equals(new NeutrinoScannerItem.Result(ores, ruins, hidden))` |
| [neutrinoScannerFindsOresAndRuins](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HazardGameTests.java#L105) | 維持 | `t1.ores().contains(helper.absolutePos(iron))` ／ `t1.ruins().contains(helper.absolutePos(ruin))` |
| [hydrogenLeakNearFireExplodes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/HazardGameTests.java#L129) | 維持 | `helper.assertBlockNotPresent(Blocks.DIRT, new BlockPos(3, 1, 4))` |

### JetForgeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [jetForgeParallelReservesScaledInputsAndPersistsBatch](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L82) | 維持 | `!(player.isCreative())` ／ `saved.getInt("energy_per_tick") == 1000000000` |
| [jetForgeParallelRespectsOutputSpaceAndCoolant](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L106) | 維持 | `be.phase() != JetForgeBlockEntity.IDLE` ／ 失敗時のメッセージ「Reduced batch consumed wrong resources」 |
| [jetForgeParallelCompletesExactlyFourProducts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L118) | 維持 | `be.items().getStackInSlot(JetForgeBlockEntity.SLOT_OUT).getCount() == 4 && be.result().isEmpty() && be.charged().isEmpty()` ／ `be.consumedTotal() >= 1200000000000L` |
| [jetForgePartCountsMatchTools](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L132) | 維持 | `parts.equals(want)` |
| [jetForgeFormsBreaksAndReforms](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L144) | 維持 | `be.formed() && be.back() == BACK` ／ `be.formed()` |
| [jetForgeFullRunMakesExactlyOneIngot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L172) | 維持 | `be.phase() != JetForgeBlockEntity.IDLE` ／ `be.hasCore()` |
| [jetForgePausesWithoutPowerAndResumes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L198) | 維持 | `be.phase() == JetForgeBlockEntity.IRRADIATE` ／ `be.consumedTotal() == be.energyPerRun()` |
| [jetForgeStructureBreakPausesAndResumes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L230) | 維持 | `!be.formed() && be.hold() == JetForgeBlockEntity.BROKEN` ／ `out.is(item("collapsar_ingot")) && out.getCount() == 1` |
| [jetForgeDoesNotStartWhenBlocked](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L253) | 維持 | `be.phase() == JetForgeBlockEntity.IDLE && be.hold() == JetForgeBlockEntity.NO_CORE` ／ `be.phase() != JetForgeBlockEntity.IDLE` |
| [jetForgeSaveLoadKeepsProgress](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L294) | 維持 | `copy instanceof JetForgeBlockEntity` ／ 失敗時のメッセージ「残りの材料が戻らない」 |
| [jetForgeBreakingControllerReturnsMaterials](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L324) | 維持 | `be.phase() == JetForgeBlockEntity.FOCUS` ／ 失敗時のメッセージ「ブラックホールが炉心に残らない」 |
| [jetForgeIgnitionFormsBlackHole](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L360) | 維持 | `be.formed() && be.blackHole() == JetForgeBlockEntity.BH_NONE` ／ `be.items().getStackInSlot(JetForgeBlockEntity.SLOT_CORE).isEmpty()` |
| [jetForgeIgnitionFailsWithoutPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L379) | 維持 | `be.ignite()` ／ `be.hasSeed()` |
| [jetForgeRemnantIsAbsorbedOnRebuild](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L394) | 維持 | `helper.getLevel().getBlockState(center).is(SinguloBlocks.ROGUE_BLACK_HOLE.get())` ／ `helper.getLevel().getBlockState(center).isAir()` |
| [jetForgeBlackHolePullsMobs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L418) | 維持 | `pig.isRemoved() \|\| pig.position().distanceTo(be.core()) < start[0] - 0.5` |
| [jetForgeBeamDealsHeavyDamage](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L438) | 維持 | `golem.isDeadOrDying() \|\| before - golem.getHealth() >= JetForgeBlockEntity.BEAM_DAMAGE * 0.9F` |
| [jetForgeDrainsHeliumCartridges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L460) | 維持 | `rest.getCount() == 6` ／ `!be.ejectItems().extractItem(1, 64, true).isEmpty()` |
| [heliumCartridgeIsAFluidContainer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L482) | 維持 | `handler != null` ／ `out.getAmount() == 250 && out.getFluid().isSame(helium) && handler.getContainer().is(item("empty_coolant_cartridge"))` |
| [jetForgePortExposesHandlersBeforeForming](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L501) | 維持 | `!(be.formed())` ／ `fluids.fill(new FluidStack(SinguloFluids.get("liquid_helium"), 500), IFluidHandler.FluidAction.EXECUTE) == 500` |
| [jetForgePortsFeedAndEject](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L536) | 維持 | `be.formed()` ／ `n == 3 && be.items().getStackInSlot(JetForgeBlockEntity.SLOT_OUT).isEmpty()` |
| [jetForgeStoppedBeamDoesNotDamage](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L568) | 維持 | `be.hold() == JetForgeBlockEntity.NO_POWER` ／ `golem.getHealth() == health && !golem.isOnFire()` |
| [jetForgeProgressMarksChunkDirtyBetweenPackets](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L596) | 維持 | `be.phaseTicks() == before + 1 && chunk.isUnsaved()` |
| [jetForgeOversizedResultWaitsWithoutLoss](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L613) | 維持 | `be.hold() == JetForgeBlockEntity.OUTPUT_FULL && be.phase() == JetForgeBlockEntity.COOL` ／ `be.items().getStackInSlot(JetForgeBlockEntity.SLOT_OUT).isEmpty() && be.result().getCount() == 65` |
| [jetForgeMissingChunkStaysPausedAcrossSweeps](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L634) | 維持 | `be.hold() == JetForgeBlockEntity.UNLOADED` ／ `be.hold() == JetForgeBlockEntity.OK && be.phaseTicks() > frozen[0]` |
| [jetForgeCassetteInstallsThroughRealClickOnAnyPart](../../src/gameTest/java/io/github/genichimaruo/singulo/test/JetForgeGameTests.java#L666) | 維持 | `io.github.genichimaruo.singulo.multiblock.Blueprints.controllerOf(helper.getLevel(), part) != null` ／ `be.parallelUpgrade()` |

### LabGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [labSkipsUnusableTemplatesAndShallowSites](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L44) | 維持 | `LabLayout.tryCreate(17, (name)->name.equals(LabLayout.BOSS) ? invalid : size.apply(name), 1000, 2000, -30).isEmpty()` ／ `builder.build().pieces().isEmpty()` |
| [labPiecesRecoverIncompleteGeometry](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L61) | 維持 | `restored.size() == 1 && java.util.Arrays.equals(restored.getIntArray(0), LabPower.write(box))` ／ `saved.size() == 2 && saved.getIntArray(0)[4] == 1 && saved.getIntArray(1)[4] == 0` |
| [layoutConnectsEveryRoom](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L105) | 維持 | `names.contains(need)` ／ `seen[i]` |
| [piecesFollowTheLayout](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L171) | 維持 | `pieces.stream().filter((p)->p instanceof LabPieces.AccessShaft).count() == 1` ／ `pieces.get(0).getBoundingBox().isInside(new BlockPos(1000, -29, 2000))` |
| [templatesHaveTheirFixtures](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L212) | 維持 | `t.isPresent()` ／ `count(template(helper, LabLayout.ENTRANCE).orElseThrow(), SinguloBlocks.LAB_TERMINAL.get()) == 1` |
| [reactorRestoresPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L250) | 維持 | `helper.getLevel().getLightEmission(helper.absolutePos(alarm)) > 0` ／ `!(helper.getBlockState(outside).getValue(LabPoweredBlock.POWERED))` |
| [hullWrapsRoomsTwoThick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L285) | 維持 | `!level.getBlockState(c).is(SinguloBlocks.PRESSURE_HULL.get())` ／ `!level.getBlockState(new BlockPos(o.getX() + 1, o.getY() + 1, o.getZ() + 1)).is(SinguloBlocks.PRESSURE_HULL.get())` |
| [accessShaftIsWeldedAtBothEnds](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L309) | 維持 | `level.getBlockState(p).is(SinguloBlocks.WELDED_HATCH.get()) && level.getBlockState(p).getValue(PressureHullBlock.SEALED)` ／ `!(player.hasCorrectToolForDrops(level.getBlockState(top)))` |
| [entranceBuildingStandsOverTheShaft](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L336) | 維持 | `at.apply(0, 6).apply(0).is(SinguloBlocks.LAB_TILES.get())` ／ `at.apply(0, 6).apply(5).is(SinguloBlocks.LAB_PANEL.get()) \|\| at.apply(0, 6).apply(5).is(SinguloBlocks.LAB_PANEL_LINED.get())` |
| [sealedHullCannotBeMined](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L356) | 維持 | `helper.getBlockState(at).getDestroyProgress(player, helper.getLevel(), abs) == 0` ／ `hull > 0 && hull < obsidian` |
| [labIsPlacedAfterSculk](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L376) | 維持 | `lab != null` ／ 失敗時のメッセージ「研究所を置く段階がスカルクの後・木の前でない: 」 |
| [labContainersHoldFittingLoot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L391) | 維持 | `stacks >= min * 20` ／ `info.nbt() != null && info.nbt().getString("LootTable").endsWith("chests/lab_locker")` |
| [vendingMachineSellsForEmeralds](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L437) | 維持 | 失敗時のメッセージ「電力のない自販機で買えた」 ／ `sports != null && sports.is(item("sports_drink"))` |
| [coffeeMakerBrewsAndFillsBottles](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L471) | 維持 | `bottle.getCount() == 4` ／ 失敗時のメッセージ「瓶でコーヒーがくめない」 |
| [drinksGiveTheirEffects](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L500) | 維持 | `haste != null && haste.getAmplifier() == 1` ／ `left.is(net.minecraft.world.item.Items.GLASS_BOTTLE)` |
| [slidingDoorClosesByItself](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L541) | 維持 | `!(passable(helper, at) \|\| passable(helper, at.above()))` ／ `!(open(helper, at) \|\| open(helper, at.above()))` |
| [slidingDoorWaitsForPassersAndRedstone](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L556) | 維持 | `open(helper, wired) && helper.getBlockState(wired.above()).getValue(SlidingDoorBlock.POWERED)` ／ `!(open(helper, wired))` |
| [onlyTheWhiteSlidingDoorIsCraftable](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L579) | 維持 | `!(craftable.test(SinguloBlocks.LAB_DOOR.get().asItem()))` ／ `helper.getBlockState(at).isAir() && helper.getBlockState(at.above()).isAir()` |
| [privateRoomsAndKitchenHaveDoors](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L594) | 維持 | `count(t, SinguloBlocks.LAB_DOOR.get()) == room.getValue()` ／ `all.containsKey(side)` |
| [terminalsHoldRecords](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L615) | 維持 | `lines.length == 2` ／ `key.equals("lab.singulo.log." + expected)` |
| [bothShaftsRemainPresentOnSlopingTerrain](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LabGameTests.java#L627) | 維持 | `pieces.stream().filter((p)->p instanceof LabPieces.Shaft).count() == 1` ／ `pieces.stream().filter((p)->p instanceof LabPieces.AccessShaft).count() == 1` |

### LegacyIdGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [oldRegistryIdsLoadAsTheirNewIds](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LegacyIdGameTests.java#L30) | 維持 | `stack.getCount() == 3 && Singulo.id("crystal_memory").equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))` ／ `Singulo.id("crafting/kiln").equals(LegacyIds.recipe(Singulo.id("crafting/kiln")))` |

### LogisticsGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [outputDefaultsOffAndMasterStartsAdjacentTransfer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LogisticsGameTests.java#L21) | 維持 | `!(a.itemSides().ejectEnabled())` ／ `b.items().getStackInSlot(0).is(Items.IRON_INGOT) && b.items().getStackInSlot(0).getCount() == 7` |
| [autoEjectRespectsBlockedDestinationFace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LogisticsGameTests.java#L42) | 維持 | `a.items().getStackInSlot(a.type().outputSlot()).getCount() == 5` ／ `a.items().getStackInSlot(a.type().outputSlot()).isEmpty() && b.items().getStackInSlot(0).getCount() == 5` |
| [differentMultiblocksCanTransferThroughAdjacentPorts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/LogisticsGameTests.java#L62) | 維持 | `pa.distManhattan(pb) == 1` ／ `a.items().getStackInSlot(a.type().outputSlot()).isEmpty() && b.items().getStackInSlot(0).getCount() == 9` |

### MachineFluidEjectionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [allOutputTanksCanEjectIntMaxEachInOneTick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineFluidEjectionGameTests.java#L33) | 維持 | `level.getGameTime() % 5 != 0` ／ `fluids.getFluidInTank(1).isEmpty() && fluids.getFluidInTank(2).isEmpty() && fluids.getFluidInTank(0).getAmount() == 500` |
| [darkMatterAndDroneTanksEjectOnlyWhatFitsEveryTick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineFluidEjectionGameTests.java#L65) | 維持 | `tank.onButton(player, DeviceMenu.Tank.BUTTON_EJECT)` ／ `next.sendTank().getFluidAmount() == 64000 && drone.receiveTank().getFluidAmount() == 36000` |

### MachineRecipeTransferGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [manualAssemblyTransfersOneSetAndReturnsDisplacedParts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L42) | 維持 | `plan != null && menu.getSlot(menu.assemblySlot(0)).getItem().is(Items.DIRT)` ／ `machine.assemblyGrid().getStackInSlot(4).getCount() == 13 && machine.assemblyGrid().getStackInSlot(6).getCount() == 3` |
| [pairedMirrorsTransferAsOneBoardWithOneCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L102) | 維持 | `MachineRecipeTransfer.plan(menu, pair, false) == null` ／ `plan != null && plan.uses()[MachineRecipe.ASSEMBLY_CELLS] == 1500 && pair.result().getCount() == 2` |
| [jeiTransferCountsAndPreviewPreserveInventory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L128) | 維持 | `plan != null && menu.getSlot(0).getItem().is(Items.DIRT) && menu.getSlot(inventory).getItem().getCount() == 12` ／ `menu.getSlot(0).getItem().getCount() == 4 && iron == 8 && dirt == 3 && menu.getSlot(menu.type().outputSlot()).getItem().getCount() == 2` |
| [jeiTransferFullInventoryAndMissingMaterialsAreAtomic](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L150) | 維持 | `MachineRecipeTransfer.plan(menu, recipe(iron(4)), false) == null` ／ `menu.getSlot(0).getItem().getCount() == 3 && menu.getSlot(inventory).getItem().getCount() == 64` |
| [jeiTransferShiftClickAndExistingInputsConserveCounts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L164) | 維持 | `plan != null` ／ `menu.getSlot(0).getItem().getCount() == 12 && menu.getSlot(menu.playerSlotStart()).getItem().getCount() == 3` |
| [jeiTransferBacktracksForOverlappingIngredients](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L177) | 維持 | `plan != null` ／ `menu.getSlot(0).getItem().is(Items.GOLD_INGOT) && menu.getSlot(1).getItem().is(Items.IRON_INGOT)` |
| [jeiTransferKeepsReserveCatalysts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L193) | 維持 | `plain != null` ／ `served != null` |
| [jeiTransferPlanningDoesNotTouchMachineSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L213) | 維持 | `MachineRecipeTransfer.plan(menu, recipe(iron(64)), true) == null` ／ `before == after && machine.items().getStackInSlot(0).getCount() == 3` |
| [loadedCatalystEstimateMatchesTheServer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L232) | 維持 | `remaining > 0` ／ `estimated == remaining` |
| [jeiMaxTransferPlansCatalystsPerBatch](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L257) | 維持 | `plan != null` ／ `MachineRecipeTransfer.plan(menu, recipe(iron(1), uses), false) != null` |
| [timeFieldStepsStayWithinTheBuffer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L284) | 維持 | `MachineBlockEntity.affordableSteps(2, 3500000, 4000000) == 1` ／ `MachineBlockEntity.affordableSteps(3, 0, 100) == 3 && MachineBlockEntity.affordableSteps(2, 500, 100) == 1` |
| [capacityUpgradeShiftClickFallsBackToInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L294) | 維持 | `menu.getSlot(menu.type().capacitySlot()).getItem().getCount() == 1` ／ `CapacityUpgrades.tier(menu.getSlot(menu.assemblySlot(0)).getItem()) == 1 && menu.getSlot(inventory).getItem().isEmpty()` |
| [capacityHintNeverPointsAtAnUpgradeThatCannotHelp](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L310) | 維持 | `CapacityUpgrades.requiredTier(500000) == 1 && CapacityUpgrades.requiredTier(2000000) == 2 && CapacityUpgrades.requiredTier(40000000) == 3` ／ `CapacityUpgrades.tier(CapacityUpgrades.item(2)) == 2 && CapacityUpgrades.tier(new ItemStack(Items.DIRT)) == 0` |
| [jeiTransferCatalystUsesDedicatedSlotAndPreservesLifetime](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L320) | 維持 | `plan != null` ／ 失敗時のメッセージ「Catalyst was consumed, duplicated or placed in a material slot」 |
| [jeiTransferMaxCanFreeInventorySpaceByMovingWholeStack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L337) | 維持 | `plan != null` ／ `menu.getSlot(0).getItem().getCount() == 64 && menu.getSlot(inventory).getItem().is(Items.DIRT) && menu.getSlot(inventory).getItem().getCount() == 3` |
| [assemblyTransferCanEmptyTheSmallerIngredientStack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L364) | 維持 | `plan != null` ／ 失敗時のメッセージ「Single transfer lost or moved the wrong stack」 |
| [assemblyMaxTransferCanSkipAnIntermediateCountThatDoesNotFit](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L381) | 維持 | `plan != null` ／ 失敗時のメッセージ「Max transfer settled for one named ingot even though a full stack fits」 |
| [jeiRepairsOnlyAnExhaustedObservationLog](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L400) | 維持 | `MachineRecipeTransfer.plan(menu, recipe, false) == null` ／ `ItemStack.matches(menu.getSlot(recipe.ingredients().size()).getItem(), worn) && ItemStack.matches(menu.getSlot(inventory).getItem(), fresh)` |
| [jeiTransferRestorePreservesComponentsAndRejectsWrongStation](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L420) | 維持 | `plan != null` ／ `MachineRecipeTransfer.plan(menu, wrong, false) == null` |
| [jeiTransferUsesAlreadyLoadedCatalystWithoutMovingIt](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRecipeTransferGameTests.java#L438) | 維持 | `plan != null` ／ `ItemStack.matches(machine.magazine().loaded(), catalyst) && menu.getSlot(menu.type().catalystSlot()).getItem().isEmpty()` |

### MachineRefillGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [compressorResumesAfterOutputTakenAndClickRefill](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRefillGameTests.java#L57) | 維持・入力 `false` | `refillCompressor` 内 失敗時のメッセージ「First batch has not stopped with one charcoal left」 ／ `takeOutput` 内 `!menu.getCarried().isEmpty() && machine.items().getStackInSlot(machine.type().outputSlot()).isEmpty()` |
| [compressorResumesAfterOutputTakenAndShiftRefill](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRefillGameTests.java#L59) | 維持・入力 `true` | `refillCompressor` 内 失敗時のメッセージ「First batch has not stopped with one charcoal left」 ／ `takeOutput` 内 `!menu.getCarried().isEmpty() && machine.items().getStackInSlot(machine.type().outputSlot()).isEmpty()` |
| [kilnAndCatalyticReactorAlsoResumeAfterPartialStackRefill](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRefillGameTests.java#L62) | 維持 | `!m.items().getStackInSlot(m.type().outputSlot()).isEmpty() && m.items().getStackInSlot(0).getCount() == 1 && m.status() == MachineBlockEntity.Status.IDLE` ／ `!m.items().getStackInSlot(m.type().outputSlot()).isEmpty() && m.items().getStackInSlot(0).isEmpty()` |
| [otherDeviceMenusNotifyInventoryWhenShiftMergingFuel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineRefillGameTests.java#L114) | 維持 | `checkMenuMerge` 内 `inventory.getStackInSlot(target).getCount() == 3` ／ `checkMenuMerge` 内 `inventory.changes > before` |

### MachineReportGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [addonCapabilityFeedsTheMonitorOverlayAndAndroidTimer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineReportGameTests.java#L43) | 維持 | `report.catalyst().getCount() == 2 && be.getItem(0).getCount() == 2` ／ `!level.isLoaded(far) && MachineReports.read(level, far).isEmpty() && !level.isLoaded(far)` |
| [reportsExplainIdleMachinesAndMissingParts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineReportGameTests.java#L68) | 維持 | `MachineReport.reports(kiln.getBlockState(), kiln)` ／ `brokenBack != null && brokenBack.missing().size() == broken.missing().size()` |

### MachineResultGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [laserCoolerSharesHeliumBetweenInputTanks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L52) | 維持 | `machine.report().progress() == 0 && tanks.getFluidInTank(0).getAmount() == 4 && tanks.getFluidInTank(1).getAmount() == 5` ／ 失敗時のメッセージ「The cooler did not spend exactly 10 mB across both tanks」 |
| [assemblerUpgradesLoadedPrinterWithoutLosingContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L82) | 維持 | `upgraded.is(mk2.getItem()) && upgraded.getHoverName().equals(mk1.getHoverName()) && upgraded.getOrDefault(SinguloComponents.ENERGY.get(), 0) == 240000` ／ `machine.assemblyGrid().getStackInSlot(i).isEmpty()` |
| [armorPlateUpgradesKeepEnchantments](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L130) | 維持 | `mk2.is(stack("android_armor_plate_2", 1).getItem())` ／ 失敗時のメッセージ「Mk3 に防具のエンチャントを付けられない」 |
| [amplifierUpgradeKeepsEnchantments](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L154) | 維持 | `mk2.is(stack("android_weapon_module_2", 1).getItem()) && mk2.getEnchantments().equals(mk1.getEnchantments())` |
| [chargerUpgradeKeepsStoredPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L168) | 維持 | `mk2.is(stack("android_charger_2", 1).getItem()) && mk2.getOrDefault(SinguloComponents.ENERGY.get(), 0) == 123456` |
| [incubatorKeepsPurityAndIngredientsUntilOutputFits](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L179) | 維持 | `status == MachineBlockEntity.Status.OUTPUT_FULL.ordinal() && echo.getCount() == 2 && entangled.getCount() == 2 && ItemStack.matches(waiting, original)` ／ `machine.items().getStackInSlot(out).getCount() == 1` |
| [compressorRemembersMixedMaterialsAcrossReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineResultGameTests.java#L227) | 維持 | `result.is(stack("compressed_block_1", 1).getItem()) && result.getOrDefault(SinguloComponents.MIXED_SOURCE.get(), false)` |

### MachineSlotGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [catalystsOnlyGoIntoCatalystSlot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineSlotGameTests.java#L36) | 維持 | `!m.assemblyGrid().insertItem(0, catalyst.copy(), true).isEmpty()` ／ `auto.extractItem(t.catalystSlot(), 1, true).isEmpty()` |
| [monopoleUpgradeDoublesSpeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineSlotGameTests.java#L57) | 維持 | `q >= 2 * p - 1 && q > p` |
| [sideConfigAndAutoEject](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MachineSlotGameTests.java#L80) | 維持 | `top != null && left == null` ／ `chest.getItem(0).getCount() == 5` |

### ManipulatorGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [manipulatorFlingScalesWithCharge](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ManipulatorGameTests.java#L26) | 維持 | `strong > weak * 3` ／ `GravitonManipulatorItem.flingVelocity(look, 10).y > 0` |
| [multiblockPartLists](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ManipulatorGameTests.java#L39) | 維持 | `parts.get(Blueprints.controllerBlock(kind)) == 1` ／ `parts.size() >= 2` |
| [manipulatorChargeAndThrow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ManipulatorGameTests.java#L61) | 維持 | `zombie.getY() > base.getY() + 0.5` ／ `zombie.getZ() > startZ[0] + 3` |
| [manipulatorThrowInConeMode](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ManipulatorGameTests.java#L104) | 維持 | `zombie.getY() > base.getY() + 0.5` ／ `zombie.getZ() > startZ[0] + 3` |

### MekanismCardboardGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [sealedHullCannotBeBoxed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismCardboardGameTests.java#L35) | 維持 | `h.getBlockState(at).is(block)` ／ `!h.getBlockState(at).is(SinguloBlocks.PRESSURE_HULL.get())` |

### MekanismGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [pipeLeavesPassiveMekanismTankUntouched](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismGameTests.java#L49) | 維持 | `top != null && top.fill(new FluidStack(Fluids.LAVA, 8000), FluidAction.EXECUTE) == 8000` ／ `top.getFluidInTank(0).getAmount() == 8000 && receiver.sendTank().isEmpty()` |
| [poweredPumpDrainsPassiveMekanismTank](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismGameTests.java#L75) | 維持 | `above != null && above.fill(new FluidStack(Fluids.LAVA, 8000), FluidAction.EXECUTE) == 8000` ／ `target.sendTank().getFluidAmount() == 5251 && above.getFluidInTank(0).getAmount() == 2749 && pump.energy().getEnergyStored() == 0` |
| [externalFluidTankSuppliesAndroid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismGameTests.java#L96) | 維持 | `tank != Blocks.AIR` ／ `ItemCount.get(console.stock(), sample) == 0` |
| [chemicalTanks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismGameTests.java#L141) | 維持 | `Chemicals.present()` ／ `other.fetchAt(a, WorkJob.simple(WorkJob.Type.CRAFT, 1), pickup) && a.liquidAmount(hydrogen) == 1000 && stores.amount(hydrogen) == 5000` |

### MekanismStockGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidFindsBothSeparatorOutputFaces](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismStockGameTests.java#L36) | 維持 | `filled == 10 && energy > 0` ／ `stores.drain(sample, 1, false) == 1 && stores.amount(sample) == before - 1` |
| [creativeChemicalAndOrdinaryTankDoNotOverflowStock](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MekanismStockGameTests.java#L75) | 維持 | `input != null && input.insert(id, 1000, false) == 1000` ／ `ItemCount.get(console.stock(), sample) == Long.MAX_VALUE && stores.amount(sample) == Long.MAX_VALUE` |

### MixedGlassSlabGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [bothColoursStackFromEitherSideAndDropSeparately](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedGlassSlabGameTests.java#L62) | 維持 | `result == expected && result.getFluidState().isEmpty() && Block.isShapeFullBlock(result.getCollisionShape(h.getLevel(), pos))` ／ `new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(mixed(true))` |
| [moderateBlastRespectsExposedHalfAndPreservesBlackSlab](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedGlassSlabGameTests.java#L151) | 維持 | `h.getBlockState(BLAST_AT) == state` ／ `!blast.getToBlow().contains(pos)` |
| [strongBlastCanBreakBothAndTriggerOnlyBlastLeavesBoth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedGlassSlabGameTests.java#L176) | 維持 | `h.getBlockState(BLAST_AT) == state` ／ `blast.getToBlow().contains(h.absolutePos(BLAST_AT))` |

### MixedPanelGlassSlabGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [glassAndPanelSlabsStackAndDropSeparately](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedPanelGlassSlabGameTests.java#L51) | 維持 | `result == expected && Block.isShapeFullBlock(result.getCollisionShape(h.getLevel(), pos))` ／ `h.getBlockState(AT).is(SinguloBlocks.MIXED_PANEL_SLAB.get())` |
| [glassHalfStaysSeeThroughAndCollapsarResists](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedPanelGlassSlabGameTests.java#L82) | 維持 | `!(state.canOcclude() \|\| state.isSolidRender(level, pos))` ／ `!(placed.canEntityDestroy(level, pos, wither) \|\| placed.canEntityDestroy(level, pos, dragon))` |

### MixedPanelSlabGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [bothPanelsStackFromEitherSideAndDropSeparately](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedPanelSlabGameTests.java#L51) | 維持 | `result == expected && Block.isShapeFullBlock(result.getCollisionShape(h.getLevel(), pos))` ／ `new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(mixed(true))` |
| [collapsarStacksWithEitherPanelAndResistsTheWither](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedPanelSlabGameTests.java#L105) | 維持 | `result == MixedPanelSlab.of(other, MixedPanelSlab.Panel.COLLAPSAR)` ／ 失敗時のメッセージ「コラプサー強化ガラスの階段・ハーフブロックが、元のガラスとの境目を消すガラスになっていない」 |
| [collapsarGlassStacksWithWhiteAndBlackGlass](../../src/gameTest/java/io/github/genichimaruo/singulo/test/MixedPanelSlabGameTests.java#L157) | 維持 | 失敗時のメッセージ「コラプサーガラスの重ねハーフブロックにならない: 」 ／ 失敗時のメッセージ「白と黒の重ね方が変わった」 |

### NatureGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [movedTowerDiscardsDistantBoltTarget](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L28) | 維持 | `corner.equals(tower.target()) && tower.chargeStart() == 5` ／ `tower.target() == null && tower.chargeStart() < 0 && !tower.getUpdateTag(registry).contains("target")` |
| [keraunosTowerTurnsSandIntoFulgurite](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L48) | 維持 | `be.fire(null)` ／ `be.energy().getEnergyStored() == be.energy().getMaxEnergyStored() - KeraunosTowerBlockEntity.COST` |
| [keraunosTowerNeedsALightningRod](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L69) | 維持 | `!(be.fire(null))` ／ `helper.absolutePos(east.above()).equals(be.findRod())` |
| [naturalLightningOnRodMakesFulgurite](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L92) | 維持 | `helper.assertBlockPresent(SinguloBlocks.FULGURITE_BLOCK.get(), sand)` |
| [naturalCrustGrowsStardust](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L109) | 維持 | `grown > 0` ／ `strays == 0` |
| [collectorsNeedTheirPlace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L141) | 維持 | `DeepSeaCollectorBlockEntity.depth(level, helper.absolutePos(sea)) == 5` ／ `!(VoidCollectorBlockEntity.overVoid(level, helper.absolutePos(voidPos)))` |
| [meteorCompassPicksTheTrulyNearestCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L160) | 維持 | `nextCell.equals(nearest.apply(cores))` ／ `near.equals(got)` |
| [legacyCraterTemplatesStillLoad](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L189) | 維持 | `template.isPresent() && template.get().getSize().equals(new net.minecraft.core.Vec3i(23, 10, 23))` ／ `restored != null && restored.isValid() && restored.getPieces().get(0).getBoundingBox().getXSpan() == 23` |
| [craterIsCarvedIntoTheGround](../../src/gameTest/java/io/github/genichimaruo/singulo/test/NatureGameTests.java#L221) | 維持 | `corner == ground` ／ `io.github.genichimaruo.singulo.nature.MeteorCores.mined(level, core)` |

### PortablePrinterGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [portablePrinterPrintsAFollowingOrphan](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PortablePrinterGameTests.java#L33) | 維持 | `PortableAndroidPrinterItem.capacity(probe) == 3 * PortableAndroidPrinterItem.CAPACITY` ／ 失敗時のメッセージ「The armor plate was not fitted」 |
| [portablePrinterMk2PrintsTheChosenSet](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PortablePrinterGameTests.java#L93) | 維持 | `PortableAndroidPrinterItem.units(printer) == 3 && PortableAndroidPrinterItem.capacity(printer) == 3 * PortableAndroidPrinterItem.CAPACITY` ／ `PortableAndroidPrinterItem.readyUnit(back) == 0` |

### PrecisionAssemblyGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [expandedBoardTransfersAndConsumesOnePartPerCell](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L78) | 維持 | `plan != null` ／ `machine.assemblyGrid().getStackInSlot(i).getCount() == (recipe.assemblyInput(i) == null ? 0 : 255)` |
| [everyInstalledAssemblyDiagramMatchesExactlyOneProduct](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L111) | 維持 | `all.size() == (ModList.get().isLoaded("mekanism") ? 161 : 159)` ／ `!canAssembleWhilePlacing(other.value(), recipe)` |
| [assemblyShapeSurvivesNetworkAndLegacyJsonRemainsShapeless](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L144) | 維持 | `recipe.shape().equals(decoded.shape()) && decoded.assemblyPlan(board) != null` ／ `recipe.assemblyPlan(board).consume()[glass] == 1 && legacy.assemblyPlan(board).consume()[glass] == 1` |
| [tankBoardSurvivesReloadAndRejectsExternalParts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L188) | 維持 | `!glass.isEmpty()` ／ `machine.assemblyGrid().getStackInSlot(i).getCount() == (i == 4 ? 1 : 0)` |
| [poweredAssemblerConsumesAllTwentyOneWormholeCoreParts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L237) | 維持 | `board.stream().filter((s)->!s.isEmpty()).count() == 21` ／ `assertProduct(h, machine, recipe)` |
| [completeBoardNamesItsProductWhenOnlyTheCatalystIsMissing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L252) | 維持 | 失敗時のメッセージ「Missing catalyst was attributed to the wrong diagram for 」 |
| [cavityFrameChargesOnlyTheSeparateCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrecisionAssemblyGameTests.java#L267) | 維持 | `machine.report().progress() == 0` ／ `cost > 0 && UsesHelper.remaining(machine.magazine().loaded()) == before - cost` |

### ProgramLanguageGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [programArithmeticAndText](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ProgramLanguageGameTests.java#L62) | 維持 | `expect` 内 `out.equals(List.of(lines))` ／ `run` 内 `vm.state() == Vm.State.DONE` |
| [programControlFlowAndFunctions](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ProgramLanguageGameTests.java#L82) | 維持 | `expect` 内 `out.equals(List.of(lines))` ／ `run` 内 `vm.state() == Vm.State.DONE` |
| [programCompileErrorsPointAtTheLine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ProgramLanguageGameTests.java#L143) | 維持 | `Program.check("# comment only\n\n") == null` |
| [programRuntimeErrorsStopAtTheLine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ProgramLanguageGameTests.java#L169) | 維持 | `runtimeError` 内 `vm.state() == Vm.State.ERROR` ／ `runtimeError` 内 `vm.error().line() == line && vm.error().key().equals(key)` |
| [programHostileInputsFailSafely](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ProgramLanguageGameTests.java#L185) | 維持 | `Program.check("x = " + "(".repeat(50) + "1" + ")".repeat(50) + "\n") == null` |
| [programWaitsForActionsAndYieldsEachTick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ProgramLanguageGameTests.java#L211) | 維持 | `vm.run(host, 500) == Vm.State.WAITING && vm.line() == 2` ／ `scans[0] == 2` |

### PrototypeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [prototypesAreLabOnly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L43) | 維持 | `k != AndroidKind.AXE && k != AndroidKind.BIT` ／ `Set.of(AndroidKind.prototypes()).equals(Set.of(AndroidKind.AXE, AndroidKind.BIT))` |
| [prototypeMemoriesMissingFirst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L53) | 維持 | `got.size() == 2` ／ `PrototypeMemories.stack(AndroidKind.AXE).getItem() != net.minecraft.world.item.Items.AIR` |
| [axeShockwaveRunsStraight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L70) | 維持 | `hit == 1` ／ `far.getHealth() < 200 && aside.getHealth() == 200` |
| [bitBeamNeedsLineOfSight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L102) | 維持 | `bit.deployed() == BitAndroid.BITS_OUT` ／ `target.getHealth() == h` |
| [bitSlashTravelsAndReturns](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L143) | 維持 | `bit.slash(helper.getLevel(), 0, target)` ／ `bit.slashBit() == -1` |
| [bitSlashStopsAtNewWall](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L166) | 維持 | `bit.slash(helper.getLevel(), 0, target)` ／ `!(bit.slash(helper.getLevel(), 0, target))` |
| [bitSlashProtectsAlliesAndTracksSeparately](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L187) | 維持 | `!(bit.slash(helper.getLevel(), 0, ally))` ／ `target.getHealth() < 200` |
| [bitSlashCancelsWhenStowed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L210) | 維持 | `bit.slash(helper.getLevel(), 0, target)` ／ `bit.slashBit() == -1 && target.getHealth() == 200` |
| [enragedBitLungeLeavesRoomForNextBeam](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L226) | 維持 | `bit.deployed() == BitAndroid.BITS_OUT_ENRAGED` ／ `checked[0]` |
| [bitAimKeepsFractionalCoordinates](../../src/gameTest/java/io/github/genichimaruo/singulo/test/PrototypeGameTests.java#L271) | 維持 | `bit.fire(helper.getLevel(), 0, target)` ／ `bit.slashAim().distanceTo(center) < 1.0E-4` |

### RaidGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [raidWavesGrowLinearly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L72) | 維持 | `RaidWaves.count(2, 1) == 8 && RaidWaves.count(2, 4) == 23` ／ `RaidWaves.compass(0) == 0 && RaidWaves.compass(180) == 4 && RaidWaves.compass(-90) == 6` |
| [lureBeaconStartsWithCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L112) | 維持 | `!(be.tryStart(helper.getLevel(), player))` ／ `be.getUpdateTag(registries).getInt("core_stage") == n` |
| [raidersStrikeTheBeacon](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L140) | 維持 | `a.raider() && LureBeaconBlockEntity.stillRaiding(helper.getLevel(), a)` ／ `a.isRemoved() && b.isRemoved() && !be.active() && be.raiders().isEmpty()` |
| [wavesComeOnTimerAndPayIntoTheBeacon](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L167) | 維持 | `be.wave() >= 3` ／ `be.tryStart(helper.getLevel(), null)` |
| [rewardsWaitWhenSlotsAreFull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L191) | 維持 | `rewardCount(be) == slots * 64 && be.waitingCount() == 128` ／ `inventory.getItem(0).getCount() == 64 && be.waitingCount() == 63 && rewardCount(be) == slots * 64` |
| [raidReloadSkipsDamagedEntries](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L222) | 維持 | `be.marks().size() == 1 && be.marks().getFirst().state().is(Blocks.STONE)` ／ 失敗時のメッセージ「同期する印の上限を超えたとき、新しい有効な印が順番に残らない」 |
| [retreatDuringPodLaunch](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L270) | 維持・入力 `RaidWaves.ROLE_NORMAL` | `restartDuringDrop` 内 `be.active() && be.session() != oldSession && arrivals.size() == 1 && arrivals.getFirst().isRemoved()` |
| [retreatDuringCarrierArrival](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L275) | 維持・入力 `RaidWaves.ROLE_CARRIER` | `restartDuringDrop` 内 `be.active() && be.session() != oldSession && arrivals.size() == 1 && arrivals.getFirst().isRemoved()` |
| [raidReservesRoomForPassengerAndCommander](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L321) | 維持 | `queued.size() == 63 && queued.getCompound(62).getInt("role") == RaidWaves.ROLE_COMMANDER` |
| [raidRolesMixBreakersAndDrones](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L356) | 維持 | `RaidWaves.role(2, 1, 0) == RaidWaves.ROLE_BUILDER` ／ `RaidWaves.BREAKER_SPEED > 0` |
| [rewardsAreCompositeNotBossParts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L387) | 維持 | `!(boss.contains(st.getItem()))` ／ `rare > 0 && rare < draws / 12` |
| [threatCatalystsHardenTheForce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L418) | 維持 | `LureBeaconBlockEntity.stageOf(hard) == 4 && LureBeaconBlockEntity.threatOf(hard)` ／ `threat[2] < normal[2] * 3 / 2 + 10 && threat[2] > normal[2] / 2 - 10` |
| [hiddenAndroidsJoinDeepWaves](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L470) | 維持 | `RaidWaves.hiddenChance(2, 50) == 0 && RaidWaves.hiddenChance(3, 50) == 0` ／ `early == 0 && deep > 60 && deep < 220` |
| [breakableZoneFollowsTheRadius](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L488) | 維持 | `be.inZone(c.offset(16, 0, 0)) && be.inZone(c.offset(0, -16, 11))` ／ `be.zoneRadius() == LureBeaconBlockEntity.ZONE_MIN` |
| [monitorAndProgramsSeeTheDefense](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L505) | 維持 | `be.report().state() == io.github.genichimaruo.singulo.machine.MachineReport.State.IDLE` ／ `LureBeaconBlockEntity.activeNear(level, near.add(LureBeaconBlockEntity.PARTICIPATION, 0, 0)) != be` |
| [breakersCarryOffContainersWithTheirContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L527) | 維持 | `RaidBreach.mayBreak(level, grunt, be, helper.absolutePos(glass))` ／ `be.marks().isEmpty()` |
| [troopsRespectSurvivalMiningRules](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L578) | 維持 | `RaidBreach.mayBreak(level, grunt, be, absolute)` ／ `helper.assertBlockPresent(Blocks.BEDROCK, pos)` |
| [raidersShareOneGlassWall](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L603) | 維持 | `goal.canUse()` ／ `h.assertBlockPresent(gate, wall.above())` |
| [raiderTunnelsUnderFlatApproach](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L691) | 維持 | `beacon.marks().stream().anyMatch((m)->m.pos().getY() < beacon.getBlockPos().getY())` ／ `beacon.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY` |
| [raiderClimbsOverFlatApproach](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L702) | 維持 | `beacon.holograms().stream().anyMatch((p)->p.getY() > beacon.getBlockPos().getY())` ／ `beacon.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY` |
| [chargeBreachesOnImpact](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L713) | 維持 | `h.getLevel().getBlockState(h.absolutePos(wall)).isAir()` ／ `charger.raidLoot().size() == 1` |
| [raiderMinesBarrierGlassWithinBeaconReach](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L726) | 維持 | `beacon.marks().stream().anyMatch((mark)->mark.state().is(glass))` |
| [walledInBeaconIsBreachedFromOutside](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L748) | 維持 | `be.marks().stream().anyMatch((m)->m.state().is(Blocks.STONE))` |
| [buildersClimbWithHologramsThatVanish](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L772) | 維持 | `be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY` ／ `level.getBlockState(p).isAir()` |
| [buildersBridgeARavine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L804) | 維持 | `be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY` ／ `removed.equals(bridge) && be.holograms().isEmpty()` |
| [raidersDropNoLentEquipment](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L845) | 維持 | `drops.isEmpty()` |
| [starterTakesBackLootDirectly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L865) | 維持 | `player.getInventory().contains(new ItemStack(Items.OAK_DOOR))` ／ `rewardCount(be) == 0` |
| [commanderDefeatLetsYouPickAMaterial](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L887) | 維持 | `be.choices() == 1` ／ `be.choices() == 0 && rewardCount(be) == LureBeaconBlockEntity.CHOICE_COUNT && be.rewards().getStackInSlot(0).is(item("regenerative_plating"))` |
| [armorWallRepairsItself](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L908) | 維持 | `RaidBreach.mayBreak(level, a, be, helper.absolutePos(wall))` ／ `io.github.genichimaruo.singulo.raid.RaidArmorWallBlock.standing(level.getBlockState(helper.absolutePos(wall)))` |
| [gravityTrapRootsEnemiesAndBreakersShrug](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L933) | 維持 | `n >= 1 && zombie.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN)` ／ `breaker.raidResistsDisruption()` |
| [raidDronesShootTheBeacon](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L962) | 維持 | `level.getGameTime() >= checkAfter` ／ `drone.isRemoved()` |
| [carrierDronesDropTheirAndroid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L985) | 維持 | `carried.startRiding(carrier, true) && falling.startRiding(shotDown, true) && carrier.carrying()` ／ `carrier.raidHunter() && !carrier.raidCarrier()` |
| [hunterDronesTargetGuards](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L1017) | 維持 | `hunter.getTarget() == guard` |
| [crowdedTurretsUseMorePower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L1044) | 維持 | `RaidWaves.turretAllowance(2) == 2 && RaidWaves.jammerAllowance(5) == 2` ／ `other != be` |
| [guardsInterceptOnlyWhenAsked](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RaidGameTests.java#L1084) | 維持 | `guard.raidIntercept() && guard.guardTargetsForTest(raider)` ／ `guard.guardTargetsForTest(raider)` |

### RayleighGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [poweredPanelMakesNoonBelow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighGameTests.java#L25) | 維持 | `helper.getBlockState(panel).getValue(RayleighPanelBlock.LIT)` ／ `helper.getBlockState(sensor).getValue(DaylightDetectorBlock.POWER) == expected` |
| [labPanelFollowsFacilityPowerAndDropsNothing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighGameTests.java#L82) | 維持 | `helper.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, abs, null) == null` ／ `made.size() == 1 && made.get(0).is(SinguloBlocks.RAYLEIGH_PANEL.get().asItem())` |
| [skylessDetectorTickerFollowsPanelPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighGameTests.java#L99) | 維持 | `level != null && !level.dimensionType().hasSkyLight()` ／ `level.getBlockState(sensor).getValue(DaylightDetectorBlock.POWER) == 0` |

### RayleighSunlightGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [lightWorkerNotificationsNeverWaitForSunlightRebuild](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L26) | 維持 | `sunlight(h, SAMPLE) == 15` |
| [actualSkyAndRawLightEqualClearNoonEvenWithNightDarkening](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L43) | 維持 | `level.getBrightness(LightLayer.SKY, p) == 15` ／ `level.getBrightness(LightLayer.BLOCK, p) == 0` |
| [skylightUsesVanillaMaterialsAndDiffusesAroundShadows](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L56) | 維持 | `sunlight(h, SAMPLE.east()) == 14` ／ `sunlight(h, filter) == 14 && sunlight(h, filter.below()) == 13` |
| [panelPowerRemovalAndReloadDiscardOldSunlight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L92) | 維持 | `sunlight(h, SAMPLE) == 15` ／ `RayleighSky.snapshot(h.getLevel()).light(sample.getX(), sample.getY(), sample.getZ()) == 0` |
| [unobstructedSunlightIsNotLimitedToThirtyTwoBlocks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L118) | 維持 | `sunlight(h, SAMPLE) == 15` |
| [detectorUsesAttenuatedNoonLightAndCorrectInversion](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L129) | 維持 | `h.getBlockState(SAMPLE.east()).getValue(DaylightDetectorBlock.POWER) == 14` ／ `h.getBlockState(SAMPLE.west()).getValue(DaylightDetectorBlock.POWER) == 1` |
| [artificialSunBurnsUndeadAtNightWithoutChangingWorldTimeOrWeather](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RayleighSunlightGameTests.java#L141) | 維持 | `exposed` ／ `level.getDayTime() == 18000 && !level.isDay() && level.isRaining() && level.isThundering()` |

### ReactorGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [accretionEfficiencyFollowsSpin](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L69) | 維持 | `Math.abs(still - 0.0572) < 0.001` ／ `PenroseReactorBlockEntity.efficiency(0.9) > PenroseReactorBlockEntity.efficiency(0.5)` |
| [reactorFormsAndPortsForwardEnergy](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L80) | 維持 | `r.isFormed()` ／ `viaPort != null` |
| [ignitionNeeds50GFEWithinTenSeconds](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L92) | 維持 | `r.ignite()` ／ `r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty()` |
| [ignitionPowerThroughPortCableLaidBeforeForming](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L122) | 維持 | `r.ignite()` ／ `r.state() == PenroseReactorBlockEntity.State.RUNNING` |
| [horizonBusCarriesBeyondIntPerTick](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L136) | 維持 | `r.ignite()` ／ `r.ignitionCharge() >= 1.0F` |
| [portsAndAlarmsAnywhereOnRings](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L153) | 維持 | `r != null` ／ `helper.getLevel().getSignal(helper.absolutePos(alarm), net.minecraft.core.Direction.UP) >= 7` |
| [ignitionFailsWithoutEnoughPowerButKeepsSeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L176) | 維持 | `r.ignite()` ／ `!r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty()` |
| [eddingtonLimitCapsFuel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L190) | 維持 | `used >= 8 && used <= 12` ／ `r.mass() > 2000` |
| [eventHorizonKillsEvenTheToughest](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L207) | 維持 | `zombie.isDeadOrDying() \|\| zombie.isRemoved()` |
| [outsideTheRingsOnlyWeakPull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L224) | 維持 | `zombie.isAlive()` ／ `zombie.position().distanceTo(c) > Structures.REACTOR_RADIUS + 0.5` |
| [smallCoreEvaporatesAndBursts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L240) | 維持 | `r.state() == PenroseReactorBlockEntity.State.DORMANT && r.mass() == 0` ／ `helper.assertBlockPresent(SinguloBlocks.REACTOR_SHELL.get(), CENTER.offset(5, 4, 0))` |
| [smallCoreRadiatesHawkingCondensate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L251) | 維持 | `r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_OUT).is(item("hawking_condensate"))` |
| [freshlyIgnitedCoreRadiatesHawkingCondensate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L262) | 維持 | `r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_OUT).is(item("hawking_condensate"))` |
| [ergosphereYieldsExoticMatterAndSpinsDown](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L272) | 維持 | `r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_OUT).is(item("exotic_matter"))` ／ `r.spin() < 0.95` |
| [tidalZoneAndPull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L284) | 維持 | `zombie.getHealth() < 20 \|\| zombie.isDeadOrDying()` ／ `drop.isRemoved() \|\| after < before - 0.5` |
| [harvestModeKeepsMassBelowCeiling](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L307) | 維持 | `r.harvestMode()` ／ `r.mass() <= PenroseReactorBlockEntity.HARVEST_CEILING + 1.0E-6 && r.mass() > 460` |
| [harvestModeShedsOvergrownCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L324) | 維持 | `r.mode() == PenroseReactorBlockEntity.Mode.SHEDDING` ／ `r.mass() < 991 && r.mass() > 985` |
| [encapsulatorMakesSingularityCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L338) | 維持 | `m.items().getStackInSlot(m.type().outputSlot()).is(item("singularity_core"))` |
| [haloCollectorGathersDarkMatterAndCoreAcceptsIt](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L356) | 維持 | `input != null` ／ `tank.amount() >= 30` |
| [pelletsNeverOverfillCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L389) | 維持 | `r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL).getCount() < 64` ／ `!r.collapsing()` |
| [overfilledReactorCollapsesAndCanBeRecaptured](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L409) | 維持 | `r.collapsing()` ／ `helper.assertBlockNotPresent(SinguloBlocks.ROGUE_BLACK_HOLE.get(), CENTER)` |
| [runningCoreDevoursBlocksInsideTheRing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReactorGameTests.java#L437) | 維持 | `r.ignite()` ／ `helper.getBlockState(chest).is(net.minecraft.world.level.block.Blocks.CHEST)` |

### RecipeIndexGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [indexedOrderAndValuesMatchExistingSelection](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeIndexGameTests.java#L35) | 維持 | `actual.equals(expected)` ／ `MachineBlockEntity.stationRecipes(h.getLevel(), type) == cached` |
| [indexedListsFollowReplacementAndRestoration](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeIndexGameTests.java#L68) | 維持 | `!before.isEmpty()` ／ `MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN).equals(before)` |
| [indexedValuesFollowConfigurationChanges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeIndexGameTests.java#L90) | 維持 | `changed != before && changed.equals(legacy(h, MachineType.TIME_CRYSTAL_INCUBATOR))` ／ `MachineRecipeIndex.inManagerOrder(h.getLevel(), "tidal_spindle") != spindle` |

### RecipeSelectionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [restoredInputsWaitBeforeCrafting](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeSelectionGameTests.java#L67) | 維持 | `restored.status() == MachineBlockEntity.Status.IDLE` |
| [partialLoadWaitsBeforeCraftingAmbiguousRecipe](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeSelectionGameTests.java#L83) | 維持 | `RecipeSelection.ambiguous(h.getLevel(), TYPE, holder)` ／ `ItemStack.matches(output(automatic), holder.value().result()) && ItemStack.matches(output(fixed), holder.value().result())` |
| [autoNeedsExactInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeSelectionGameTests.java#L105) | 維持 | `ItemStack.matches(output(exact), recipe.result())` ／ `ItemStack.matches(output(fixed), recipe.result()) && fixed.items().getStackInSlot(3).is(Items.DIRT)` |
| [selectionIsSavedAndCleared](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeSelectionGameTests.java#L123) | 維持 | `id.toString().equals(tag.getString("selected_recipe"))` ／ `id.equals(machine.selectedRecipe())` |
| [ambiguityCacheFollowsRecipeReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeSelectionGameTests.java#L137) | 維持 | `RecipeSelection.ambiguous(h.getLevel(), TYPE, holder) && machine.status() == MachineBlockEntity.Status.IDLE` ／ `machine.status() == MachineBlockEntity.Status.RUNNING` |
| [selectedIndexFollowsRecipeReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RecipeSelectionGameTests.java#L158) | 維持 | `before > 0 && menu.value(MachineBlockEntity.D_SELECTED) == before + 1` ／ `selected.id().equals(machine.selectedRecipe())` |

### ReleaseReadinessGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [leftoverDepositDoesNotAbandonNextLease](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReleaseReadinessGameTests.java#L47) | 維持 | `next.type() == WorkJob.Type.CRAFT` ／ `order.steps.getFirst().inProgress == 0` |
| [tidyItemsSurviveAndroidDeath](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReleaseReadinessGameTests.java#L79) | 維持 | `drop.isRemoved()` ／ `count == 7` |
| [patrolReportCountsOnlyUnreportedKills](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReleaseReadinessGameTests.java#L101) | 維持 | `firstText.getArgs()[1].equals(2)` ／ `report.invoke(patrol) == null` |
| [sittingRequiresSpaceForTheAndroid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ReleaseReadinessGameTests.java#L133) | 維持 | `find.invoke(life, helper.getLevel()) == null` ／ `helper.absolutePos(at).equals(find.invoke(life, helper.getLevel()))` |

### RelocationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [wrenchPreservesContentsFluidsEnergyAndSidesOnPlacement](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L25) | 維持 | `h.getBlockState(a).isAir()` ／ `restored.itemSides().packed() == sides` |
| [wrenchRequiresSneakingAndIgnoresOtherInventories](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L71) | 維持 | `h.getBlockEntity(a) != null` ／ `h.getBlockEntity(chest) != null` |
| [wrenchRetainsGeneratorAndCatalystDeviceState](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L88) | 維持 | `!(packed.isEmpty())` ／ `after != null && expected.equals(after.saveCustomOnly(h.getLevel().registryAccess()))` |
| [wrenchDropsOnePackedDeviceWhenInventoryIsFull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L130) | 維持 | 失敗時のメッセージ「Full inventory lost contents or produced extra loose drops: 」 |
| [relocatingAnchorReleasesOldTicketsAndRestartsAtNewPosition](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L151) | 維持 | `original.loadedRadius() >= 0` ／ `restored.loadedRadius() >= 0` |
| [wrenchCableModeTakesBackCables](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L188) | 維持 | `io.github.genichimaruo.singulo.item.RelocationWrenchItem.mode(wrench) == 1` ／ `!(h.getBlockState(new BlockPos(6, 1, 2)).isAir())` |
| [wrenchRespectsCanceledBreaksForEachBlock](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RelocationGameTests.java#L228) | 維持 | `h.getLevel().getBlockEntity(h.absolutePos(machine)) == kiln && kiln.items().getStackInSlot(0).getCount() == 13` ／ `player.getInventory().countItem(SinguloBlocks.COPPER_WIRE.get().asItem()) == 2` |

### RuinGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [observationPostCacheHoldsOneExpedition](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L56) | 維持 | `logs >= 3 && logs <= 5` ／ `units >= 6 && units <= 10` |
| [cacheRegeneratesAfterSevenDays](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L67) | 維持 | `cache.isEmpty()` ／ `count(cache, item("observation_log")) >= 3` |
| [dormantSeedOnlyOnFirstFill](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L81) | 維持 | `count(cache, item("dormant_singularity_seed")) == 1` ／ `count(cache, item("dormant_singularity_seed")) == 0` |
| [guardDockLaunchesTieredDrones](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L95) | 維持 | `drones.size() == (tier == 1 ? 2 : 3)` ／ `d.isNoGravity()` |
| [droneBoltsAreReducedByArmor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L114) | 維持 | `bolts.size() == 1 && bolts.getFirst().armored()` ／ `bare.getDeltaMovement().equals(movement) && armored.getDeltaMovement().equals(movement)` |
| [healthyDroneDescendsAndCannotShootFromHighAbove](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L142) | 維持 | 失敗時のメッセージ「高空から射撃できてしまう」 ／ `drone.getY() <= target.getY() + 2.8` |
| [droneRamAndPulsePreserveVictimMovement](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L169) | 維持 | `target.getHealth() < before && target.getDeltaMovement().equals(movement)` ／ `!(target.getDeltaMovement().equals(movement))` |
| [crippledDroneFliesLow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L194) | 維持 | `!(drone.crippled())` ／ `drone.getY() <= floor + 1.5 + 0.3` |
| [droneDropsNothing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L208) | 維持 | `drone.getMaxHealth() == 24` ／ `helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(helper.absolutePos(POS)).inflate(4)).isEmpty()` |
| [detectorDescribesDirectionAndBand](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L221) | 維持 | `northeast.contains("direction.singulo.northeast")` ／ `south.contains("direction.singulo.south")` |
| [ruinTemplatesHaveCacheAndGuards](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L248) | 維持 | `template.isPresent()` ／ `caches.get(0).state().getValue(RuinCacheBlock.SEALED) == RuinCacheBlockEntity.GUARDED.contains(ruin)` |
| [gradedRuinClearsGroundAroundBuilding](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L286) | 維持 | `helper.assertBlockPresent(grass, new BlockPos(3, floor - 1, 3))` ／ `helper.assertBlockPresent(grass, new BlockPos(2, floor, 2))` |
| [ruinCommandPlacesRuin](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L327) | 維持 | `size != null` ／ `found` |
| [compassUnlocksNextRuinOnlyAfterClearing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinGameTests.java#L345) | 維持 | `io.github.genichimaruo.singulo.item.ExplorerCompassItem.level(compass) == 1` ／ 失敗時のメッセージ「調整したら次の遺構を探す向きにならない」 |

### RuinInteractionGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [anchorRequiresConfirmationFromTheSamePlayer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinInteractionGameTests.java#L59) | 維持 | `!anchor.embedded() && firstCore.getCount() == 1 && secondCore.getCount() == 1` ／ `anchor.embedded() && firstCore.isEmpty() && secondCore.getCount() == 1` |
| [peacefulRuinsKeepSummoningItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinInteractionGameTests.java#L78) | 維持 | `core.awaken(level) == null` ／ `item.getCount() == 1 && console.activeWarden(level) == null && console.activeArchivist(level) == null` |
| [probeYieldUsesTheConfiguredExpeditionLoot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuinInteractionGameTests.java#L111) | 維持 | `manual >= 12 && manual <= 20 && automated >= 12 && automated <= 20` |

### RuntimeLifecycleGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [closingLevelReleasesLiveDeviceRegistryAndFields](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuntimeLifecycleGameTests.java#L35) | 維持 | `map(WormholePortBlockEntity.class, "LOADED").containsKey(level)` ／ `TimeFields.state(level, pos.east()) == 0 && !ArenaShield.active(owner)` |
| [closingLevelDiscardsPendingFormationEffects](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuntimeLifecycleGameTests.java#L54) | 維持 | `before > 0` ／ `queue.size() == before - 1` |
| [logoutAndDimensionChangeClearHeldInput](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuntimeLifecycleGameTests.java#L71) | 維持 | `map(GravitonManipulatorItem.class, "CHARGING").containsKey(player.getUUID())` ／ `!(map(GravitonManipulatorItem.class, "CHARGING").containsKey(player.getUUID()))` |
| [expiredCombatAttributionReleasesBossReference](../../src/gameTest/java/io/github/genichimaruo/singulo/test/RuntimeLifecycleGameTests.java#L87) | 維持 | `map(BossCombatLog.class, "SLAMS").containsKey(player.getUUID())` ／ `!(slams.containsKey(player.getUUID()))` |

### SaveRecoveryGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [machinesKeepTheirSlotsWhenSavedSizeIsWrong](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SaveRecoveryGameTests.java#L25) | 維持 | `turbine.items().getSlots() == 2 && turbine.items().getStackInSlot(1).getCount() == 3` ／ `kiln.items().getStackInSlot(kiln.type().outputSlot()).getCount() == 3` |
| [reactorResumesWithIncompleteCollapseState](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SaveRecoveryGameTests.java#L51) | 維持 | `reactor.spinTargetIndex() == PenroseReactorBlockEntity.SPIN_TARGETS.length - 1` ／ `level.getBlockState(h.absolutePos(nearby)).isAir()` |
| [wormholeKeepsEntitySearchWithinItsMaximumRadius](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SaveRecoveryGameTests.java#L74) | 維持 | `mouth.size() == WormholeMouthBlockEntity.MAX_SIZE && mouth.targetSize() == mouth.size()` ／ `mouth.size() == 0 && mouth.targetSize() == 1` |
| [monitorKeepsReadablePartsOfAnOldReport](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SaveRecoveryGameTests.java#L93) | 維持 | 失敗時のメッセージ「A missing label or removed item damaged the whole report」 |

### SealedGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [sealedContainerOpensWithKey](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L44) | 維持 | `box.phase() == Phase.SEALED` ／ `!(box.isEmpty())` |
| [breakingSealedContainerLosesContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L65) | 維持 | `helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(pos)).inflate(3)).isEmpty()` |
| [craftedContainerCanBeSealedAndReopened](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L81) | 維持 | `box.phase() == Phase.OPEN` ／ `box.getItem(3).is(Items.EMERALD) && box.getItem(3).getCount() == 5` |
| [sneakUseWithKeySealsThroughInteraction](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L109) | 維持 | `box.phase() == Phase.SEALING` ／ `key.isEmpty()` |
| [hoppersCannotTakeFromCacheOrContainer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L133) | 維持 | `handler == null \|\| handler.getSlots() == 0` ／ `container.getItem(0).getCount() == 3` |
| [playerPlacedCacheDoesNotRefill](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L150) | 維持 | `cache.isEmpty()` ／ `!(natural.isEmpty())` |
| [overclockChipSpeedsUpMachine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L169) | 維持 | `fast.slotAccepts(fast.type().upgradeSlot(), item("overclock_chip"))` ／ `h2 > h1` |
| [stabilizerDoublesCatalystLife](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L197) | 維持 | `d.remaining() == 1800 && d.max() == 2000` ／ `CatalystStabilizerItem.stabilized(catalyst)` |
| [dimensionalPocketKeepsContents](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L209) | 維持 | `again.getItem(5).is(Items.GOLD_INGOT) && again.getItem(5).getCount() == 7` |
| [gravityBootsPreventFallDamage](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SealedGameTests.java#L221) | 維持 | `player.getHealth() == before` |

### SinguloGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [kilnMakesSteel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L46) | 維持 | `kiln.items().getStackInSlot(kiln.type().outputSlot()).is(item("steel_ingot"))` |
| [kilnWithoutPowerWaits](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L54) | 補強・無給電時の原料保存 | `kiln.items().getStackInSlot(kiln.type().outputSlot()).isEmpty()` ／ `kiln.items().getStackInSlot(0).is(item("steel_blend")) && kiln.items().getStackInSlot(0).getCount() == 1` |
| [compressorMassModeMakesPellet](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L67) | 維持 | `index >= 0` ／ `compressor.items().getStackInSlot(0).getCount() == 4` |
| [compressorMakesSteelPlate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L89) | 維持 | `compressor.items().getStackInSlot(compressor.type().outputSlot()).is(item("steel_plate"))` |
| [assemblerMakesQuantumModule](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L97) | 維持 | `assembler.items().getStackInSlot(assembler.type().outputSlot()).is(item("quantum_computing_module"))` ／ `entangled.getCount() == 1` |
| [electrolyzerSplitsWater](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L110) | 維持 | `hydrogen.getAmount() >= 200` ／ `oxygen.getAmount() >= 100` |
| [compressorCrushesCalciteIntoLimestonePowder](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L125) | 維持 | `new ItemStack(item("limestone_powder")).is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, Singulo.id("ceramic_flux")))` ／ `out.is(item("limestone_powder")) && out.getCount() == 2` |
| [compressorTurnsCharcoalIntoCarbonDust](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L138) | 維持 | `new ItemStack(item("carbon_dust")).is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, Singulo.id("carbon")))` ／ `compressor.items().getStackInSlot(0).isEmpty()` |
| [kilnSmeltsRawMeteoricIron](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L152) | 維持 | `kiln.items().getStackInSlot(kiln.type().outputSlot()).is(item("meteoric_iron_ingot"))` |
| [kilnBlowsOxygenIntoSteel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L162) | 維持 | `out.is(item("steel_ingot")) && out.getCount() == 2` |
| [kilnFiresPhosphorIntoGlowstone](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L176) | 維持 | `out.is(net.minecraft.world.item.Items.GLOWSTONE_DUST) && out.getCount() == 4` |
| [peltierCoolerFreezesWater](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L188) | 維持 | `cooler.items().getStackInSlot(cooler.type().outputSlot()).is(net.minecraft.world.item.Items.ICE)` |
| [compressorRecyclesIronArmor](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L198) | 維持 | `out.is(net.minecraft.world.item.Items.IRON_NUGGET) && out.getCount() == 48` |
| [electrolyzerHydrogenCostIgnoresMonopole](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L215) | 維持 | `usage > 0` ／ `perMb > io.github.genichimaruo.singulo.machine.HydrogenFuelCellBlockEntity.fePerMb()` |
| [idleMachineExplainsWhy](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L234) | 維持 | `empty.kind() == io.github.genichimaruo.singulo.machine.MachineDiagnosis.Kind.EMPTY` ／ `water.kind() == io.github.genichimaruo.singulo.machine.MachineDiagnosis.Kind.MISSING && water.lines().stream().anyMatch((c)->c.getString().contains("150"))` |
| [fluidCanisterCarriesAnyFluid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L251) | 維持 | 失敗時のメッセージ「重ねたまま詰まってしまう」 ／ `mixed.fill(new FluidStack(SinguloFluids.get("oxygen"), 100), IFluidHandler.FluidAction.SIMULATE) == 0` |
| [archiveCopiesObservationLog](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L272) | 維持 | `archive.items().getStackInSlot(archive.type().outputSlot()).is(item("data_card_observation_log"))` ／ `log.is(item("observation_log")) && UsesHelper.remaining(log) == 15` |
| [archiveRestoresControlUnit](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L286) | 維持 | `out.is(item("control_unit"))` ／ `archive.items().getStackInSlot(0).isEmpty()` |
| [usesWearAndRepairLimit](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L301) | 維持 | `worn.is(item("degraded_control_unit"))` ／ `data != null && data.max() == 12 && data.repairs() == 1` |
| [thermoelectricCampfireBlueIce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L323) | 維持 | `energy >= 55 * 40 && energy <= 56 * 60` ／ `helper.assertBlockPresent(Blocks.BLUE_ICE, MACHINE.east())` |
| [thermoelectricLavaMeltsIce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L338) | 維持 | `helper.succeedWhenBlockPresent(Blocks.WATER, MACHINE.east())` |
| [copperWireCarriesPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L347) | 維持 | `kiln.energy().getEnergyStored() > 200` |
| [fuelCellKeepsUnpairedHydrogenUntilOxygenPairIsComplete](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L363) | 維持 | `cell.energy().getEnergyStored() == 9` ／ `cell.hydrogen().isEmpty() && cell.oxygen().isEmpty()` |
| [spareCablesAreRecycled](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SinguloGameTests.java#L387) | 維持 | `recipes.byKey(Singulo.id("crafting/superconducting_cable_from_copper_wire")).isPresent()` ／ `kiln.items().getStackInSlot(kiln.type().outputSlot()).is(net.minecraft.world.item.Items.COPPER_INGOT)` |

### SpentItemGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [pipesCanPullSpentOriginalWhileProductBlocksOutput](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SpentItemGameTests.java#L43) | 維持 | `cap != null && cap.extractItem(0, 1, false).isEmpty()` ／ `cap.extractItem(0, 1, false).isEmpty()` |
| [pendingOriginalSurvivesSaveAndMovesAfterOutputIsTaken](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SpentItemGameTests.java#L59) | 維持 | `!be.automationItems().extractItem(0, 1, true).isEmpty()` ／ `be.items().getStackInSlot(0).isEmpty() && out.is(item("observation_log", 1).getItem()) && UsesHelper.get(out).used() == 16 && UsesHelper.canRestore(out)` |
| [hopperCollectsProductAndSpentOriginalWithAutoEjectOff](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SpentItemGameTests.java#L74) | 維持 | `!(be.itemSides().ejectEnabled())` ／ `logs == 1 && cards == 1 && be.items().getStackInSlot(0).isEmpty() && be.items().getStackInSlot(be.type().outputSlot()).isEmpty()` |
| [automaticEjectionMovesBothOutputsOnlyAfterEnabled](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SpentItemGameTests.java#L96) | 維持 | `logs == 1 && cards == 1 && be.items().getStackInSlot(0).isEmpty()` |
| [controlUnitReturnsThroughPortWithRepairHistory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SpentItemGameTests.java#L116) | 維持 | `be.items().getStackInSlot(be.type().outputSlot()).getCount() == 4` ／ `cap.extractItem(4, 1, false).isEmpty()` |
| [insertedRepairInputStaysUntilRestored](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SpentItemGameTests.java#L142) | 維持 | `!be.items().getStackInSlot(0).isEmpty() && be.items().getStackInSlot(be.type().outputSlot()).isEmpty()` ／ 失敗時のメッセージ「Repair no longer works」 |

### Stage2GameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [coolingTowerAcceptsPortAtCasingCorner](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L74) | 維持 | `tower.structureSize() == 7` ／ 失敗時のメッセージ「角のポートがコントローラにつながらない」 |
| [replacedPortAtSamePositionRelinks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L88) | 維持 | `helper.getLevel().getBlockEntity(port) instanceof io.github.genichimaruo.singulo.multiblock.PortBlockEntity p && controller.equals(p.controllerPos())` ／ `tower.structureSize() == 7` |
| [portSwappedIntoFormedTowerWorksWithoutReplacingController](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L111) | 維持 | `tower.structureSize() == 7` ／ `helper.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, panel, null) != null` |
| [placingControllerLastPlaysFormation](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L138) | 維持 | `io.github.genichimaruo.singulo.multiblock.FormationEffect.queuedSparks() == 0` ／ `io.github.genichimaruo.singulo.multiblock.FormationEffect.queuedSparks() > 0` |
| [coolingTowerMakesLiquidNitrogen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L162) | 維持 | `tower.structureSize() == 7` ／ `viaPort != null && drainable(viaPort, "liquid_nitrogen") > 0` |
| [tallCoolingTowerLiquefiesHelium](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L178) | 維持 | `tower.structureSize() == 10` ／ `drainable(tower.automationFluids(), "liquid_helium") >= 100` |
| [coolingTowerMakesSuperconductingCoil](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L190) | 維持 | `out.is(item("superconducting_coil")) && out.getCount() == 4` ／ `UsesHelper.remaining(tower.items().getStackInSlot(4)) == 15` |
| [coolingTowerBreaksWhenCasingRemoved](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L208) | 維持 | `tower.structureSize() == 7` ／ `tower.structureSize() == 0` |
| [acceleratorMakesMuonBundles](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L223) | 維持 | `accelerator.structureSize() == side` ／ `accelerator.items().getStackInSlot(accelerator.type().outputSlot()).is(item("muon_bundle"))` |
| [acceleratorFusesNihonium](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L251) | 維持 | `accelerator.structureSize() == side` ／ `accelerator.items().getStackInSlot(accelerator.type().outputSlot()).is(item("nihonium"))` |
| [acceleratorTransmutesBismuthIntoGold](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L278) | 維持 | `accelerator.items().getStackInSlot(accelerator.type().outputSlot()).is(Items.GOLD_INGOT)` |
| [oldMachinesKeepTheirItemsAfterSlotChanges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L304) | 維持 | `reactor.items().getStackInSlot(0).getCount() == 3` ／ `reactor.items().getStackInSlot(MachineType.CATALYTIC_REACTOR.upgradeSlot()).is(item("monopole_upgrade"))` |
| [catalyticReactorRefinesCopperWithBismuth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L330) | 維持 | `reactor.items().getStackInSlot(out).is(Items.COPPER_INGOT) && reactor.items().getStackInSlot(out).getCount() == 6` ／ `reactor.items().getStackInSlot(out + 1).is(item("bismuth_ingot"))` |
| [catalyticReactorMakesMuonCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L348) | 維持 | `reactor.items().getStackInSlot(reactor.type().outputSlot()).is(item("muon_catalyst"))` |
| [catalystTierRules](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L365) | 維持 | `upper.usable() && upper.speed() == 1.25 && Math.abs(upper.consumption() - 0.8) < 1.0E-9` ／ `spent.is(TagKey.create(Registries.ITEM, Singulo.id("muon_catalysts")))` |
| [cryogenicTurbineRunsOnLavaAndNitrogen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L393) | 維持 | `first[0] > 0` ／ `perMb <= 250 * 0.9 + 1.0E-6` |
| [oldCryogenicTurbineNoticesOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L423) | 維持 | `!turbine.legacyNotice()` ／ `turbine.legacyNotice()` |
| [cryogenicTurbineEmptiesCartridges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L459) | 維持 | `turbine.tank().getFluidInTank(0).getAmount() == 300` ／ `slots.extractItem(1, 1, false).is(item("empty_coolant_cartridge")) && slots.getStackInSlot(1).getCount() == 2` |
| [coolantCartridgeIsAFluidContainer](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L480) | 維持 | `full.drain(50, IFluidHandler.FluidAction.SIMULATE).isEmpty()` ／ `empty.getContainer().is(item("coolant_cartridge"))` |
| [coolingTowerQuenchesLavaIntoObsidian](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L496) | 維持 | `tower.items().getStackInSlot(tower.type().outputSlot()).is(Items.OBSIDIAN)` |
| [coolingTowerNitrogenCostIsFixedPerCraft](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L506) | 維持 | `drainable(tower.automationFluids(), "liquid_nitrogen") >= 100` ／ `used >= 24900 && used <= 25100` |
| [muonFusionReactorBurnsCatalystAndWater](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L520) | 維持 | `reactor.items().getStackInSlot(0).isEmpty()` ／ `slots.extractItem(1, 1, false).is(item("spent_muon_catalyst")) && slots.getStackInSlot(1).isEmpty()` |
| [muonFusionReactorBurnsOnlyRemainingCatalystLife](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L545) | 維持 | `io.github.genichimaruo.singulo.machine.MuonFusionReactorBlockEntity.burnTicks(fresh) == max / 2` ／ `reactor.burn() > 0 && reactor.burn() <= max / 4` |
| [coolingTowerOtherRecipesStayCheaperWhenTall](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L566) | 維持 | `usage > 0` ／ `usage <= 210` |
| [hydrogenFuelCellBurnsHydrogenAndOxygen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L579) | 維持 | `energy >= 240 * 9 && energy <= 240 * 11` ／ `energy <= usedH * 4.8 + 1` |
| [coolingTowerCryoMillsBones](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L599) | 維持 | `out.is(Items.BONE_MEAL) && out.getCount() == 6` |
| [smesFeedsKilnThroughSuperconductingCable](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L610) | 維持 | `kiln.energy().getEnergyStored() == kiln.energy().getMaxEnergyStored()` |
| [worldlineAnchorLoadsChunksWithCatalyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L629) | 維持 | `anchor.loadedRadius() == 1` ／ `worn >= 18 && worn <= 21` |
| [worldlineAnchorStopsWithoutPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L647) | 維持 | `anchor.loadedRadius() < 0` ／ `UsesHelper.get(anchor.catalyst()).used() == 0` |
| [cosmicMuonCollectorNeedsAltitude](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L660) | 維持 | `CosmicMuonCollectorBlockEntity.rateAt(helper.getLevel(), helper.absolutePos(pos)) == 0` ／ `CosmicMuonCollectorBlockEntity.rateAt(helper.getLevel(), new BlockPos(0, 250, 0)) == 1.0` |
| [catalystMagazineLoadsMergesAndSwaps](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L676) | 維持 | `mag.loaded().is(item("muon_catalyst")) && supply.getStackInSlot(0).getCount() == 1` ／ `out.size() == 3 && out.get(2).is(item("muon_catalyst")) && UsesHelper.get(out.get(2)).used() == 20` |
| [catalystDeviceReloadsWithoutStopping](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage2GameTests.java#L712) | 維持 | `anchor.catalystSlot().insertItem(0, nearlyDone, false).isEmpty()` ／ `anchor.loadedRadius() == 1` |

### Stage3GameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [synthesizerMakesEntangledPairs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L54) | 維持 | `out.is(item("entangled_element")) && out.getCount() == 2` |
| [laserCoolerMakesColdAtoms](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L69) | 維持 | `out.is(item("cold_atoms")) && out.getCount() == 2` ／ `UsesHelper.remaining(m.items().getStackInSlot(2)) == 31` |
| [laserCoolerMakesBoseCatalystFromSpentMuon](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L83) | 維持 | `m.items().getStackInSlot(m.type().outputSlot()).is(item("bose_condensate_catalyst"))` |
| [echoResonatorCopiesShardKeepingTemplate](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L96) | 維持 | `m.items().getStackInSlot(m.type().outputSlot()).is(Items.ECHO_SHARD)` ／ `template.is(Items.ECHO_SHARD) && UsesHelper.remaining(template) == 15` |
| [quantumHeatEngineOutputDependsOnCatalystTier](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L111) | 維持 | `full >= 200000 * 9 && full <= 200000 * 11` ／ `Math.abs(quarter * 4 - full) <= 400000` |
| [inertialStabilizerStopsExplosionDamage](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L156) | 維持・入力 `true` | `blastDirt` 内 `helper.assertBlockPresent(Blocks.DIRT, dirt)` ／ `blastDirt` 内 `helper.assertBlockNotPresent(Blocks.DIRT, dirt)` |
| [unpoweredStabilizerDoesNotProtect](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L162) | 維持・入力 `false` | `blastDirt` 内 `helper.assertBlockPresent(Blocks.DIRT, dirt)` ／ `blastDirt` 内 `helper.assertBlockNotPresent(Blocks.DIRT, dirt)` |
| [gauntletTargetsAndCharging](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage3GameTests.java#L167) | 維持 | `GravityGauntletItem.canAffect(helper.spawn(EntityType.ZOMBIE, POS))` ／ `GravityGauntletItem.energy(gauntlet).getEnergyStored() == 50000` |

### Stage4GameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [mixedSourcesMakeMixedLv1AndEightMakeLv2](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L52) | 維持 | `lv1.is(item("compressed_block_1"))` ／ `c.items().getStackInSlot(0).isEmpty()` |
| [plainLv1NeedsNine](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L81) | 補強・8個と9個の境界、完成数、消費数 | `c.items().getStackInSlot(c.type().outputSlot()).isEmpty()` ／ `result.is(item("compressed_block_2")) && result.getCount() == 1 && c.items().getStackInSlot(0).isEmpty()` |
| [compactorMakesDegenerateShell](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L102) | 維持 | `m.structureSize() == 5` ／ `drainable(m.automationFluids(), "liquid_nitrogen") == 0 && m.automationFluids().getFluidInTank(0).isEmpty()` |
| [casimirCavityMakesAxionThenExoticMatter](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L130) | 維持 | `m.structureSize() == 5` ／ `UsesHelper.get(catalyst).used() == 2 * 60 * 20` |
| [cavityNeedsVacuumBetweenMirrors](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L177) | 維持 | `m.structureSize() == 0` |
| [incubatorPurityHalvesLifeWhenHalfUnderpowered](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L190) | 維持 | `out.is(item("time_crystal_catalyst"))` ／ `Math.abs(tick - growth) <= 2` |
| [incubatorNeedsFullPowerForPlainItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L219) | 維持 | `m.items().getStackInSlot(m.type().outputSlot()).isEmpty()` ／ `m.items().getStackInSlot(0).is(Items.COPPER_BLOCK)` |
| [degenerateFurnaceBurnsLv2With5MFE](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L249) | 維持 | `f.structureSize() == 7` ／ `sink.energy().getEnergyStored() > 0` |
| [degenerateFurnaceRejectsPortOnFrame](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L269) | 維持 | `f.structureSize() == 0` |
| [cableNetworkIsLimitedByThinnestCable](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L281) | 維持 | `got > 0 && got <= 2000 * 21` |
| [topologicalWireCarries100MFE](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L301) | 維持 | `got >= 100000000 * 3` |
| [probeStationFetchesFromDiscoveredObservationPost](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage4GameTests.java#L321) | 維持 | `station.registerFrom(player) == 1` ／ `count(station, item("observation_log")) > logs` |

### Stage5RomanceGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [timeFieldsDilateAccelerateAndCancel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L62) | 維持 | `TimeFields.speed(level, at) == TimeFields.DILATION_SPEED && TimeFields.wear(level, at) == TimeFields.DILATION_WEAR` ／ `TimeFields.speed(level, at) == 1.0` |
| [tiplerCylinderDoublesFurnaceSpeed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L93) | 維持 | `helper.getBlockState(machinePos).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.BOOSTED)` ／ `helper.getTick() <= 150` |
| [tiplerCylinderNeedsFullShape](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L126) | 維持 | `tipler.status() == CatalystDeviceBlockEntity.Status.NOT_FORMED` |
| [shieldPermitLocksOutsiders](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L162) | 維持 | `shield.protectionLevel() == 4` ／ `shield.protectionLevel() == 0` |
| [shieldTowerStopsExplosionsAndGriefing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L197) | 維持 | `shield.protectionLevel() == 4` ／ `helper.assertBlockPresent(Blocks.DIRT, dirt)` |
| [shieldTowerWithCoreRepelsHostiles](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L220) | 維持 | `shield.protectionLevel() == 5` ／ `d > 5` |
| [advancedAnchorScalesAndEmbedsCore](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L239) | 維持 | `anchor.loadedRadius() == 3` ／ `anchor.catalyst().isEmpty()` |
| [gravitonManipulatorTargetsAndCrush](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L262) | 維持 | `manipulator.affects(golem, GravityGauntletItem.Mode.LEVITATE)` ／ `GravityGauntletItem.energy(new ItemStack(manipulator)).getMaxEnergyStored() == GravitonManipulatorItem.CAPACITY` |
| [gravitonManipulatorRepelsMobsAndProjectiles](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L294) | 維持 | `zombie.getDeltaMovement().x > 0.3` ／ `arrow.getDeltaMovement().x < 0` |
| [metricDriveChangesGravityAndUsesExoticMatter](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5RomanceGameTests.java#L314) | 維持 | `Math.abs(player.getAttributeValue(Attributes.GRAVITY) - normal * 0.25) < 1.0E-9` ／ `player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 0 && Math.abs(player.getAttributeValue(Attributes.GRAVITY) - normal) < 1.0E-9` |

### Stage5WormholeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [wormholeGeneratorMakesPairWithOneGigawattForTenSeconds](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L57) | 維持 | `gen.output().getStackInSlot(0).isEmpty()` ／ `gen.core().equals(helper.absolutePos(new BlockPos(3, 3, 3)))` |
| [wormholeGeneratorIoPortAnywhere](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L76) | 維持 | `gen.formed()` ／ `items != null` |
| [stabilizerSealsMouthsAndRejectsExpiredOnes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L92) | 維持 | `UnstableMouthItem.expired(old, helper.getLevel())` ／ `st.items().getStackInSlot(WormholeStabilizerBlockEntity.SLOT_CASING).isEmpty()` |
| [wormholePortsLinkEnergyItemsAndFluids](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L121) | 維持 | `items != null && energy != null && fluids != null` ／ `ma.partner() != null` |
| [wormholePortsLinkOnlyMatchingChannels](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L170) | 維持 | `items != null && items.getSlots() == 0` ／ `b.channel() == 0` |
| [wormholePortRankCrossesChunksAndTracksReloads](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L211) | 維持 | `mouth.rankOf(across) > 0 && mouth.rankOf(boundary) > mouth.rankOf(across) && mouth.rankOf(outside) == 0` ／ `mouth.rankOf(across) > 0` |
| [wormholeMouthRunsOnlyNearestPorts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L241) | 維持 | `a.portLimit() == 8 && a.rankedPorts().size() == 9` ／ `a.rankOf(original) == 0 && a.rankOf(replacement) == expected && a.portActive(replacement)` |
| [wormholeMouthClosesInsteadOfVanishing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L295) | 維持 | `helper.assertBlockPresent(SinguloBlocks.WORMHOLE_MOUTH.get(), pos)` ／ `m.size() == 1` |
| [wormholeMouthFirstPlacementGrace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L313) | 維持 | `a.grace() == WormholeMouthBlockEntity.GRACE_TICKS && a.size() == 1` ／ `b.grace() == 0 && b.size() == 0` |
| [wormholeMouthUpkeepScalesWithThroatArea](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L333) | 維持 | `WormholeMouthBlockEntity.area(1) == 9 && WormholeMouthBlockEntity.area(3) == 49` ／ `Math.abs(m.upkeepPerTick() - 1.0) < 1.0E-9` |
| [containmentTankLeaksWithoutPowerAndKeepsContentsAsItem](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L345) | 維持 | `tank.tank().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE) == 0` ／ `placed.amount() == before` |
| [manipulatorConeAndDarkMatterFuel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/Stage5WormholeGameTests.java#L376) | 維持 | `targets.size() == 2 && targets.contains(front1) && targets.contains(front2)` ／ `player.getInventory().getItem(3).getOrDefault(SinguloComponents.DARK_MATTER.get(), 0) == 250` |

### SupplyPortGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [supplyGhostEntriesNeverCreateOrConsumePhysicalItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SupplyPortGameTests.java#L15) | 維持 | `port.entries().getItem(0).getCount() == 1 && menu.getCarried().getCount() == 64` ／ `port.entries().getItem(0).isEmpty() && menu.rank(0) == 1 && menu.mode(0) == SupplyPortBlockEntity.MODE_BOTH` |
| [supplyMenuRejectsInvalidButtonAndSlotIndices](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SupplyPortGameTests.java#L41) | 維持 | `!(menu.clickMenuButton(player, button))` ／ `menu.mode(0) == SupplyPortBlockEntity.MODE_BOTH && menu.rank(0) == 1` |

### SupporterCreditsGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [bundledRosterIsValid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SupporterCreditsGameTests.java#L25) | 維持 | `stream != null` ／ `roster.entries().size() <= 100` |
| [allHundredNamesSurvivePaging](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SupporterCreditsGameTests.java#L37) | 維持 | `displayed.equals(entries)` ／ `roster.entries().size() == 100` |
| [unicodeNamesAndBothTiersLoad](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SupporterCreditsGameTests.java#L58) | 維持 | `roster.entries().getFirst().name().equals("日本語 é")` ／ `roster.entries().get(1).tier() == Tier.RAINBOW` |
| [invalidRostersAreRejected](../../src/gameTest/java/io/github/genichimaruo/singulo/test/SupporterCreditsGameTests.java#L73) | 維持 | `rejected` ／ `SupporterCredits.EMPTY.pageCount(4) == 0 && SupporterCredits.EMPTY.page(0, 4).isEmpty()` |

### TeamSharingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [teammatesOfTheOwnerShareDevices](../../src/gameTest/java/io/github/genichimaruo/singulo/test/TeamSharingGameTests.java#L26) | 維持 | `!(station.mayOperate(mate))` ／ `port.mayOperate(mate)` |

### UsesStackGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [unusedOriginalsAndPartsStackButUsedOnesDoNot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/UsesStackGameTests.java#L23) | 維持 | `fresh.getMaxStackSize() == 64` ／ `!(ItemStack.isSameItemSameComponents(fresh, repaired))` |
| [archiveTakesOneOriginalAndUsesOnlyThatOne](../../src/gameTest/java/io/github/genichimaruo/singulo/test/UsesStackGameTests.java#L42) | 維持 | `simulated.getCount() == 63 && archive.items().getStackInSlot(0).isEmpty()` ／ `rest.getCount() == 63 && rest.getMaxStackSize() == 64 && UsesHelper.remaining(rest) == 16` |
| [menuShiftClickInsertsOnlyOneOriginalAndNormalMaterialsStillStack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/UsesStackGameTests.java#L64) | 維持 | `menu.getSlot(0).getMaxStackSize(item("quantum_data_fragment", 64)) == 1` ／ `rest.isEmpty() && archive.items().getStackInSlot(1).getCount() == 64` |

### WormholeFluidPipeGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [pipeChecksEachRemoteInput](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeFluidPipeGameTests.java#L39) | 維持 | `electrolyzer.automationFluids().getFluidInTank(0).isEmpty()` ／ `normal.fill(hydrogen, FluidAction.EXECUTE) == 1000 && FluidStack.matches(hydrogen, electrolyzer.automationFluids().getFluidInTank(0))` |
| [pipeLeavesRemoteTurbineFuelInPlace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeFluidPipeGameTests.java#L65) | 維持 | `receiver.sendTank().isEmpty() && FluidStack.matches(nitrogen, turbine.tank().getFluidInTank(0))` ／ `normal.drain(2000, FluidAction.EXECUTE).isEmpty() && turbine.tank().getFluidInTank(0).getAmount() == 1000` |

### WormholeTransitGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [wormholeTransitDetectsEntryBetweenLogisticsPulses](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L31) | 維持 | `h.getLevel().getGameTime() % 5 != 0` ／ `player.position().distanceToSqr(Vec3.atCenterOf(b.getBlockPos())) < 30` |
| [wormholeTransitCrossesDimensionsToLoadedSafePartner](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L43) | 維持 | `a.partner() == b && b.partner() == a` ／ `player.serverLevel() == target && player.position().distanceToSqr(Vec3.atCenterOf(pos)) < 30 && player.isOnPortalCooldown()` |
| [wormholeTransitRequiresBothUpgradesAndUsesCooldown](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L77) | 維持 | `player.position().equals(start)` ／ `player.position().distanceToSqr(Vec3.atCenterOf(b.getBlockPos())) < 30 && player.isOnPortalCooldown()` |
| [wormholeTransitKeepsPositionFacingAndMomentum](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L96) | 維持 | `a.partner() == b && b.partner() == a` ／ `player.position().distanceToSqr(Vec3.atCenterOf(h.absolutePos(B))) < 9 && player.isOnPortalCooldown()` |
| [wormholeCarriesArrowsToTheOtherMouth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L131) | 維持 | `a.partner() == b && b.partner() == a` ／ `arrow.getDeltaMovement().x > 0.9 && Math.abs(arrow.getDeltaMovement().z) < 1.0E-6` |
| [wormholeProjectilesRespectEntitiesBeforeTheMouth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L157) | 維持 | `a.partner() == b` ／ `ownerEvent.isCanceled() && owned.position().distanceToSqr(WormholeTransit.center(b)) < 4` |
| [wormholeTransitLoadsTheUnloadedFarMouth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L188) | 維持 | `!(nether.isLoaded(far))` ／ `nether.isLoaded(far)` |
| [wormholeExitRejectsMissingFloorFluidAndObstruction](../../src/gameTest/java/io/github/genichimaruo/singulo/test/WormholeTransitGameTests.java#L206) | 維持 | `WormholeTransit.findSafeExit(b, h.getLevel(), player) == null` ／ `WormholeTransit.findSafeExit(b, h.getLevel(), player) != null` |

### ZeroGravityGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [zeroGravityBlockLiftsWeightAbove](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ZeroGravityGameTests.java#L32) | 維持 | `ZeroGravity.weightless(inside)` ／ `!(ZeroGravity.weightless(inside))` |
| [controllerRaisesHeightAtExponentialCost](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ZeroGravityGameTests.java#L56) | 維持 | `Math.abs(ZeroGravity.costPerBlock(15) / (double)ZeroGravity.costPerBlock(14) - 1.4) < 0.02` ／ `ZeroGravity.weightless(high)` |
| [largePanelGroupIsFullyPowered](../../src/gameTest/java/io/github/genichimaruo/singulo/test/ZeroGravityGameTests.java#L80) | 維持 | `r != null && r.panels() == total` ／ `level.getBlockState(origin.offset(side - 1, side - 1, side - 1)).getValue(io.github.genichimaruo.singulo.gravity.GravityPanelBlock.POWERED)` |

### AndroidDecorationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [teacupPlacesAsDyedBlockAndDropsItself](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidDecorationGameTests.java#L29) | 維持 | `helper.assertBlockPresent(io.github.genichimaruo.singulo.registry.SinguloBlocks.TEACUP.get(), placed)` ／ 失敗時のメッセージ「壊しても同じ色のティーカップが落ちない: 」 |
| [androidWearsFiveAccessoriesAtOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidDecorationGameTests.java#L61) | 維持 | `RuinAndroid.DECOR_SLOTS == 5` ／ `((io.github.genichimaruo.singulo.android.AndroidAccessoryItem)worn.getItem()).color(worn) == 1193040 + part` |
| [oldDecorMovesToTheFaceAndWaistSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidDecorationGameTests.java#L106) | 維持 | `b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE).is(item("android_glasses"))` ／ 失敗時のメッセージ「移したあとに元の枠に残る」 |
| [androidGlassFiltersAndroids](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidDecorationGameTests.java#L128) | 維持 | `!(barrier.getCollisionShape(level, at, CollisionContext.of(android)).isEmpty())` ／ `!(gate.getCollisionShape(level, at, CollisionContext.of(pig)).isEmpty())` |
| [surveyGlassesKeepTheirHeight](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidDecorationGameTests.java#L146) | 維持 | `io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey) == 0` ／ 失敗時のメッセージ「高さ0のメガネに値が残り、高さ0の新品と重ならない」 |
| [androidBlocksOpenEyesWhenUsed](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidDecorationGameTests.java#L167) | 維持 | `!(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit))` ／ `helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit)` |

### AndroidEquipmentGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [tankTakesBuckets](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L32) | 維持 | `a.useTankContainer(player, 0)` ／ `a.clearTank(1) && a.tanksEmpty()` |
| [batteryUpgradeRaisesCharge](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L55) | 維持 | `a.maxCharge() == RuinAndroid.CHARGE_MAX` ／ `a.maxCharge() == RuinAndroid.CHARGE_MAX * 3 / 2 && a.charge() == a.maxCharge()` |
| [backpackTiersSetCapacity](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L76) | 維持 | `a.carryCapacity() == RuinAndroid.CARRY_SLOTS` ／ `backpack.mayPickup(player)` |
| [androidInventoryKeepsSlots](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L115) | 維持 | `RuinAndroid.isArmorPlate(b.inventory().getItem(RuinAndroid.SLOT_PLATE))` ／ `RuinAndroid.isArmorPlate(c.inventory().getItem(RuinAndroid.SLOT_PLATE))` |
| [externalBackpackStoresAndSuppliesWorkCargo](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L144) | 維持 | `android.addToCarry(cargo).getCount() == 3` ／ `android.takeFromCarry(cargo, 3) && android.inventory().getItem(RuinAndroid.PACK_START).isEmpty()` |
| [carryStacksSameItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L162) | 維持 | `rest.isEmpty() && stacks.get() == 2` ／ `stacks.get() == 2` |
| [androidSortsCarriedItems](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L188) | 維持 | `a.sortCarry()` ／ `inv.getItem(RuinAndroid.CARRY_START + 2).isEmpty() && inv.getItem(RuinAndroid.CARRY_START + 3).isEmpty()` |
| [androidStashesIntoNearbyChest](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L213) | 維持 | `a.requestStash() != null` ／ `a.inventory().getItem(RuinAndroid.CARRY_START).isEmpty()` |
| [stashSkipsFullStorage](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L233) | 維持 | `!((boolean)accepts.invoke(a, helper.absolutePos(full)))` ／ `!(helper.absolutePos(full).equals(target.get(a)))` |
| [androidStashesViaSupplyPort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidEquipmentGameTests.java#L257) | 維持 | `(boolean)accepts.invoke(a, helper.absolutePos(port))` ／ `a.inventory().getItem(RuinAndroid.CARRY_START).isEmpty()` |

### AndroidFabricationGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [stationPrintsOneGuard](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L40) | 維持 | `list.size() == 1` ／ `!(a.hurt(helper.getLevel().damageSources().magic(), 5))` |
| [printUnitHalvesPrinting](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L59) | 維持 | `s.hasPrintUnit()` ／ `seen[1] - seen[0] <= RuinAndroid.PRINT_TICKS / 2 + 2` |
| [transferUpgradePassesInventory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L88) | 維持 | `first.fillTanks(water, false) == 1000` ／ `next.tankAmount(water) == 1000 && next.chemAmount("mekanism:oxygen") == 725` |
| [fabricatorKeepsUnloadedAndroid](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L169) | 維持 | `memories(helper, at) == 0` ／ `f.alive() == 1` |
| [fabricatorDropsMemoryWhenAllDefeated](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L183) | 維持 | `f.alive() == 0` ／ `memories(helper, at) == 1` |
| [fabricatorSometimesDropsNoMemory](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L201) | 維持 | `AndroidFabricatorBlockEntity.MEMORY_CHANCE == 0.5F` ／ `memories(helper, at) == 0` |
| [replacedStationRelinksOldGuard](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L217) | 維持 | `old.orphan()` ／ `old.mode() == RuinAndroid.MODE_FOLLOW && s.manages(old.getUUID())` |
| [productionUpgradePrintsTwo](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFabricationGameTests.java#L238) | 維持 | `list.size() == 2` ／ `s.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 1` |

### AndroidFieldWorkGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidMinesWithProcedure](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L36) | 維持 | `console.start(player, cobble, 2, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null` ／ `console.orders().isEmpty()` |
| [androidHarvestsAndReplants](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L69) | 維持 | `error == null` ／ 失敗時のメッセージ「植え直していない」 |
| [androidHarvestsAmethyst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L93) | 維持 | `error == null` ／ `helper.getBlockState(new BlockPos(1, 1, 6)).is(net.minecraft.world.level.block.Blocks.BUDDING_AMETHYST)` |
| [androidFellsTree](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L114) | 維持 | `console.start(player, new ItemStack(net.minecraft.world.item.Items.OAK_LOG), 3, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null` ／ `!(helper.getBlockState(new BlockPos(1, 3, 6)).is(net.minecraft.world.level.block.Blocks.OAK_LOG))` |
| [androidShearsSheep](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L142) | 維持 | `error == null` ／ `sheep.isSheared()` |
| [androidTillsSowsAndFertilizes](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L168) | 維持 | `console.start(player, new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null` ／ `helper.getBlockState(new BlockPos(x, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT)` |
| [androidFishesUntilCaught](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L203) | 維持 | `console.start(player, new ItemStack(net.minecraft.world.item.Items.COD), 1, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null` ／ `delivered(helper, net.minecraft.world.item.Items.COD) >= 1` |
| [miningNeverDropsWhenFull](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L232) | 維持 | `error == null` ／ `delivered(helper, net.minecraft.world.item.Items.COBBLESTONE) == 2` |
| [miningCapacitySplitsOversizedLoot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidFieldWorkGameTests.java#L267) | 維持 | `a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 64)))` ／ `a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 128)))` |

### AndroidGuardGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [guardIgnoresPlayersAndReportsHealth](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L43) | 維持 | `a.getHealth() == before` ／ `signal == want` |
| [guardAttacksSpareBossesAndNeutrals](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L73) | 維持 | `!(RuinAndroid.canHit(true, guard, e))` ／ `!(RuinAndroid.canHit(false, ruin, SinguloEntities.WHIP_ANDROID.get().create(level)))` |
| [orphanGuardLaserSparesVillagers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L95) | 維持 | `villager.getHealth() == villager.getMaxHealth()` ／ `zombie.getHealth() < zombie.getMaxHealth()` |
| [guardsAttackPlayersOffThePermit](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L129) | 維持 | `!(a.intruder(stranger))` ／ `a.getHealth() < before` |
| [permitAndFollowSettings](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L173) | 維持 | `s.mayOperate(owner) && s.mayOperate(friend)` ／ `a.getTarget() == zombie` |
| [removedMemberLosesAndroidScreen](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L219) | 維持 | `friendMenu.stillValid(friend)` ／ `a.hasCustomName()` |
| [androidScreenSwitchesEscort](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L255) | 維持 | `!(s.escort())` ／ `s.escort() && a.escort()` |
| [patrolWalksRoute](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L282) | 維持 | `androids(helper).stream().allMatch((a)->a.mode() == RuinAndroid.MODE_PATROL)` ／ `visited[0] && visited[1]` |
| [patrolFollowsRouteRules](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L313) | 維持 | `!(trespassed[0])` ／ `reached[0]` |
| [idleGuardSitsOnStairs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L357) | 維持 | `!onBench[0]` ／ `sat[0]` |
| [idleGuardTidiesIntoChest](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L387) | 維持 | `!be.isEmpty() && be.getItem(0).is(Items.APPLE)` |
| [interceptGuardsWaitOnStation](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L419) | 維持 | `!(lived[0])` ／ `placed[0]` |
| [areaCardRecordsTwoCorners](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L454) | 維持 | `io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card) == null` ／ `card.getMaxStackSize() == 1` |
| [patrolRaisesAlarm](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L468) | 維持 | `alarmed[0]` ／ `log.stream().anyMatch((e)->e.kind() == io.github.genichimaruo.singulo.android.AndroidPatrol.KIND_KILL)` |
| [idleGuardTopsUpCharge](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L506) | 維持 | `drained[0] && docked[0]` ／ `a.charge() == a.maxCharge()` |
| [workingAndroidFightsBack](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L536) | 維持 | `a.tickCount >= 5 && a.active()` ／ `delivered(helper, net.minecraft.world.item.Items.STICK) == 8` |
| [attackEffectsWidenTheRenderBox](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidGuardGameTests.java#L575) | 維持 | `!(a.getBoundingBoxForCulling().contains(far))` ／ `a.getBoundingBoxForCulling().contains(far)` |

### AndroidProcessingGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [processingFacesFollowMachineFacing](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L40) | 維持 | `r.inputFace(state) == expect[k] && r.outputFace(state) == expect[k] && r.fuelFace(state) == expect[k]` ／ `up.inputFace(state) == net.minecraft.core.Direction.NORTH && up.outputAuto()` |
| [androidSmeltsInFurnace](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L73) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [androidTakesSpentCatalystsOut](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L110) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [androidUsesShortLivedCatalystFirst](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L153) | 維持 | `error == null` ／ `freshLeft && !wornLeft` |
| [androidFillsFuel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L205) | 維持 | `error == null` ／ `coal == 0` |
| [androidOrdersMissingFuel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L244) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [wrongInputFaceIsRefused](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L278) | 維持 | 失敗時のメッセージ「入れる面の間違いを断らない: 」 |
| [androidWorksWhileFurnaceSmelts](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L314) | 維持 | `error == null` ／ `!(a.isWorking())` |
| [androidFetchesFuel](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L360) | 維持 | `error == null` ／ `delivered(helper, net.minecraft.world.item.Items.IRON_INGOT) == 2` |
| [processingStopsWhenChargeRunsOut](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L391) | 維持 | `furnace.getItem(0).getCount() == 1` ／ `raw == 2` |
| [workOutputSurvivesFullCargo](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidProcessingGameTests.java#L437) | 維持 | `a.inventory().getItem(RuinAndroid.CARRY_START).is(net.minecraft.world.item.Items.EMERALD)` ／ `a.saveWorkState().getLong("progress") == 1` |

### AndroidWorkOrderGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [supplyPortTakePriority](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L73) | 維持 | `port.priority(new ItemStack(planks), true) == 9 && port.priority(new ItemStack(planks), false) == 0` ／ `countIn(helper, CHEST2, planks) == 2 && countIn(helper, CHEST, planks) == 4` |
| [supplyPortPriorityBeatsShortLife](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L106) | 維持 | `error == null` ／ `wornLeft` |
| [supplyPortReturnPriority](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L157) | 維持 | `error == null` ／ `countIn(helper, CHEST2, stick) == 2 && countIn(helper, CHEST, stick) == 0` |
| [workPlanNeedsMaterials](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L180) | 維持 | `!(short_.ok())` ／ `ok.ok() && ok.steps.size() == 2` |
| [workOrderFreshIgnoresFinishedStock](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L192) | 維持 | `fromStock.ok() && fromStock.steps.isEmpty()` ／ `fresh.ok() && fresh.steps.size() == 2` |
| [workConsoleRecruitsOnlyNeeded](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L206) | 維持 | `candidates.containsAll(crew)` ／ `auto.workers.size() == 1` |
| [workConsoleAutoKeepsCapableWorker](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L239) | 維持 | `error == null` ／ `order.workers.size() == 1` |
| [workCrewCoversSeparateStepsButCannotSplitOneStep](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L284) | 維持 | 失敗時のメッセージ「Preview lost the division of work」 ／ `console.start(player, target, 1, List.of(feller.getUUID()), false, pos, true) == null` |
| [stockOnlyDeliveryRecruitsWorkerWithAnEmptySlot](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L331) | 維持 | `full.freeCarry() == 0 && view.getInt("steps") == 0 && view.getList("requirements", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getInt("slots") == 1` ／ 失敗時のメッセージ「The only capable courier was not chosen」 |
| [standingOrderKeepsStock](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L358) | 維持 | `error == null` ／ `!(a.isWorking())` |
| [standingOrderOnPulse](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L384) | 維持 | `console.orders().isEmpty()` ／ `delivered(helper, net.minecraft.world.item.Items.STICK) == 4` |
| [partialDeliveryKeepsSurplus](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L404) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [fluidPlanUsesMillibuckets](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L449) | 維持 | `plan.ok()` ／ `made.getLong("count") == 2000 && made.getLong("surplus") == 500` |
| [stallShowsStationOutOfPower](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L470) | 維持 | `seen[0]` ／ `a.charge() > 0 && a.stall() == RuinAndroid.STALL_NONE` |
| [planCountsByproductsExactly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L508) | 維持 | `k > 0 && peak.applyAsLong(k) <= slots` ／ `peak.applyAsLong(k + 1) > slots` |
| [workLinksEnforcePermissionChanges](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkOrderGameTests.java#L533) | 維持 | `rackMenu.stillValid(friend) && portMenu.stillValid(friend)` ／ `rack.mayOperate(stranger) && rack.console() == null` |

### AndroidWorkRecoveryGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [androidResumesCraftAfterReload](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkRecoveryGameTests.java#L34) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [transferredWorkKeepsPersonalSlotsAndFluids](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkRecoveryGameTests.java#L58) | 維持 | `personalExcluded && cargoIncluded` ／ `b.tankAmount(water) == 1000` |
| [invalidWorkCursorReleasesSavedJob](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkRecoveryGameTests.java#L87) | 維持 | `!(android.saveWorkState().contains("job"))` ／ `android.saveWorkState().contains("job")` |
| [workTankSnapshotReplacesSavedTanks](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkRecoveryGameTests.java#L113) | 維持 | `android.tankAmount(water) == 1000 && android.tankAmount(lava) == 500 && android.chemAmount("mekanism:oxygen") == 725` ／ `android.tankAmount(water) == 1000 && android.tankAmount(lava) == 0 && android.chemAmount("mekanism:oxygen") == 0` |
| [processingRemembersPartialInputs](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkRecoveryGameTests.java#L144) | 維持 | `!((Boolean)insert.invoke(goal, toHandler, noFluid, recipe))` ／ `a.charge() == initialCharge - 10` |

### AndroidWorkshopGameTests

| テスト | 判断 | 観測する条件 |
| --- | --- | --- |
| [fiftyFencesNeverDrop](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L46) | 維持 | `error == null` ／ `delivered(helper, Items.OAK_FENCE) >= 50` |
| [gunnerUsesBuiltInPackForCrafting](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L65) | 維持 | `error == null` ／ `delivered(helper, net.minecraft.world.item.Items.OAK_PLANKS) >= 640` |
| [variantRecipesFetchInOneTrip](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L97) | 維持 | `error == null` ／ `trips[0] <= 1` |
| [workbenchBufferCatchesOverflow](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L155) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [upperWorkbenchTiers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L203) | 維持 | `io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity.tier(b) == i + 2` ／ `delivered(helper, net.minecraft.world.item.Items.STICK) >= 8` |
| [workbenchBufferIsKept](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L240) | 維持 | `copy.buffer().getStackInSlot(0).getCount() == 10` ／ 失敗時のメッセージ「壊しても預かり箱の物が落ちない」 |
| [craftingPausesToRecharge](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L268) | 維持 | `error == null` ／ `console.orders().isEmpty()` |
| [androidCraftsAndDelivers](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L317) | 維持 | `error == null` ／ `!(chest.getItem(i).is(net.minecraft.world.item.Items.OAK_PLANKS))` |
| [androidCraftsWithVariants](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L351) | 維持 | `error == null` ／ `chest.getItem(1).isEmpty()` |
| [fourThousandPlanksCraftAndDeliverExactly](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L369) | 維持 | `error == null` ／ `level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(helper.absolutePos(TABLE)).inflate(8)).isEmpty()` |
| [workbenchCraftIsAtomicWhenStorageFills](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L411) | 維持 | `!((Boolean)craft.invoke(goal, helper.getLevel(), console, job, helper.absolutePos(TABLE), recipe))` ／ `helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(helper.absolutePos(TABLE)).inflate(8)).isEmpty()` |
| [workbenchReservesSpaceForEveryReturnedBottle](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L450) | 維持 | `!((Boolean)craft.invoke(goal, helper.getLevel(), console, job, helper.absolutePos(TABLE), recipe))` ／ 失敗時のメッセージ「Products or returned bottles were lost」 |
| [partialWorkbenchBatchIsCountedOnlyOnce](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L490) | 維持 | `error == null` ／ `order.steps.getFirst().done == 5 && order.steps.getFirst().inProgress == 0 && order.steps.getFirst().remaining() == order.steps.getFirst().total - 5` |
| [workbenchBufferExpandsBatchWithoutExpandingCarry](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L507) | 維持 | `error == null` ／ `job.fetch().size() == 1 && job.fetch().getFirst().count == 320` |
| [androidCraftsFromDroneArrivalsWithoutStealingCargo](../../src/gameTest/java/io/github/genichimaruo/singulo/test/android/AndroidWorkshopGameTests.java#L524) | 維持 | `error == null` ／ `port.items().getStackInSlot(io.github.genichimaruo.singulo.drone.DronePortBlockEntity.SLOT_CARGO).getCount() == 64` |
