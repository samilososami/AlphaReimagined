"""Prepara el modelo que reconoce las fotos y lo deja dentro de la app.

Parte de SigLIP 2 (google/siglip2-base-patch32-256, licencia Apache 2.0), se queda con la mitad que mira imágenes y la
comprime a 4 bits. La mitad que entiende texto no viaja en la app: aquí se convierten en números las frases que describen
cada tema, y basta con esos números.

    pip install onnx onnx-ir onnxruntime "tokenizers<1" numpy
    python tools/vision.py [carpeta de descargas]
"""
import hashlib, os, struct, sys, urllib.request
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
from onnx import helper, numpy_helper
from onnxruntime.quantization.matmul_nbits_quantizer import DefaultWeightOnlyQuantConfig, MatMulNBitsQuantizer
from tokenizers import Tokenizer

REPO = "https://huggingface.co/onnx-community/siglip2-base-patch32-256-ONNX/resolve/7efccb86b5b6601bfe9e14326e1c11b40b68d44c/"
FILES = {
    "onnx/vision_model.onnx": "0ddb7507cfcb54c2cd503029949add9dc6586de67164bb69c2c09588cdcc9719",
    "onnx/text_model.onnx": "e8950ceb970ea302be3559055df99af8a1c5e1bf5a25e34d4ed0069340a3c8aa",
    "tokenizer.json": "cb9140fae3ac5122c972d37adf83e1248471a38147ad76f8215c8872c6fd8322",
}
OUT = Path(__file__).parent.parent / "app/src/main/assets/vision"
SIDE, PATCH, DIM = 256, 32, 768

# En el mismo orden que core/Glance.kt. Varias frases por tema: gana la que más se parece a la foto.
SUBJECTS = {
    "PORTRAIT": ["a portrait of a person", "a close-up of a person's face", "a selfie", "a couple posing for a photo", "a person looking at the camera", "a photo of a child"],
    "PEOPLE": ["a group of people", "people walking in the street", "a crowd of people", "friends sitting together", "a person seen from behind", "people at a party or a wedding", "a person standing in a landscape"],
    "ACTION": ["a person playing a sport", "a person surfing a wave", "a person skiing or snowboarding", "a skateboarder doing a trick", "a football or baseball match", "an athlete running", "a tennis player"],
    "LANDSCAPE": ["a landscape with mountains", "a forest with trees", "a green field under the sky", "a desert landscape", "a road through the countryside", "a valley with hills", "clouds in the sky", "a snowy mountain"],
    "WATER": ["the sea and the horizon", "a beach with sand and waves", "a lake surrounded by nature", "a river", "a waterfall", "rocks by the ocean"],
    "CITY": ["a city skyline", "the facade of a building", "a street with buildings", "a bridge", "a tower or a skyscraper", "an old church or monument", "a street sign"],
    "INDOOR": ["a living room", "a bedroom with a bed", "a kitchen", "a bathroom", "the interior of a house", "the interior of a restaurant or an office"],
    "NIGHT": ["a city at night with lights", "a starry night sky", "a dark street at night", "out of focus lights at night", "fireworks", "a concert with stage lights"],
    "SUNSET": ["a sunset with an orange sky", "sunrise over the horizon", "the sun low in the sky at golden hour", "silhouettes against a colorful sky"],
    "ANIMAL": ["a dog", "a cat", "a bird", "a wild animal", "a horse, a cow or a sheep", "an insect", "an animal in the zoo"],
    "FOOD": ["a plate of food", "a cup of coffee", "fruit", "a dessert or a cake", "drinks on a table", "vegetables and ingredients"],
    "PLANT": ["a macro photo of a flower", "a close-up of leaves", "a plant in close-up", "a close-up of a texture", "drops of water in close-up"],
    "VEHICLE": ["a parked car", "a motorcycle", "a train", "a bus", "an airplane", "a boat in the harbor", "a bicycle leaning on a wall"],
    "OBJECT": ["a laptop on a desk", "a still life with objects", "books and stationery", "tools on a table", "a toy", "a camera", "a gadget or an electronic device", "a product photo"],
}


def fetch(folder: Path) -> dict:
    paths = {}
    for name, want in FILES.items():
        p = paths[name] = folder / name.replace("/", "_")
        if not p.exists():
            print("descargando", name)
            tmp = p.with_suffix(".part")
            urllib.request.urlretrieve(REPO + name, tmp)
            tmp.rename(p)
        got = hashlib.file_digest(p.open("rb"), "sha256").hexdigest()
        if got != want: sys.exit(f"{name}: la huella no coincide ({got})")
    return paths


def squeeze(src: Path) -> onnx.ModelProto:
    m = onnx.load(src)
    g = m.graph
    for i, v in enumerate((1, 3, SIDE, SIDE)):
        d = g.input[0].type.tensor_type.shape.dim[i]; d.Clear(); d.dim_value = v
    for o in list(g.output):
        if o.name != "pooler_output": g.output.remove(o)
    # El primer paso es una convolución, que no se puede comprimir igual: se cambia por el producto equivalente.
    conv = next(n for n in g.node if n.op_type == "Conv")
    w = next(t for t in g.initializer if t.name == conv.input[1])
    n = SIDE // PATCH
    flat = numpy_helper.to_array(w).reshape(DIM, -1).T
    g.initializer.remove(w)
    g.initializer.extend([
        numpy_helper.from_array(flat.copy(), "patch_w"),
        numpy_helper.from_array(np.array([1, 3, n, PATCH, n, PATCH], np.int64), "patch_a"),
        numpy_helper.from_array(np.array([1, n * n, 3 * PATCH * PATCH], np.int64), "patch_b"),
        numpy_helper.from_array(np.array([1, DIM, n, n], np.int64), "patch_c"),
    ])
    at = list(g.node).index(conv)
    g.node.remove(conv)
    for k, node in enumerate([
        helper.make_node("Reshape", [conv.input[0], "patch_a"], ["patch_1"], "patch_1"),
        helper.make_node("Transpose", ["patch_1"], ["patch_2"], "patch_2", perm=[0, 2, 4, 1, 3, 5]),
        helper.make_node("Reshape", ["patch_2", "patch_b"], ["patch_3"], "patch_3"),
        helper.make_node("MatMul", ["patch_3", "patch_w"], ["patch_4"], "patch_mul"),
        helper.make_node("Add", ["patch_4", conv.input[2]], ["patch_5"], "patch_5"),
        helper.make_node("Transpose", ["patch_5"], ["patch_6"], "patch_6", perm=[0, 2, 1]),
        helper.make_node("Reshape", ["patch_6", "patch_c"], [conv.output[0]], "patch_7"),
    ]): g.node.insert(at + k, node)
    # Todo a 4 bits menos la entrada de los píxeles, que va a 8.
    q = MatMulNBitsQuantizer(m, algo_config=DefaultWeightOnlyQuantConfig(block_size=64, accuracy_level=4), nodes_to_exclude=["patch_mul"]); q.process()
    q = MatMulNBitsQuantizer(q.model.model, algo_config=DefaultWeightOnlyQuantConfig(block_size=64, accuracy_level=4, bits=8)); q.process()
    return q.model.model


def phrases(model: Path, tokens: Path, texts: list) -> np.ndarray:
    s = ort.InferenceSession(str(model)); tok = Tokenizer.from_file(str(tokens)); out = []
    for p in texts:
        ids = (tok.encode(p.lower()).ids + [0] * 64)[:64]
        v = s.run(["pooler_output"], {"input_ids": np.array([ids], np.int64)})[0][0]
        out.append(v / np.linalg.norm(v))
    return np.array(out, np.float32)


def lexicon(e: np.ndarray, rows: list) -> bytes:
    """Las palabras que se pueden buscar. A cada una se le resta la media de todas: así una foto que se parece un poco a
    todo no sale en todas las búsquedas. La última columna de words.tsv es cuánto tiene que parecerse una foto para salir:
    está medida con mil fotos de COCO, porque hay palabras que puntúan siempre más alto que otras."""
    c = e - e.mean(0)
    out = struct.pack("<ii", len(rows), DIM)
    for v, (_, en, es, least) in zip(c, rows):
        k = float(np.abs(v).max() / 127)
        for t in (en, es): b = t.encode(); out += struct.pack("<H", len(b)) + b
        out += struct.pack("<ff", k, float(least)) + np.round(v / k).astype(np.int8).tobytes()
    return out


if __name__ == "__main__":
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else "vision-src"); folder.mkdir(parents=True, exist_ok=True)
    p = fetch(folder); OUT.mkdir(parents=True, exist_ok=True)
    onnx.save(squeeze(p["onnx/vision_model.onnx"]), OUT / "eye.onnx")
    text = (p["onnx/text_model.onnx"], p["tokenizer.json"])
    e = phrases(*text, [p for v in SUBJECTS.values() for p in v]); own = [i for i, v in enumerate(SUBJECTS.values()) for _ in v]
    # Cuántas frases, cuántos números cada una; de qué tema es cada frase; y los números.
    (OUT / "subjects.bin").write_bytes(struct.pack("<ii", len(own), DIM) + bytes(own) + e.astype("<f4").tobytes())
    rows = [l.split("\t") for l in (Path(__file__).parent / "words.tsv").read_text(encoding="utf8").splitlines()]
    (OUT / "words.bin").write_bytes(lexicon(phrases(*text, [f"this is a photo of {r[0]}." for r in rows]), rows))
    for f in sorted(OUT.iterdir()): print(f.name, f"{f.stat().st_size / 1e6:.1f} MB")
