"""Prepara los paquetes de LUTs que se descargan desde la app.

Todos los LUTs son de otras personas y tienen una licencia que permite repartirlos: aquí se pasan a la misma medida (33 por
lado, .cube), se reparten en categorías y se apunta de quién es cada uno. Los de película hechos para vídeo en log entran por
S-Log3 / S-Gamut3.Cine; los demás, por la imagen ya convertida a Rec.709.

    python tools/luts.py carpeta_con_los_originales

Deja los .zip en luts/v1 y, dentro de la app, el índice (assets/luts/index.tsv) y una versión diminuta de cada uno
(assets/luts/minis.bin), con la que se ve cómo queda antes de descargarlo.
"""
import hashlib, io, sys, zipfile
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).parent.parent
OUT, ASSETS = HERE / "luts/v1", HERE / "app/src/main/assets/luts"
SIDE, MINI = 33, 17

# De dónde sale cada uno: autor, licencia, página y el archivo que hay que tener en la carpeta (codeload.github.com, rama principal).
SOURCES = {
    "spk": ("Andrea Volpato, spektrafilm", "CC BY-SA 4.0", "https://github.com/andreavolpato/spektrafilm", "baigeili341-dev__log3g10/a.zip"),
    "t3": ("João Almeida, t3mujinpack", "MIT", "https://github.com/t3mujin/t3mujinpack", "t3mujin__t3mujinpack/a.zip"),
    "rt": ("Pat David, Pavlov Dmitry, Michael Ezra", "CC BY-SA 4.0", "https://rawpedia.rawtherapee.com/Film_Simulation", "rt/HaldCLUT.zip"),
    "mm": ("M-MODE", "CC BY 4.0", "https://m-mode.cam", "monoproxy__m-mode-luts/a.zip"),
    "slay": ("slay", "CC BY 4.0", "https://www.slaycamera.com", "slaycamera__luts/a.zip"),
    "cray": ("Cray5TP, lut-looks", "MIT", "https://github.com/Cray5TP/lut-looks", "Cray5TP__lut-looks/a.zip"),
    "tj": ("TJ Nova", "MIT", "https://github.com/tj-nova-ltd/browser-color-lut-privacy-kit", "tj-nova-ltd__browser-color-lut-privacy-kit/a.zip"),
    "astec": ("Astec-code, color-grade-toolkit", "MIT", "https://github.com/Astec-code/color-grade-toolkit", "Astec-code__color-grade-toolkit/a.zip"),
}

# Quién más ha intervenido, para los créditos.
ALSO = {"spk": "Baked into LUTs by baigeili341-dev (SpektraLab), https://github.com/baigeili341-dev/Log3g10_to_rec.709_filmlike_3DLut"}

# paquete: [(nombre en la app, fuente, archivo, para qué escenas va bien)]
PACKS = {
    "cinema": [
        ("Vision3 50D", "spk", "Kodak_Vision3_50D_2383", "day landscape city"), ("Vision3 200T", "spk", "Kodak_Vision3_200T_2383", "indoor warm night"),
        ("Vision3 250D", "spk", "Kodak_Vision3_250D_2383", "day people city"), ("Vision3 500T", "spk", "Kodak_Vision3_500T_2383", "night indoor people"),
        ("Verita 200D", "spk", "Kodak_Verita_200D_2383", "day portrait soft"), ("Print 2383", "tj", "warm-kodak-2383-print", "warm people city"),
        ("Eterna", "tj", "soft-fujifilm-eterna-cinema", "soft people overcast"), ("Nordic slate", "tj", "nordic-slate-minimal", "overcast snow city"),
        ("Teal and orange", "cray", "teal_orange", "people beach city"), ("Teal-O", "mm", "TEAL-O-SRGB", "people sunset city"),
        ("Cine-G", "mm", "CINE-G-SRGB", "indoor city overcast"), ("Classic film", "slay", "slay-04-film", "people day city"),
        ("Bleach bypass", "mm", "BLEACH-B-SRGB", "city overcast action"), ("Bleach drama", "tj", "bleach-bypass-drama", "city action indoor"),
    ],
    "portrait": [
        ("Portra 160", "spk", "Kodak_Portra_160", "portrait day soft"), ("Portra 160 NC", "spk", "Kodak_Portra_160NC", "portrait soft indoor"),
        ("Portra 160 VC", "spk", "Kodak_Portra_160VC_SupraEndura", "portrait day vivid"), ("Portra 400", "spk", "Kodak_Portra_400", "portrait people day"),
        ("Portra 400 NC", "spk", "Kodak_Portra_400NC", "portrait soft overcast"), ("Portra 400 VC", "spk", "Kodak_Portra_400VC_SupraEndura", "portrait people vivid"),
        ("Portra 800", "spk", "Kodak_Portra_800", "portrait indoor warm"), ("Pro 400H", "spk", "Fuji_Pro_400H", "portrait day forest"),
        ("Pro 160C", "t3", "Color Negative - Fuji Pro 160C", "portrait day warm"), ("Pro 800Z", "t3", "Color Negative - Fuji Pro 800Z", "portrait indoor warm"),
        ("Astia 100F", "t3", "Color Slide - Fuji Astia 100F", "portrait soft day"), ("Reala 100", "rt", "Fuji Superia Reala 100", "portrait people day"),
        ("Rose-P", "mm", "ROSE-P-SRGB", "portrait soft indoor"), ("Soft skin", "slay", "slay-05-portrait", "portrait indoor soft"),
    ],
    "vivid": [
        ("Velvia 100", "spk", "Fuji_Velvia_100", "landscape vivid forest"), ("Ektar 100", "spk", "Kodak_Ektar_100_EnduraPremier", "vivid city day"),
        ("Portra 800 +2", "spk", "Kodak_Portra_800_Push2", "vivid people city"), ("Fortia SP", "t3", "Color Slide - Fuji Fortia SP 50", "vivid beach food"),
        ("Ektachrome VS", "rt", "Kodak Ektachrome 100 VS", "vivid day food"), ("Agfa Ultra 100", "rt", "Agfa Ultra Color 100", "vivid food city"),
        ("Agfa Vista 100", "t3", "Color Negative - Agfa Vista 100", "vivid day beach"), ("Agfa Vista 400", "t3", "Color Negative - Agfa Vista 400", "vivid people day"),
        ("Portra 400 UC", "t3", "Color Negative - Kodak Portra 400 UC", "vivid people day"), ("ColorPlus 200", "t3", "Color Negative - Kodak ColorPlus 200", "vivid warm food"),
        ("Chrome-C", "mm", "CHROME-C-SRGB", "vivid sunset city"), ("Vivid pop", "cray", "vivid_pop", "vivid beach action"),
    ],
    "landscape": [
        ("Velvia 50", "t3", "Color Slide - Fuji Velvia 50", "landscape forest sunset"), ("Provia 100F", "spk", "Fuji_Provia_100F", "landscape day city"),
        ("Provia 400X", "t3", "Color Slide - Fuji Provia 400X", "landscape forest overcast"), ("Ektachrome 100G", "t3", "Color Slide - Kodak Ektachrome 100 G", "landscape day beach"),
        ("Fujicolor C200", "spk", "Fuji_C200", "landscape day forest"), ("Superia 100", "t3", "Color Negative - Fuji Superia 100", "landscape forest day"),
        ("Superia 200", "t3", "Color Negative - Fuji Superia 200", "landscape beach day"), ("Sensia 100", "t3", "Color Slide - Fuji Sensia 100", "landscape beach snow"),
        ("Agfa Precisa 100", "rt", "Agfa Precisa 100", "landscape snow city"), ("Moss-G", "mm", "MOSS-G-SRGB", "forest landscape overcast"),
        ("Rainforest", "astec", "rainforest", "forest landscape day"), ("Ektachrome 100GX", "t3", "Color Slide - Kodak Ektachrome 100 GX", "landscape people overcast"),
        ("Blue-S", "mm", "BLUE-S-SRGB", "snow beach soft"),
    ],
    "golden": [
        ("Gold 200", "spk", "Kodak_Gold_200_EktacolorEdge", "warm sunset day"), ("UltraMax 400", "spk", "Kodak_Ultramax_400_EktacolorEdge", "warm people day"),
        ("Gold-H", "mm", "GOLD-H-SRGB", "sunset warm people"), ("Warm-Y", "mm", "WARM-Y-SRGB", "warm indoor food"),
        ("Amber", "slay", "slay-01-amber", "sunset landscape people"), ("Golden hour", "cray", "golden_hour", "sunset warm landscape"),
        ("Golden amber", "tj", "golden-hour-amber", "sunset forest warm"), ("Warm film", "cray", "warm_film", "warm food portrait"),
        ("Gold daylight", "tj", "kodak-gold-200-warm", "warm day beach"),
    ],
    "night": [
        ("CineStill 800T", "spk", "CineStill_800T_SupraEndura", "night neon indoor"), ("Portra 800 +1", "spk", "Kodak_Portra_800_Push1", "night people indoor"),
        ("Neon", "slay", "slay-03-neon", "neon night city"), ("Cool night", "cray", "cool_night", "night city snow"),
        ("Urban night", "tj", "teal-orange-urban-night", "night neon city"), ("Tungsten 800T", "tj", "cinestill-800t-tungsten", "night neon warm"),
        ("Noir-K", "mm", "NOIR-K-SRGB", "night city overcast"), ("Superia 800", "t3", "Color Negative - Fuji Superia 800", "night people indoor"),
        ("Superia 1600", "t3", "Color Negative - Fuji Superia 1600", "night indoor action"), ("Superia HG 1600", "t3", "Color Negative - Fuji Superia HG 1600", "night indoor soft"),
    ],
    "vintage": [
        ("Kodachrome 64", "rt", "Kodak Kodachrome 64", "vintage people day"), ("Kodachrome 25", "rt", "Kodak Kodachrome 25", "vintage day landscape"),
        ("Kodachrome 200", "t3", "Color Slide - Kodak Kodakchrome 200", "vintage people warm"), ("X-Tra 400", "spk", "Fuji_X-Tra_400", "vintage people city"),
        ("Polaroid 669", "rt", "Polaroid 669 3", "vintage soft beach"), ("Polaroid 690", "rt", "Polaroid 690 3", "vintage people indoor"),
        ("Polaroid PX-70", "rt", "Polaroid PX-70 3", "vintage warm sunset"), ("Polachrome", "rt", "Polaroid Polachrome", "vintage city soft"),
        ("FP-100C", "rt", "Fuji FP-100c 3", "vintage portrait day"), ("Redscale", "rt", "Lomography Redscale 100", "vintage warm city"),
        ("Cross process", "rt", "Lomography X-Pro Slide 200", "vintage city vivid"), ("Cross green", "rt", "Kodak Elite 100 XPRO", "vintage action city"),
        ("Fade-M", "mm", "FADE-M-SRGB", "vintage soft portrait"), ("Faded matte", "cray", "faded_matte", "vintage soft overcast"),
    ],
    "mono": [
        ("Tri-X 400", "spk", "Kodak_Tri-X_400", "mono people city"), ("T-Max 100", "spk", "Kodak_T-Max_100", "mono landscape portrait"),
        ("HP5 Plus", "spk", "Ilford_HP5_Plus_400", "mono people indoor"), ("Acros 100", "spk", "Fuji_Acros_100_II", "mono landscape city"),
        ("Delta 3200", "t3", "Black and White - Ilford Delta 3200", "mono night indoor"), ("Neopan 1600", "t3", "Black and White - Fuji Neopan 1600", "mono night city"),
        ("T-Max 3200", "t3", "Black and White - Kodak T-Max 3200", "mono night action"), ("FP4 125", "t3", "Black and White - Ilford FP4 125", "mono portrait soft"),
        ("Agfa APX 25", "t3", "Black and White - AGFA APX 25", "mono portrait day"), ("Infrared HIE", "rt", "Kodak HIE (HS Infra)", "mono forest landscape"),
        ("Ortho 25", "rt", "Rollei Ortho 25", "mono landscape day"), ("Retro 80S", "rt", "Rollei Retro 80s", "mono city day"),
        ("Mono-W", "mm", "MONO-W-SRGB", "mono portrait vintage"), ("Mono noir", "cray", "mono_noir", "mono night portrait"),
    ],
}


def primaries(r, g, b, w=(.3127, .3290)):
    m = np.array([[x / y, 1, (1 - x - y) / y] for x, y in (r, g, b)]).T
    return m * np.linalg.solve(m, np.array([w[0] / w[1], 1, (1 - w[0] - w[1]) / w[1]]))


CINE = primaries((.766, .275), (.225, .800), (.089, -.087))
RED = primaries((.780308, .304253), (.121595, 1.493994), (.095612, -.084589))


def slog3(code):
    """De S-Log3 a luz, con el gris medio en 0,18 (nota técnica de Sony)."""
    c = code * 1023
    return np.where(c >= 171.2102946929, 10 ** ((c - 420) / 261.5) * .19 - .01, (c - 95) * .01125 / (171.2102946929 - 95))


def log3g10(x):
    """De luz a Log3G10 (nota técnica de RED), que es como entran los LUTs de película."""
    x = x + .01
    return np.where(x < 0, x * 15.1927, .224282 * np.log10(np.maximum(x, 0) * 155.975327 + 1))


def cube(text):
    n, v = 0, []
    for line in text.splitlines():
        s = line.strip()
        if s.startswith("LUT_3D_SIZE"): n = int(s.split()[1])
        elif s and (s[0].isdigit() or s[0] in "-."): v.append(s)
    return np.array(" ".join(v).split(), float).reshape(n, n, n, 3)


def hald(data):
    a = np.asarray(Image.open(io.BytesIO(data)).convert("RGB"), float) / 255
    n = round((a.shape[0] * a.shape[1]) ** (1 / 3))
    return a.reshape(n, n, n, 3)


def through(lut, x):
    n = lut.shape[0]; p = np.clip(x, 0, 1) * (n - 1); i = np.minimum(p.astype(int), n - 2); f = p - i; out = 0
    for c in range(8):
        d = [c >> a & 1 for a in range(3)]; w = 1
        for a in range(3): w = w * (f[..., a] if d[a] else 1 - f[..., a])
        out = out + w[..., None] * lut[i[..., 2] + d[2], i[..., 1] + d[1], i[..., 0] + d[0]]
    return out


def grid(n):
    a = np.linspace(0, 1, n); b, g, r = np.meshgrid(a, a, a, indexing="ij")
    return np.stack([r, g, b], -1)


def load(src, name, z):
    """El original, muestreado con [n] puntos por lado en la entrada que usa la app."""
    names = z.namelist()
    if src == "spk":
        red = cube(z.read(next(n for n in names if n.endswith(f"65x65x65/{name}_RWG_Log3G10_to_Rec709_m1.7EV_65.cube"))).decode())
        # Vienen pensados para grabar 1,7 pasos por encima: se deshace, y el gris medio vuelve a su sitio.
        m = np.linalg.solve(RED, CINE)
        return lambda n: through(red, log3g10(slog3(grid(n)) @ m.T * 2 ** 1.7))
    path = {"t3": f"haldcluts/t3mujinpack - {name}.png", "rt": f"/{name}.png"}.get(src, f"/{name}.cube")
    data = z.read(next(n for n in names if n.endswith(path)))
    lut = hald(data) if path.endswith("png") else cube(data.decode())
    return lambda n: through(lut, grid(n))


def main(src):
    OUT.mkdir(parents=True, exist_ok=True); ASSETS.mkdir(parents=True, exist_ok=True)
    zips = {k: zipfile.ZipFile(src / v[3]) for k, v in SOURCES.items()}
    notices = {}
    for k, z in zips.items():
        if k == "rt": notices[k] = z.read("HaldCLUT/README.txt").decode("utf8", "replace")
        else:
            l = [n for n in z.namelist() if "licen" in n.lower() and not n.endswith("/")]
            if k == "mm": l = [n for n in l if "/original/" in n]
            notices[k] = z.read(l[0]).decode("utf8", "replace")
    rows, minis, total = ["# " + "\t".join(("paquete", "bytes", "sha256"))], b"", 0
    body = []
    for pack, luts in PACKS.items():
        used = sorted({s for _, s, _, _ in luts})
        with zipfile.ZipFile(OUT / f"{pack}.zip", "w", zipfile.ZIP_DEFLATED, compresslevel=9) as out:
            def put(name, text):
                i = zipfile.ZipInfo(name, (2026, 12, 27, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = 0o644 << 16
                out.writestr(i, text, compresslevel=9)
            for title, s, file, fits in luts:
                f = load(s, file, zips[s]); film = s == "spk"; who, licence, url, _ = SOURCES[s]
                x = np.clip(f(SIDE), 0, 1)
                head = [f"# {title}", f"# {who}", f"# {licence}, {url}", f"# Resampled for Alpha Reimagined. Input: {'S-Log3 / S-Gamut3.Cine' if film else 'Rec.709'}. Output: Rec.709.", f'TITLE "{title}"', f"LUT_3D_SIZE {SIDE}"]
                slug = title.lower().replace("+", "").replace(" ", "-")
                put(f"{slug}.cube", "\n".join(head + ["%.4f %.4f %.4f" % tuple(p) for p in x.reshape(-1, 3)]) + "\n")
                minis += (np.clip(f(MINI), 0, 1) * 255 + .5).astype(np.uint8).tobytes()
                body.append("\t".join((pack, slug, title, "film" if film else "look", s, fits)))
                total += 1
            put("CREDITS.txt", "LUTs for Alpha Reimagined, resampled to 33 points per side. Each .cube names its author and licence.\nFilm names say which stock each look imitates. No film maker made or endorses them.\n\n" + "\n".join(f"{SOURCES[s][0]}\n{SOURCES[s][1]}\n{SOURCES[s][2]}\n" + (ALSO[s] + "\n" if s in ALSO else "") for s in used))
            for s in used: put(f"LICENSE-{s}.txt", notices[s])
        b = (OUT / f"{pack}.zip").read_bytes()
        rows.append("\t".join((pack, str(len(b)), hashlib.sha256(b).hexdigest())))
        print(pack, len(luts), f"{len(b) / 1e6:.2f} MB")
    rows += ["# " + "\t".join(("fuente", "autor", "licencia", "página"))] + ["\t".join((k, *v[:3])) for k, v in SOURCES.items()]
    rows += ["# " + "\t".join(("paquete", "archivo", "nombre", "entrada", "fuente", "escenas"))] + body
    (ASSETS / "index.tsv").write_text("\n".join(rows) + "\n", encoding="utf8")
    (ASSETS / "minis.bin").write_bytes(minis)
    names = {"cinema": "Cinema", "portrait": "Portrait", "vivid": "Vivid", "landscape": "Landscape", "golden": "Golden hour", "night": "Night", "vintage": "Vintage", "mono": "Black and white"}
    by = {k: ", ".join(sorted({SOURCES[s][0].split(",")[0] for _, s, _, _ in v})) for k, v in PACKS.items()}
    (OUT.parent / "README.md").write_text("\n".join([
        "# LUTs", "",
        f"The {total} LUTs that Alpha Reimagined downloads, in {len(PACKS)} packs. Each pack is a plain .zip with .cube files (33 points per side) that also work in DaVinci Resolve, Premiere Pro or Final Cut Pro.", "",
        "None of them was made for this app. Their authors share them under licences that allow passing them on; here they are resampled to one size and sorted. `tools/luts.py` does it.", "",
        "| Pack | LUTs | Authors |", "| --- | --- | --- |", *[f"| [{names[k]}](v1/{k}.zip) | {', '.join(t for t, _, _, _ in v)} | {by[k]} |" for k, v in PACKS.items()], "",
        "## Input", "", "The film looks by Andrea Volpato (spektrafilm) expect S-Log3 / S-Gamut3.Cine. The rest expect Rec.709: log footage has to be converted first. The app takes care of both. Each .cube says which one it is.", "",
        "## Licences", "", "| Author | Licence | LUTs |", "| --- | --- | --- |", *[f"| [{SOURCES[s][0]}]({SOURCES[s][2]}) | {SOURCES[s][1]} | {sum(1 for v in PACKS.values() for l in v if l[1] == s)} |" for s in SOURCES], "",
        ALSO["spk"] + ". Changed here: input curve, size and the exposure offset, which goes back to zero. The full licence texts are inside each pack.", "",
        "Film names say which stock each look imitates. Kodak, Fujifilm, Ilford, Agfa, Polaroid, Rollei, Lomography and CineStill neither made nor endorse them.", ""]), encoding="utf8")
    print(total, "LUTs,", len(minis), "bytes de miniaturas")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
