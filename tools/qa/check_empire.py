"""Validate the dedicated EmpireCheck client log, including async main-thread failures."""
from pathlib import Path
import sys


def check(log, require_create=False):
    lines = Path(log).read_text(encoding="utf-8", errors="replace").splitlines()
    errors = [s for s in lines if "[industry2] error" in s or "AssertionError" in s or "BUILD FAILED" in s]
    if errors:
        raise ValueError("\n".join(errors[:10]))
    passes = [s.split("[industry2] PASS ", 1)[1] for s in lines if "[industry2] PASS " in s]
    required = ["Building Gadgets depth indexing", "Litematica cross-word palette", "RTS writer round trip",
                "sow selected Mystical Agriculture seeds from ME", "automatic sowing resumes after clearing filter",
                "order completion ", "clearing last export filter stops transfer", "clear corner filter resumes import",
                "large survey includes local stock and pagination", "preview consumes nothing", "mirror stair direction",
                "furnace publishes stone pattern", "smoker publishes food pattern", "AE order limited to three missing blocks",
                "ME construction completion", "obstruction preserved and reported"]
    required.extend(["anchors", "matrix frame", "matrix CPU", "generator to Applied Flux ", "consume stored FE",
                     "missing anchor shutdown", "anchor shutdown quantum_matrix", "quantum_matrix resumes after repair",
                     "formed dimension_core", "dimension_core grids online", "dimension_core isolates other fleets",
                     "anchor shutdown dimension_core", "dimension_core resumes Nether to ME without duplication"])
    for kind in ("void_rift", "space_elevator", "artificial_sun", "dyson_sphere"):
        checks = ["blocked assembly preserves site", "formed", "anchor shutdown"]
        if kind in ("void_rift", "space_elevator"):
            checks.extend(["offline batch", "ME idle without anchors", "AE only power and ME return"])
        else:
            checks.append("FE delivery")
        required.extend(f"{name} {kind}" for name in checks)
    required.extend(["2.1 anchor migration", "blocked expansion keeps old frame online", "short stock takes nothing", "survival frame repair exact payment"])
    for kind in ("quantum_matrix", "fusion_reactor", "void_rift", "space_elevator", "artificial_sun", "dimension_core", "dyson_sphere", "quantum_copier", "universal_factory", "black_hole", "infinite_core", "star_dock", "terraformer", "star_gate"):
        required.extend(f"{name} {kind}" for name in ("new full frame", "assembled full frame", "outer frame loss", "repair full frame", "drop keeps large frame"))
    required.extend(["sphere ME connection before assembly", "repair left one frame in bag", "survival ME full sphere mixed payment", "full sphere generates FE"])
    required.extend(["1024 visible matrix CPUs", "replication consumes", "matrix drop genesis_starglass", "End satellite", "matter exchange", "stellar reserve round trip", "fusion overclock"])
    required.extend(["black hole drains only surplus", "redeemed singularity", "gate preserves cargo", "terraformer excavates", "parallel AE ore orders", "universal factory publishes", "cross-dimension AE grid merge", "cross-dimension AE grid split", "Dyson interdimensional", "farm advertises harvested wheat", "shipyard drone places", "RTS two ships", "onboard artificial sun", "orbital cannon payment", "storage remounts"])
    required.extend(["empty generator leaves ME energy untouched", "gate cancels safely", "paused dock accepts drone recall",
                     "oversized drone blueprint retains previous plan", "old drone mission launched", "drone replacement mission active",
                     "replaced drone blueprint cancels in-flight placement", "escort cancelled while dock paused",
                     "invalid stellar reserve ignored", "unformed extractor rejects mining dispatch", "satellite rejects ordinary mining dispatch"])
    required.extend(["matrix CPU slot retained", "matrix and carrier CPUs coexist", "matrix CPUs after carrier detach", "invalid stock item ID rejected"])
    if require_create:
        required.extend(["Create writer round trip", "Create shaft orientation and coordinates", "rotate Create shaft position and axis"])
    missing = [name for name in required if not any(msg.startswith(name) for msg in passes)]
    if missing or len(passes) < (141 if require_create else 136) or not any("BUILD SUCCESSFUL" in s for s in lines):
        raise ValueError(f"Incomplete client run. Passed {len(passes)}, missing {missing}")
    return passes


if __name__ == "__main__":
    results = check(sys.argv[1], "--create" in sys.argv[2:])
    print(f"PASS - {len(results)} integration checks")
