"""Transfer RC2's model layer metadata to the Fabric renderer at resource staging time."""
import json
from pathlib import Path

MODELS = Path("assets/singulo/models")
STATES = Path("assets/singulo/blockstates")


def convert(name: Path, data: bytes) -> bytes:
    if not name.is_relative_to(MODELS) or b"neoforge" not in data:
        return data
    model = json.loads(data)
    loader = model.pop("loader", None)
    if loader == "neoforge:composite":
        children = model.pop("children")
        # The capsule's children share texture names, origin, and transforms. Keep the item's
        # explicit solid-then-glass ordering. Block quads are separated again during baking.
        model["elements"] = []
        for key in model.pop("item_render_order"):
            child = children[key]
            for texture, sprite in child["textures"].items():
                if model["textures"].setdefault(texture, sprite) != sprite:
                    raise ValueError(f"Conflicting texture {texture} in {name}")
            model["elements"].extend(child["elements"])
    elif loader == "neoforge:separate_transforms":
        model.update(model.pop("base"))
        model.pop("perspectives")  # ItemViews selects the matching hand or head model.
    elif loader:
        raise ValueError(f"Unsupported model loader {loader} in {name}")
    for element in model.get("elements", []):
        lighting = element.pop("neoforge_data", None)
        if lighting is not None:
            if lighting != {"block_light": 15, "sky_light": 15}:
                raise ValueError(f"Unsupported face lighting in {name}")
            for face in element["faces"].values():
                if "tintindex" in face:
                    raise ValueError(f"Tinted emissive face in {name}")
                # Vanilla only passes the face's tint index through the JSON bake. The
                # EmissiveFaceMixin consumes this private marker before rendering.
                face["tintindex"] = -0x53474C
    return (json.dumps(model, ensure_ascii=False, indent=2) + "\n").encode()


def model_ids(obj):
    if isinstance(obj, list):
        for value in obj:
            yield from model_ids(value)
    if isinstance(obj, dict):
        for key, value in obj.items():
            if key == "model":
                yield value
            else:
                yield from model_ids(value)


class RenderLayers:
    def __init__(self):
        self.extra = {}
        self.blocks = {}
        self.parents = {}
        self.layers = {}
        self.composites = {}

    def collect(self, name: Path, data: bytes):
        if name == MODELS / "item/android_umbrella.json":
            views = json.loads(data)["perspectives"]
            if any(view != views["gui"] for view in views.values()):
                raise ValueError("Umbrella perspective models no longer use one flat sprite")
            self.extra[MODELS / "item/android_umbrella_flat.json"] = json.dumps(views["gui"], indent=2) + "\n"
        elif name.is_relative_to(STATES):
            self.blocks[name.stem] = set(model_ids(json.loads(data)))
        elif name.is_relative_to(MODELS / "block"):
            key = "singulo:" + name.relative_to(MODELS).with_suffix("").as_posix()
            model = json.loads(data)
            if "children" in model:
                # Each child of the capsule uses a distinct set of sprites.
                sprites = {}
                for child in model["children"].values():
                    layer = child["render_type"].removeprefix("minecraft:")
                    for element in child["elements"]:
                        for face in element["faces"].values():
                            sprite = child["textures"][face["texture"].removeprefix("#")]
                            if sprites.setdefault(sprite, layer) != layer:
                                raise ValueError(f"Ambiguous layer for {sprite} in {name}")
                self.composites[key] = sprites
            elif "render_type" in model:
                self.layers[key] = model["render_type"].removeprefix("minecraft:")
            elif "parent" in model:
                self.parents[key] = model["parent"]

    def encode(self):
        def layer(key):
            while key in self.parents:
                key = self.parents[key]
            return self.layers.get(key, "solid")

        blocks, parts = {}, {}
        for block, models in self.blocks.items():
            layers = set()
            for model in models:
                if model in self.composites:
                    layers.update(self.composites[model].values())
                else:
                    layers.add(layer(model))
            if layers and layers != {"solid"}:
                blocks[block] = sorted(layers)
            if len(layers) > 1:
                for model in models:
                    if layer(model) != "solid":
                        parts[model] = layer(model)
        return json.dumps({"blocks": blocks, "parts": parts, "composites": self.composites},
                          sort_keys=True, indent=2) + "\n"
