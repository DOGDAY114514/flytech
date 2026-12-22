"""Verify all FlyTech machine states, item models, faces and mipmap sizes in a built JAR."""
import json
import struct
import sys
from pathlib import Path
from zipfile import ZipFile

root = Path(__file__).resolve().parents[2]
props = dict(line.split("=", 1) for line in (root / "gradle.properties").read_text().splitlines() if "=" in line)
version = f"{props['minecraft_version']}-{props['mod_version']}"
jar = Path(sys.argv[1]) if len(sys.argv)>1 else root/"build/libs"/f"flytech-{version}.jar"
base = "assets/flytech/"

with ZipFile(jar) as z:
    assert z.testzip() is None
    names = set(z.namelist())
    assert not any(n.startswith("assets/ae2/") or "ArtCheck" in n for n in names)
    def resource(kind, identifier, ext=".json"):
        assert identifier.startswith("flytech:"), identifier
        name = base + kind + "/" + identifier.split(":")[1] + ext
        assert name in names, name
        return name
    states = sorted(n for n in names if n.startswith(base+"blockstates/") and n.endswith(".json"))
    assert len(states) == 78
    models = set()
    for state in states:
        variants = json.loads(z.read(state))["variants"]
        for variant in variants.values():
            models.add(resource("models", variant["model"]))
        if Path(state).stem != "energy_floor":
            models.add(resource("models", "flytech:item/"+Path(state).stem))
    for name in sorted(models):
        model = json.loads(z.read(name))
        if model["parent"].startswith("flytech:"):
            assert resource("models", model["parent"]) in models
        for texture in model.get("textures",{}).values():
            resource("textures", texture, ".png")
        for box in model.get("elements",[]):
            assert all(-16 <= a < b <= 32 for a,b in zip(box["from"],box["to"])), name
            for face in box["faces"].values():
                assert face["texture"][1:] in model["textures"], name
                assert all(0 <= uv <= 16 for uv in face["uv"]), name
    textures = [n for n in names if n.startswith(base+"textures/block/") and n.endswith(".png")]
    for texture in textures:
        width,height = struct.unpack(">II", z.read(texture)[16:24])
        assert width%16 == height%16 == 0, (texture,width,height)
    print(f"PASS - {len(states)} blocks, {len(models)} models, {len(textures)} block textures")
