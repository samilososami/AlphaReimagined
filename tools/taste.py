"""Enseña a la app a elegir LUT.

El modelo que ya reconoce las fotos (assets/vision/eye.onnx) convierte una imagen en 768 números. Encima va una sola capa,
entrenada con las 200 fotos de MMArt-Bench (licencia Apache 2.0), que traen su versión retocada a mano: aprende a preferir el
color del retocador al de la foto sin tocar y al de ocho LUTs puestos al azar. Las fotos retocadas vienen recortadas, así que
antes se copia solo su color a la original; si no, aprendería a reconocer el recorte.

De lo que hay en la escena se encargan unas frases, convertidas en números con la otra mitad del mismo modelo.

    pip install numpy pillow onnxruntime
    python tools/taste.py carpeta     (con mmart.zip, text_model.onnx y tokenizer.json; ahí deja también lo calculado)

Escribe assets/luts/taste.bin.
"""
import io, json, struct, sys, zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image

sys.path.insert(0, str(Path(__file__).parent))
from luts import ASSETS, CINE, primaries, through

EYE = ASSETS.parent / "vision/eye.onnx"
R709 = primaries((.64, .33), (.30, .60), (.15, .06))
SCENES = {
    "day": "a photo taken outdoors in bright daylight", "night": "a photo taken at night", "neon": "a city street with neon lights", "indoor": "an indoor scene, inside a room",
    "people": "a group of people", "portrait": "a portrait of a person's face", "soft": "a calm and delicate scene with soft light", "warm": "a scene lit with warm light",
    "vivid": "a scene full of bright colors", "city": "a street with buildings", "landscape": "a wide landscape with mountains", "forest": "a forest with green trees",
    "beach": "a beach by the sea", "snow": "a snowy scene", "sunset": "a sunset, at golden hour", "overcast": "a grey, cloudy day", "action": "a person doing sports",
    "food": "a close-up of food", "vintage": "an old place, full of memories", "mono": "a black and white photograph",
}


class Phrases:
    """Las frases a números. El tokenizador de Gemma, en lo justo que hace falta."""
    def __init__(self, d):
        m = json.load(open(d / "tokenizer.json"))["model"]; self.vocab = m["vocab"]
        self.rank = {tuple(p) if isinstance(p, list) else tuple(p.split(" ")): i for i, p in enumerate(m["merges"])}
        self.net = ort.InferenceSession(str(d / "text_model.onnx"))

    def __call__(self, text):
        w = list(text.lower().replace(" ", "▁"))
        while len(w) > 1:
            best, i = min((self.rank.get(p, 1e9), i) for i, p in enumerate(zip(w, w[1:])))
            if best == 1e9: break
            w[i:i + 2] = [w[i] + w[i + 1]]
        ids = ([self.vocab[x] for x in w] + [1])[:64]
        out = self.net.run(None, {self.net.get_inputs()[0].name: np.array([ids + [0] * (64 - len(ids))], np.int64)})
        e = next(x for x in out if x.ndim == 2)[0]
        return e / np.linalg.norm(e)


def undo(c):
    """De una imagen normal a la luz de la escena: lo contrario de View.NATURAL, en core/Tone.kt."""
    base = np.array([[.86, .09, .05], [.075, .86, .065], [.065, .095, .84]]); mix = lambda k: np.eye(3) * (1 - k) + base * k
    y = np.clip(np.clip(c, 0, 1) ** 2.4 * .955 @ mix(.6).T, 1e-6, .985); knee = .18 ** 1.28 * (1 / .125 - 1)
    return (knee * y / (1 - y)) ** (1 / 1.28) @ np.linalg.inv(mix(.75)).T


def slog3(x): return np.where(x >= .01125, 420 + np.log10((np.maximum(x, -.0099) + .01) / .19) * 261.5, x * (171.2102946929 - 95) / .01125 + 95) / 1023


def feed(photo): return slog3(undo(photo) @ np.linalg.solve(CINE, R709).T)


def cubic(x):
    r, g, b = x[..., 0], x[..., 1], x[..., 2]
    return np.stack([r ** i * g ** j * b ** k for i in range(4) for j in range(4 - i) for k in range(4 - i - j)], -1)


def looks():
    rows = [l.split("\t") for l in (ASSETS / "index.tsv").read_text(encoding="utf8").splitlines() if not l.startswith("#")]
    rows = [r for r in rows if len(r) == 6]
    return rows, np.frombuffer((ASSETS / "minis.bin").read_bytes(), np.uint8).reshape(len(rows), 17, 17, 17, 3) / 255.


class Eye:
    def __init__(self, threads=1):
        o = ort.SessionOptions(); o.intra_op_num_threads = threads; self.net = ort.InferenceSession(str(EYE), o)

    def __call__(self, x):
        a = Image.fromarray((np.clip(x, 0, 1) * 255 + .5).astype(np.uint8)).resize((256, 256), Image.BILINEAR)
        e = self.net.run(None, {"pixel_values": np.asarray(a, np.float32).transpose(2, 0, 1)[None] / 127.5 - 1})[0][0]
        return e / np.linalg.norm(e)


def bench(d):
    """Para cada foto: sin tocar, con el color del retocador y con ocho LUTs al azar."""
    z = zipfile.ZipFile(d / "mmart.zip"); names = sorted(n for n in z.namelist() if "/src_image/" in n and not n.endswith("/"))
    rows, minis = looks(); eye = Eye(); r = np.random.default_rng(1); picks = [r.choice(len(rows), 8, replace=False) for _ in names]
    data = [(z.read(n), z.read(n.replace("src_image", "tgt_image_crop")), p) for n, p in zip(names, picks)]

    def one(t):
        a, b = (Image.open(io.BytesIO(x)).convert("RGB") for x in t[:2]); q = min(a.size); x, y = (a.width - q) // 2, (a.height - q) // 2
        a, b = (np.asarray(i.resize((288, 288), Image.LANCZOS), float) / 255 for i in (a.crop((x, y, x + q, y + q)), b))
        m, v = cubic(a[::3, ::3]).reshape(-1, 20), b[::3, ::3].reshape(-1, 3)
        done = np.clip(cubic(a) @ np.linalg.solve(m.T @ m + .02 * np.eye(20), m.T @ v), 0, 1)
        log = feed(a)
        return np.array([eye(i) for i in [a, done] + [through(minis[k], log if rows[k][3] == "film" else a) for k in t[2]]]), np.abs(done - b).mean()
    with ThreadPoolExecutor(4) as pool: out = list(pool.map(one, data))
    # Donde el color no basta para explicar el retoque, no están alineadas o hay más que color.
    return np.array([e for e, miss in out if miss < .05], np.float32)


def learn(e, strength=3.):
    """Regresión logística sobre diferencias: que el del retocador puntúe más que los demás."""
    x = 3 * np.concatenate([(e[:, 1:2] - e[:, 2:]).reshape(-1, e.shape[-1]), e[:, 1] - e[:, 0]]); w = np.zeros(e.shape[-1])
    for _ in range(12):
        p = 1 / (1 + np.exp(-x @ w)); k = p * (1 - p) + 1e-6
        w -= np.linalg.solve((x.T * k) @ x + strength * np.eye(len(w)), x.T @ (p - 1) + strength * w)
    return 3 * w


def main(d):
    cache = d / "banco.npy"
    e = np.load(cache) if cache.exists() else bench(d); np.save(cache, e)
    order = np.random.default_rng(0).permutation(len(e)); s = np.zeros(e.shape[:2])
    for test in np.array_split(order, 5): s[test] = e[test] @ learn(e[np.setdiff1d(order, test)])
    print(f"{len(e)} fotos. Prefiere el retoque a la original el {(s[:, 1] > s[:, 0]).mean():.0%}, a un LUT al azar el {(s[:, 1:2] > s[:, 2:]).mean():.0%}, y lo pone el primero de nueve el {((s[:, 2:] > s[:, 1:2]).sum(1) == 0).mean():.0%}")
    w = learn(e); spread = (e[:, 2:] @ w).std(1).mean()
    say = Phrases(d); words = np.array([say(t) for t in SCENES.values()]); near = e[:, 0] @ words.T
    # Cuántas escenas y cuántos números; cuánto separa los LUTs la capa; y de cada escena, su nombre, lo que se parece una foto cualquiera y cuánto varía.
    out = struct.pack("<iif", len(SCENES), e.shape[-1], spread) + w.astype("<f4").tobytes()
    for i, n in enumerate(SCENES): out += n.encode().ljust(12, b"\0") + struct.pack("<ff", near[:, i].mean(), near[:, i].std()) + words[i].astype("<f4").tobytes()
    (ASSETS / "taste.bin").write_bytes(out); print("taste.bin", len(out), "bytes")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
