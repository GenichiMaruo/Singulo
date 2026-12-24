"""Singulo RC1 の電力収支。標準設定・生成済みレシピを読み、FE と tick で計算する。"""

from dataclasses import dataclass
import json
import math
from pathlib import Path
import re

from config_spec import SERVER

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/io/github/genichimaruo/singulo"
DATA = ROOT / "src/generated/resources/data/singulo"
DEFAULT = {key: value for _, key, value, *_ in SERVER}
TPS = 20
MFE = 10**6
GFE = 10**9


def constants(path):
    source = (JAVA / path).read_text(encoding="utf-8")
    return {name: float(value.replace("_", "")) for name, value in
            re.findall(r"\b([A-Z][A-Z_]+)\s*=\s*([0-9][0-9_.]*)L?\s*[,;]", source)}


def read(path):
    return json.loads((DATA / path).read_text(encoding="utf-8"))


REACTOR = constants("reactor/PenroseReactorBlockEntity.java")
FORGE = constants("forge/JetForgeBlockEntity.java")
GENESIS = constants("genesis/GenesisCoreBlockEntity.java")
SMES = constants("machine/SmesCellBlockEntity.java")
PELLET = read("recipes/compressor/mass_pellet.json")
CRYSTAL = read("recipes/time_crystal_incubator/time_crystal_catalyst.json")
INGOT = read("recipes/accretion_jet_forge/collapsar_ingot.json")
SYNTHESIS = read("mass_synthesis/default.json")["entries"]
MAX_OUTPUT = int(DEFAULT["penroseMaxOutput"])
BATCH = int(DEFAULT["parallelBatchLimit"])
# 質量1の石を毎tick最大8個吸収。最後の吸収と加工開始は同じtick。
PRESS_TICKS = (math.ceil(PELLET["mass"]["amount"] / 8) - 1
               + max(1, math.floor(PELLET["time"] / float(DEFAULT["compressorSpeedMultiplier"]) + .5)))


@dataclass(frozen=True)
class Genesis:
    seed: int
    limit: int
    upkeep: int
    base: int

    def birth_energy(self):
        return self.seed + self.upkeep * int(GENESIS["STABILIZE_TICKS"])

    def synthesis_ticks(self, key):
        entry = next(e for e in SYNTHESIS if key in (e.get("tag"), e.get("item")))
        cost = self.base * entry["mass"] * 10**entry["tier"]
        return max(1, math.ceil(cost / self.limit))


OLD = Genesis(1_500 * GFE, GFE, 100 * MFE, GFE)  # 0.30.0
RC = Genesis(*(int(DEFAULT["genesis" + key]) for key in ("SeedEnergy", "MaxInput", "Upkeep", "BaseCost")))


def at_constant_power(work_ticks, rated, supplied):
    """速度が供給率の1.5乗となる工程の所要tickと総FE。蓄電・加速・中断なし。"""
    if supplied <= 0 or rated <= 0 or work_ticks <= 0:
        raise ValueError("進行中の工程には正の時間・定格・供給量が必要です")
    paid = min(rated, supplied)
    # t = W × (R/P)^(3/2), E = P × t。各々の平方から求めて丸め誤差を避ける。
    # 正の整数 N, D について ceil(sqrt(N/D)) = 1 + floor(sqrt((N-1)//D))。
    n = work_ticks ** 2 * rated ** 3
    return 1 + math.isqrt((n - 1) // paid ** 3), 1 + math.isqrt((n - 1) // paid)


def crystal_at(supplied):
    """加工機は供給率に比例して進む。時間結晶1回の所要tickと総FE。"""
    work = CRYSTAL["time"] * CRYSTAL["energy"]
    if supplied <= 0:
        raise ValueError("進行中の工程には正の供給量が必要です")
    return -(-work // min(CRYSTAL["energy"], supplied)), work


def pellet_fe(spin):
    """PenroseReactorBlockEntity.efficiency と正の Math.round。"""
    a = min(1.0, max(0.0, spin))
    z1 = 1 + math.cbrt(1 - a*a) * (math.cbrt(1 + a) + math.cbrt(1 - a))
    z2 = math.sqrt(3*a*a + z1*z1)
    orbit = 3 + z2 - math.sqrt((3 - z1) * (3 + z1 + 2*z2))
    eta = 1 - math.sqrt(1 - 2 / (3 * orbit))
    return math.floor(int(DEFAULT["penroseEnergyPerPellet"]) * eta
                      * float(DEFAULT["generatorOutputMultiplier"]) + 0.5)


def intake(mass):
    return mass / 1000 * float(DEFAULT["eddingtonPelletsPerSecondPer1000Mass"]) / TPS


def sustained(mass, spin, presses=math.inf):
    return min(MAX_OUTPUT, pellet_fe(spin) * min(intake(mass), presses / PRESS_TICKS))


def first_harvest_pellet():
    """初回点火後、回収運転のまま。追加質量なし、燃料あり、蓄電は空で自動投入。"""
    mass = REACTOR["START_MASS"]
    ceiling = REACTOR["HARVEST_CEILING"]
    growth = REACTOR["PELLET_MASS"] * REACTOR["GROWTH_FRACTION"]
    carry = 0.0
    for tick in range(1, 3600 * TPS + 1):
        if mass + growth <= ceiling:
            carry += intake(mass)
            if carry >= 1:
                return tick
        mass -= REACTOR["EVAPORATION_PER_SECOND"] / (mass / 1000)**2 / TPS
        if mass > ceiling:
            mass = max(ceiling, mass - REACTOR["SHED_PER_SECOND"] / TPS)
        if mass < REACTOR["BURST_MASS"]:
            break
    raise ValueError("No pellet intake within the first hour of harvest mode")


def run(presses, demand, ticks=1200):
    """最大質量・最大スピン、蓄電と燃料は空。圧縮機は定常運転で搬入時刻を均等にずらす。"""
    mass = REACTOR["MAX_MASS"]
    capacity = int(REACTOR["BUFFER_CAPACITY"])
    energy = pellet_fe(1)
    carry = 0.0
    stock = buffer = sent = burned = short = 0
    for t in range(1, ticks + 1):
        arrivals = t * presses // PRESS_TICKS - (t - 1) * presses // PRESS_TICKS
        stock = min(64, stock + arrivals)
        maximum = intake(mass)
        wanted = (capacity - buffer) / energy
        carry += max(REACTOR["MIN_INJECTION"] * maximum, min(maximum, wanted))
        whole = int(carry)
        taken = min(stock, whole)
        carry = 0 if taken < whole else carry - whole
        stock -= taken
        burned += taken
        buffer = min(capacity, buffer + energy * taken)
        mass = min(REACTOR["MAX_MASS"], mass + taken * REACTOR["PELLET_MASS"] * REACTOR["GROWTH_FRACTION"])
        mass -= REACTOR["EVAPORATION_PER_SECOND"] / (mass / 1000)**2 / TPS
        delivered = min(buffer, demand, MAX_OUTPUT)
        sent += delivered
        buffer -= delivered
        short += delivered < demand
    return burned, sent, short


def forge(batch):
    """点火済みの鍛造炉。所要tick・照射時FE/t・全工程FEを返す。"""
    ticks = INGOT["time"] + sum(int(FORGE[p + "_TICKS"]) for p in ("PRIME", "IGNITE", "FOCUS", "FINISH", "COOL"))
    power = INGOT["energy"] * batch
    energy = (power // 4 * int(FORGE["IGNITE_TICKS"]) + power // 2 * int(FORGE["FOCUS_TICKS"])
              + power * INGOT["time"])
    return ticks, power, energy


def main():
    print("時間結晶の定常運転　消費 FE/t / 所要 tick / 総 FE")
    for supplied in (30_000, 27_000, 24_000, 23_999, 15_000):
        ticks, total = crystal_at(supplied)
        print(f"{supplied:,} / {ticks:,} / {total:,}")
    for supplied in (int(DEFAULT["topologicalCableRate"]), RC.upkeep - 1, RC.upkeep):
        ticks, total = at_constant_power(int(GENESIS["STABILIZE_TICKS"]), RC.upkeep, supplied)
        print(f"安定化（中断なし）{supplied:,} FE/t、{ticks:,} tick、{total:,} FE")
    window = int(DEFAULT["ignitionWindowSeconds"]) * TPS
    ignition = int(DEFAULT["ignitionEnergy"])
    print(f"P炉点火 {ignition/window/MFE:g} MFE/t、SMESモジュール容量下限 {math.ceil(ignition/SMES['MODULE_CAPACITY'])}基、"
          f"鍛造炉点火 {int(DEFAULT['jetForgeIgnitionEnergy'])/window/MFE:g} MFE/t")
    print(f"初回の回収運転で最初のペレットを使うまで {first_harvest_pellet()/TPS:g} 秒")
    print("発電運転の質量 / スピン / 上限個毎秒 / 送電上限 MFE/t")
    for mass, spin in [(REACTOR["START_MASS"], 0), (2000, .9), (REACTOR["MAX_MASS"], .99),
                       (REACTOR["MAX_MASS"], 1)]:
        print(f"{mass:g} / {spin:g} / {intake(mass)*TPS:g} / {sustained(mass, spin)/MFE:.3f}")
    maximum = intake(REACTOR["MAX_MASS"])
    reserve = BATCH * next(i["count"] for i in INGOT["ingredients"] if i["ingredient"]["item"] == "singulo:mass_pellet")
    print(f"圧縮機 {PRESS_TICKS} tick/個、最大投入に {math.ceil(maximum*PRESS_TICKS)}台、"
          f"鍛造用{reserve}個も補うと {math.ceil((maximum+reserve/forge(BATCH)[0])*PRESS_TICKS)}台")
    recovered = pellet_fe(1) / REACTOR["PELLET_MASS"]
    print(f"1個 {pellet_fe(1):,} FE、最大回収 {recovered/MFE:.3f} MFE/質量、生成した石の回収率 {recovered/RC.base:.2%}")
    print("60秒、創世炉全力＋単発照射。圧縮機 / 消費個数 / 平均 MFE/t / 不足tick")
    for presses in (1, 4, 8, 9, 11):
        burned, sent, short = run(presses, RC.limit + INGOT["energy"])
        print(f"{presses} / {burned} / {sent/1200/MFE:.3f} / {short}")
    for name, cfg in (("0.30.0", OLD), ("RC1", RC)):
        print(f"{name} 種火 {math.ceil(cfg.seed/cfg.limit)} tick、誕生まで {cfg.birth_energy()/GFE:g} GFE、"
              f"ペレット換算 {math.ceil(cfg.birth_energy()/pellet_fe(1))}個、安定化の満充電 {4*cfg.limit//cfg.upkeep} tick")
        print("生成tick", {key: cfg.synthesis_ticks(key) for key in ("forge:stone", "minecraft:diamond", "minecraft:nether_star")})
        for batch in (0, 1, BATCH):
            ticks, peak, energy = forge(batch)
            label = f"鍛造{batch}並列 {energy/GFE:g} GFE/{ticks} tick" if batch else "鍛造なし"
            print(f"  {label}、余力 MFE/t "
                  f"種火・生成＋照射 {(MAX_OUTPUT-cfg.limit-peak)/MFE:+g}、"
                  f"種火・生成＋工程平均 {(MAX_OUTPUT-cfg.limit-energy/ticks)/MFE:+.3f}、"
                  f"安定化＋照射 {(MAX_OUTPUT-cfg.upkeep-peak)/MFE:+g}")


if __name__ == "__main__":
    main()
