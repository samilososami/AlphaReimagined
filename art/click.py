"""El clic del anillo de calidad: dos muescas mecánicas sintetizadas, sin grabaciones de nadie.

notch: la marca con número. tick: las rayas intermedias, más finas y más flojas.
"""
import math, random, struct, wave
from pathlib import Path

RATE = 48000
OUT = Path(__file__).parent.parent / "app/src/main/res/raw"


def click(name, length, peak, modes, noise, seed):
    rnd = random.Random(seed)
    n = int(RATE * length)
    s = [0.0] * n
    # Resonancias del metal: cada una con su frecuencia, su fuerza y lo que tarda en apagarse.
    for f, a, tau in modes:
        ph = rnd.uniform(0, math.pi)
        for i in range(n):
            t = i / RATE
            s[i] += a * math.sin(2 * math.pi * f * t + ph) * math.exp(-t / tau)
    # El golpe: un soplo de ruido brevísimo, filtrado para que no silbe.
    low = 0.0
    for i in range(n):
        low += .45 * (rnd.uniform(-1, 1) - low)
        s[i] += noise * low * math.exp(-i / RATE / .0011)
    # Entrada de 0,2 ms y salida suave: sin chasquidos digitales.
    a, z = int(RATE * .0002), int(RATE * .004)
    for i in range(a): s[i] *= i / a
    for i in range(z): s[n - 1 - i] *= i / z
    k = peak / max(map(abs, s))
    with wave.open(str(OUT / f"{name}.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        # Detrás, silencio: hay móviles que no llegan a reproducir un sonido de pocos milisegundos.
        w.writeframes(b"".join(struct.pack("<h", round(32767 * k * v)) for v in s) + bytes(2 * max(0, int(RATE * .25) - n)))


OUT.mkdir(exist_ok=True)
click("notch", .070, .85, [(1750, .8, .0080), (3150, 1.0, .0055), (5200, .45, .0030), (320, .35, .010)], 1.3, 7)
click("tick", .035, .34, [(3400, 1.0, .0030), (5900, .6, .0020)], .9, 3)
