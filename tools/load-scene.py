"""Print an isolated flat-world smoke-test catalog to stdout. Never install on a live server."""
import json
import math

def scene(count=64):
    points = {}
    for i in range(count):
        theta = 2 * math.pi * i / count
        points[f"spawn{i}"] = dict(mob="probe", world="world", x=0.5+16*math.sin(theta),
                                  y=-60, z=0.5+16*math.cos(theta), limit=1,
                                  respawnTicks=72000, activationRange=32)
    return dict(mobs=dict(probe=dict(entity="HUSK", damage=0, sight=24, leash=40)), spawns=points)

if __name__ == "__main__":
    print(json.dumps(scene(), indent=2))
