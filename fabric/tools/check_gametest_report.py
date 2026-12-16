"""Fail if a test run exits without actually exercising all required cases."""
import sys
import xml.etree.ElementTree as ET

report = ET.parse(sys.argv[1])
results = list(report.iter("testcase"))
expected = {
    "tieronesealcheckskeyandfillsoriginallootonce",
    "overclockfinishesfasterwithoutfreepower",
    "magnetickeyneedsexactboardandpower",
    "archivespendsandrepairsobservationlog",
    "archivedecodesmemoryandlearnsrecord",
    "observationcacherefillswithoriginalloot",
    "meteormaterialsfollownaturalgrowthandoreloot",
    "meteorcompassclearsminedtargetandcrafts",
    "ruinrecipeskeepblueprintandoriginaloutput",
    "ruinpalettekeepsshapeslightingandgrading",
    "archivecraftsbutrequiresrestorableunit",
    "archiveresumesexactrestorationafterrestart",
    "generatesandpreservescharge",
    "onesourceisnotenough",
    "completecraftingchainisregistered",
    "originalceramicandsteelrecipecraftwithtags",
    "thermoelectricchargessmes",
    "smessidesandbudgetaretransactional",
    "smeschargesitemandkeepssidedslots",
    "smesfeedsitsfrontneighbor",
    "smessharesoutputbetweenneighboranditem",
    "smesmenuclosesoutofreachorafterreplacement",
    "smesworldrestartpreserveschargeanditem",
    "menudatapreservessignedvaluesandexactrate",
    "generationthroughcablesandcellreachesconsumer",
    "routecapacityandlossrollbackwithoutertransaction",
    "branchedpathssharebottleneckandkeepnearestreceiverfirst",
    "nearestsupplierwinsandcanberolledback",
    "losslesshorizonbuspreserveslargeamountsandcompressesruns",
    "attachingandremovingframekeepswireandflow",
    "framedcableroutesacrosschunkboundaryafterrestart",
    "kilnusesoriginalrecipesandrejectsunportedrequirements",
    "kilnwaitswithoutlosinginputsandusesexactpower",
    "kilnacceptscablepowerandprovidesheatonlywhileactive",
    "kilnautomationandmenuprotectoutput",
    "kilnresumesinsavedworld",
    "electrolyzerfeedsoxygensteelthroughpipe",
    "electrolysisfeedsfuelcellandcable",
    "fuelcellpreservesfractionandstandbyacrossrestart",
    "canistercarriesbothgaseswithoutpipes",
    "canisterretainsexactcontentsondiskandovernetwork",
    "electrolyzerblocksatomicallyandresumesgasproductionafterrestart",
    "compressorloadsonlyoriginalstageonerecipes",
    "compressormassmodeconsumesonlyrecognizedmassandpaysexactcost",
    "compressormassmoderesumesmixedinputsafterrestart",
    "compressordoesnotconsumeuntilitcanfinish",
    "generatorandcompressorunlockzinc",
    "kilnfiresoriginalphosphorrecipe",
    "compressormenualignssingleinputandprotectsoutput",
    "compressorresumesinsavedworld",
    "peltierkeepsoriginalrecipeandrejectsotherfluids",
    "peltiertankrollsbackrejectslavaandacceptsbuckets",
    "cablepoweredpeltierfreezesonebucket",
    "peltiermenuandrestartpreserveexactwater",
    "pipecraftswithoriginaltagsandkeepsitsframe",
    "mixedpipetierssharecyclebudgetandrollback",
    "pipebreakandreplacementinvalidateoldroutes",
    "framedpiperoutesacrosschunkboundaryafterrestart",
    "pumpmenuvalidatesvalverequestsandreadsdelivery",
    "pumpcraftswithoriginaltagsandexacttariff",
    "pumpconfigurationkeepsexactfractionalandextremeprices",
    "pumpchargesworldconfiguredrateandrestoresprepaidcredit",
    "worldsourcerequireswholebucketandrollsback",
    "pumpsdonotextractonesourcetwice",
    "pipepumpusesexacttankdropletsanddoesnotreturnthem",
    "pumpcannotstarveordinarycableloads",
    "pulloutletchargesatomicallyandsharespushtariff",
    "pullworldsourcerequirespaymentandwholebucket",
    "waterloggedblockretainsshapeandisnotdrainedtwice",
    "pullwaterloggedsourcedoesnotconsumetheblock",
    "pullrejectssupplierthatpayslessthanquote",
    "smestickspowerthroughcablesandpump",
    "smescablepumpfeedscoolerandpersistsafterrestart",
    "towerturnspowerandnitrogenintocoils",
    "kilnkeepsoriginalstagetwometeorandbismuthcosts",
    "reactorkeepsdualoutputsandfluidatomicacrosssave",
}
passed = {
    case.attrib.get("name", "").lower().split(".")[-1]
    for case in results
    if not any(case.find(tag) is not None for tag in ("failure", "error", "skipped"))
}
if missing := expected - passed:
    raise SystemExit(f"Missing or failed Fabric GameTests: {', '.join(sorted(missing))}")
if any(case.find(tag) is not None for case in results for tag in ("failure", "error")):
    raise SystemExit("The Fabric GameTest report contains a failure")
print(f"All {len(expected)} required Fabric GameTests passed.")
