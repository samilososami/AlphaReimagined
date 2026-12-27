package app.alphareimagined.film

import app.alphareimagined.core.Tone
import app.alphareimagined.core.View

/**
 * Lo que hace la gráfica con cada punto del vídeo. Son las mismas cuentas de `core/Tone.kt`: de la señal a la luz, de ahí a la
 * pantalla y, encima, el LUT.
 */
internal object Shades {
    const val VERTEX = """#version 300 es
in vec2 p; uniform mat4 turn; out vec2 v; out vec2 u;
void main() { gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); v = (turn * vec4(p, 0.0, 1.0)).xy; u = p; }"""

    private fun f(x: Float) = x.toBigDecimal().toPlainString().let { if ('.' in it) it else "$it.0" }
    /** GLSL guarda las matrices por columnas. */
    private fun mat(m: FloatArray) = "mat3(" + (0..8).joinToString { f(m[it % 3 * 3 + it / 3]) } + ")"

    /**
     * Con [bare], la gráfica entrega el vídeo sin convertir y las cuentas las hacemos aquí, con todos sus bits y sabiendo si la
     * señal ocupa el tramo entero. Los móviles que no saben hacerlo dan el color ya convertido.
     */
    fun fragment(bare: Boolean) = """#version 300 es
${if (bare) "#extension GL_EXT_YUV_target : require\n" else ""}#extension GL_OES_EGL_image_external_essl3 : require
precision highp float; precision highp int; precision highp sampler2D;
in vec2 v; in vec2 u; out vec4 o;
uniform ${if (bare) "__samplerExternal2DY2YEXT" else "samplerExternalOES"} film;
uniform mat3 yuv; uniform vec3 black; uniform vec2 label;
uniform int curve; uniform mat3 home; uniform float gain;
uniform sampler2D lut; uniform float side; uniform vec3 sheet; uniform int diet; uniform mat3 away; uniform float strength;
uniform float edge; uniform float grain;
const mat3 IN = ${mat(View.IN)}; const mat3 OUT = ${mat(View.OUT)};
const mat3 IN_BACK = ${mat(View.IN_BACK)}; const mat3 OUT_BACK = ${mat(View.OUT_BACK)};
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float KNEE = ${f(Tone.NATURAL.knee)}; const float SLOPE = ${f(Tone.NATURAL.contrast)}; const float TOP = ${f(View.TOP)};
vec3 ten(vec3 x) { return exp2(x * 3.321928095); }
vec3 lg(vec3 x) { return log2(max(x, vec3(1e-9))) * 0.301029996; }
vec3 undo(vec3 c) {
    vec3 y = clamp(OUT_BACK * (pow(clamp(c, 0.0, 1.0), vec3(2.4)) * TOP), 1e-6, 0.985);
    return IN_BACK * pow(KNEE * y / (1.0 - y), vec3(1.0 / SLOPE));
}
vec3 natural(vec3 x) {
    x = pow(max(IN * x, 0.0), vec3(SLOPE)); x = OUT * (x / (x + KNEE));
    float l = dot(x, LUMA); float low = min(x.r, min(x.g, x.b));
    x = l + (x - l) * (low < 0.0 ? l / max(l - low, 1e-9) : 1.0);
    return pow(clamp(x / TOP, 0.0, 1.0), vec3(1.0 / 2.4));
}
vec3 light(vec3 c) {
    if (curve == 1) { vec3 t = (c * 1023.0 - 64.0) / 876.0; return home * (mix((t - ${f(Tone.CUT2)}) / 5.0, ten((t - 0.646596) / 0.432699) - 0.037584, step(${f(Tone.CUT2)}, t)) * ${f(219f / 155f * .9f)}); }
    if (curve == 2) { vec3 t = c * 1023.0; return home * mix((t - 95.0) * ${f(.01125f / (Tone.CUT3 - 95f))}, ten((t - 420.0) / 261.5) * 0.19 - 0.01, step(${f(Tone.CUT3)}, t)); }
    if (curve == 3) return home * (mix(c * c / 3.0, (exp((c - 0.55991073) / 0.17883277) + 0.28466892) / 12.0, step(0.5, c)) * ${f(.9f / .2650f)});
    return undo(c);
}
vec3 signal(vec3 x) {
    x = away * x;
    if (diet == 1) { vec3 r = x / ${f(219f / 155f * .9f)}; return mix(r * 5.0 + ${f(Tone.CUT2)}, 0.432699 * lg(r + 0.037584) + 0.646596, step(0.0, r)) * (876.0 / 1023.0) + 64.0 / 1023.0; }
    if (diet == 2) return mix(x * ${f((Tone.CUT3 - 95f) / .01125f)} + 95.0, 420.0 + lg((x + 0.01) / 0.19) * 261.5, step(0.01125, x)) / 1023.0;
    vec3 e = max(x / ${f(.9f / .2650f)}, 0.0); return mix(sqrt(3.0 * e), 0.17883277 * log(max(12.0 * e - 0.28466892, 1e-9)) + 0.55991073, step(1.0 / 12.0, e));
}
// El cubo va desplegado en una lámina, una capa al lado de otra: se leen las dos entre las que cae el azul y se mezclan.
vec3 leaf(float z, vec2 rg) { return texture(lut, (vec2(mod(z, sheet.x), floor(z / sheet.x)) * side + rg) / sheet.yz).rgb; }
vec3 look(vec3 i) {
    vec3 p = clamp(i, 0.0, 1.0) * (side - 1.0); float z = min(floor(p.b), side - 2.0);
    return mix(leaf(z, p.rg + 0.5), leaf(z + 1.0, p.rg + 0.5), p.b - z);
}
void main() {
    vec3 c = texture(film, v).rgb;
    ${if (bare) "c = clamp(yuv * (c - black), 0.0, 1.0);" else ""}
    c = c * label.x + label.y;
    // Sin revelar: la copia ligera, o el lado de la imagen que enseña lo grabado.
    if (curve == 0 || u.x < edge) { o = vec4(c, 1.0); return; }
    vec3 x = light(c) * gain; vec3 b = natural(x);
    if (strength > 0.0) {
        b = mix(b, look(diet == 4 ? b : signal(x)), strength);
    }
    // Un ruido más fino que un escalón de color, para que los cielos no hagan franjas.
    float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    o = vec4(b + n * grain, 1.0);
}"""
}
