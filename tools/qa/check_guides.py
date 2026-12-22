"""Check the built JAR's guide resources without starting Minecraft."""
import json
from pathlib import Path
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parents[2]
props = dict(row.split("=", 1) for row in (root / "gradle.properties").read_text().splitlines() if "=" in row)
version = f"{props['minecraft_version']}-{props['mod_version']}"
jar = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "build/libs" / f"flytech-{version}.jar"
with ZipFile(jar) as z:
    names = set(z.namelist())
    for cls in ("GuideScreen", "GuideDiagram", "GuideStage", "GuideScene", "GuideReferenceScreen", "UsageTooltip"):
        assert f"com/flytech/client/{cls}.class" in names, cls
    items = {Path(n).stem for n in names if n.startswith("assets/flytech/models/item/") and n.endswith(".json")}
    assert items
    shared = {"guide", "hold", "back", "use", "warning", "tip", "eject", "details", "rotate", "reset", "pause", "play", "replay", "mark.source", "mark.copy", "mark.import", "mark.container", "mark.above", "mark.into", "mark.stop"}
    expected = {"guide.flytech." + k for k in shared} | {"key.flytech.guide"}
    for item in items:
        prefix = "flight_card" if item.startswith("flight_card_") else item
        for suffix in ("purpose", "use", "tip", "step1", "step2", "step3", "play1", "play2", "play3"):
            expected.add(f"guide.flytech.{prefix}.{suffix}")
    for locale in ("zh_cn", "en_us"):
        lang = json.loads(z.read(f"assets/flytech/lang/{locale}.json"))
        for key in sorted(expected):
            value = lang.get(key, "").strip()
            assert value, (locale, key)
            args = int(key in ("guide.flytech.hold", "guide.flytech.flight_card.purpose", "guide.flytech.flight_card.use"))
            assert value.count("%s") == args, (locale, key)
        print(f"{locale} PASS - {len(items)} items, {len(expected)} guide strings")
