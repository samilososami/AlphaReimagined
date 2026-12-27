# LUTs

The 100 LUTs that Alpha Reimagined downloads, in 8 packs. Each pack is a plain .zip with .cube files (33 points per side) that also work in DaVinci Resolve, Premiere Pro or Final Cut Pro.

None of them was made for this app. Their authors share them under licences that allow passing them on; here they are resampled to one size and sorted. `tools/luts.py` does it.

| Pack | LUTs | Authors |
| --- | --- | --- |
| [Cinema](v1/cinema.zip) | Vision3 50D, Vision3 200T, Vision3 250D, Vision3 500T, Verita 200D, Print 2383, Eterna, Nordic slate, Teal and orange, Teal-O, Cine-G, Classic film, Bleach bypass, Bleach drama | Andrea Volpato, Cray5TP, M-MODE, TJ Nova, slay |
| [Portrait](v1/portrait.zip) | Portra 160, Portra 160 NC, Portra 160 VC, Portra 400, Portra 400 NC, Portra 400 VC, Portra 800, Pro 400H, Pro 160C, Pro 800Z, Astia 100F, Reala 100, Rose-P, Soft skin | Andrea Volpato, João Almeida, M-MODE, Pat David, slay |
| [Vivid](v1/vivid.zip) | Velvia 100, Ektar 100, Portra 800 +2, Fortia SP, Ektachrome VS, Agfa Ultra 100, Agfa Vista 100, Agfa Vista 400, Portra 400 UC, ColorPlus 200, Chrome-C, Vivid pop | Andrea Volpato, Cray5TP, João Almeida, M-MODE, Pat David |
| [Landscape](v1/landscape.zip) | Velvia 50, Provia 100F, Provia 400X, Ektachrome 100G, Fujicolor C200, Superia 100, Superia 200, Sensia 100, Agfa Precisa 100, Moss-G, Rainforest, Ektachrome 100GX, Blue-S | Andrea Volpato, Astec-code, João Almeida, M-MODE, Pat David |
| [Golden hour](v1/golden.zip) | Gold 200, UltraMax 400, Gold-H, Warm-Y, Amber, Golden hour, Golden amber, Warm film, Gold daylight | Andrea Volpato, Cray5TP, M-MODE, TJ Nova, slay |
| [Night](v1/night.zip) | CineStill 800T, Portra 800 +1, Neon, Cool night, Urban night, Tungsten 800T, Noir-K, Superia 800, Superia 1600, Superia HG 1600 | Andrea Volpato, Cray5TP, João Almeida, M-MODE, TJ Nova, slay |
| [Vintage](v1/vintage.zip) | Kodachrome 64, Kodachrome 25, Kodachrome 200, X-Tra 400, Polaroid 669, Polaroid 690, Polaroid PX-70, Polachrome, FP-100C, Redscale, Cross process, Cross green, Fade-M, Faded matte | Andrea Volpato, Cray5TP, João Almeida, M-MODE, Pat David |
| [Black and white](v1/mono.zip) | Tri-X 400, T-Max 100, HP5 Plus, Acros 100, Delta 3200, Neopan 1600, T-Max 3200, FP4 125, Agfa APX 25, Infrared HIE, Ortho 25, Retro 80S, Mono-W, Mono noir | Andrea Volpato, Cray5TP, João Almeida, M-MODE, Pat David |

## Input

The film looks by Andrea Volpato (spektrafilm) expect S-Log3 / S-Gamut3.Cine. The rest expect Rec.709: log footage has to be converted first. The app takes care of both. Each .cube says which one it is.

## Licences

| Author | Licence | LUTs |
| --- | --- | --- |
| [Andrea Volpato, spektrafilm](https://github.com/andreavolpato/spektrafilm) | CC BY-SA 4.0 | 27 |
| [João Almeida, t3mujinpack](https://github.com/t3mujin/t3mujinpack) | MIT | 24 |
| [Pat David, Pavlov Dmitry, Michael Ezra](https://rawpedia.rawtherapee.com/Film_Simulation) | CC BY-SA 4.0 | 17 |
| [M-MODE](https://m-mode.cam) | CC BY 4.0 | 12 |
| [slay](https://www.slaycamera.com) | CC BY 4.0 | 4 |
| [Cray5TP, lut-looks](https://github.com/Cray5TP/lut-looks) | MIT | 7 |
| [TJ Nova](https://github.com/tj-nova-ltd/browser-color-lut-privacy-kit) | MIT | 8 |
| [Astec-code, color-grade-toolkit](https://github.com/Astec-code/color-grade-toolkit) | MIT | 1 |

Baked into LUTs by baigeili341-dev (SpektraLab), https://github.com/baigeili341-dev/Log3g10_to_rec.709_filmlike_3DLut. Changed here: input curve, size and the exposure offset, which goes back to zero. The full licence texts are inside each pack.

Film names say which stock each look imitates. Kodak, Fujifilm, Ilford, Agfa, Polaroid, Rollei, Lomography and CineStill neither made nor endorse them.
