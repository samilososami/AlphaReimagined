/* Web de Alpha Reimagined. Sin dependencias. Las piezas dibujadas (escáner, barril, anillo, luz del cable) son las de la
   app, pasadas de Compose a canvas con las mismas medidas. */
const $ = (s, o = document) => o.querySelector(s), $$ = (s, o = document) => [...o.querySelectorAll(s)]
const root = document.documentElement
const still = matchMedia('(prefers-reduced-motion:reduce)'), night = matchMedia('(prefers-color-scheme:dark)')
const ACCENT = '#F0531C'
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), mix = (a, b, f) => a + (b - a) * f
const part = (t, a, b) => clamp((t - a) / (b - a)), smooth = v => v * v * (3 - 2 * v)
const ramp = (t, a, b) => { const v = part(t, a, b); return v < .5 ? 4 * v ** 3 : 1 - (-2 * v + 2) ** 3 / 2 }
const keep = (k, v) => { try { localStorage[k] = v } catch { } }

/* ---------- Idioma y tema ---------- */
/** Los textos de la página, los mismos que lleva el HTML de cada idioma. */
const TEXT = {
  en: {
    title: 'Alpha Reimagined: your Sony Alpha deserves a better app',
    desc: 'Free Android app that copies Sony Alpha photos to your phone by cable or Wi-Fi and shoots remotely. The alternative to Imaging Edge Mobile and Creators’ App.',
    h1: 'Your Sony Alpha deserves a better app',
    lead: 'Tired of how unintuitive Imaging Edge Mobile and Creators’ App are, and of how they look? Me too, so I made my own. Alpha Reimagined is free, it’s for Android, it copies your photos to your phone by cable or Wi-Fi, and it controls the camera from there.',
    cableH: 'Cable is the fastest way',
    cableP: 'Plug the camera into your phone and the card opens by itself. It works with any Alpha, and even videos over 4 GB copy. Nothing on the card changes unless you ask it to. If it doesn’t open, set the camera’s USB connection to Mass Storage.',
    wifiH: 'Over Wi-Fi, by scanning a QR code',
    wifiP: 'The camera shows a QR code, you scan it with the app and your phone joins its network. If the connection drops, it reconnects and carries on. Older models like the a6000 only send JPGs. The ones that require Creators’ App, like the a7 IV, need the cable.',
    tourH: 'Inside the app',
    tourP: 'Take a look before you install it; it comes in English and Spanish, with light and dark themes.',
    checkH: 'Checks that no photo arrives cut off',
    checkP: 'Some cameras occasionally send a photo with part of it missing, and because the file size looks right, you’d never know. It happened with a real ZV-E10. The app checks each photo as it copies and, if anything’s missing, asks for it again.',
    wallH: 'Find photos without going through the whole card',
    wallP: 'The app recognizes what’s in your photos and groups them by subject: people, landscape, city, food and so on. You can also search with words, and it gathers near-identical shots to point out the sharpest. Everything runs on your phone, with nothing uploaded. It sorted these 60 itself.',
    wallTip: 'Tap a photo to see similar ones',
    calH: 'The days you still need to copy',
    calP: 'Days are orange when they’re fully on your phone, gray when they’re partly there and white when nothing’s been copied. Drag to select several and sync them in one go; only what’s missing gets downloaded.',
    sqH: 'Keep photos from filling up your phone',
    sqP: 'Turn a ring like the one on a lens to set the JPG quality. On Original they’re saved exactly as the camera made them; lower it and they take up far less space. RAW files and videos are never touched. Give it a turn and see how many photos fit in the same space.',
    getH: 'Download it free for Android',
    getP: 'It’s on GitHub, source code included, for Android 10 or later. Since it isn’t from Google Play, your phone will ask you to allow the install. So far I’ve only tested it on a ZV-E10. On a computer, scan the QR code with your phone.',
    shootH: 'Shoot the camera from your phone',
    shootP: 'See what the camera sees on your phone, tap to focus, change the settings and shoot. It works over Wi-Fi or cable, and each photo can reach your phone right away. It also works as a webcam, and over Bluetooth you can turn on the camera’s Wi-Fi without touching it.',
    shootAlt: 'The phone controlling the camera, with the live picture, the focus point and the ISO ring',
    skip: 'Skip to content',
    sections: 'Sections',
    langs: 'Language',
    theme: 'Theme',
    auto: 'System',
    light: 'Light',
    dark: 'Dark',
    navLink: 'Cable and Wi-Fi',
    navApp: 'The app',
    navWall: 'Recognition',
    navCal: 'Calendar',
    navShoot: 'Remote control',
    navGet: 'Download',
    get: 'Download for Android',
    ver: 'Version',
    min: 'Android 10 or later',
    shots: 'App screenshots',
    prev: 'Previous',
    next: 'Next',
    shotAlt: 'A photo being copied, arriving with a gap and then completed',
    subject: 'Subject',
    comp: 'JPG quality',
    each: 'per photo on average',
    sound: 'Ring clicks',
    basis: 'Average of 10 unedited 24-megapixel photos taken with Sony cameras.',
    code: 'View the code',
    latest: 'Latest version on GitHub',
    made: 'Made with',
    love: 'love',
    by: 'by',
    and: 'and Claude (Opus 5.6)',
    indep: 'Independent project, not affiliated with Sony. Sony and Alpha are trademarks of their owner.',
    credits: 'Sample photos from Unsplash',
  },
  es: {
    title: 'Alpha Reimagined: tu Sony Alpha se merece una app mejor',
    desc: 'App gratis para Android que pasa las fotos de tu Sony Alpha al móvil por cable o Wi-Fi y dispara a distancia. La alternativa a Imaging Edge Mobile y Creators’ App.',
    h1: 'Tu Sony Alpha se merece una app mejor',
    lead: '¿Cansado de lo poco intuitivas que son Imaging Edge Mobile y Creators’ App, y de su diseño? Yo también, así que me hice la mía. Alpha Reimagined es gratis, es para Android, pasa tus fotos al móvil por cable o por Wi-Fi y maneja la cámara desde él.',
    cableH: 'El cable es lo más rápido',
    cableP: 'Enchufas la cámara al móvil y la tarjeta se abre sola. Va con cualquier Alpha y pasan hasta los vídeos de más de 4 GB. No toca nada de la tarjeta si no se lo pides tú. Si no se abre, pon la conexión USB de la cámara en «Almac.masivo».',
    wifiH: 'Por Wi-Fi, escaneando un QR',
    wifiP: 'La cámara enseña un QR, lo escaneas con la app y el móvil entra en su red. Si se corta la conexión, se reconecta y sigue. Con las más antiguas, como la a6000, solo pasan los JPG. Las que exigen Creators’ App, como la a7 IV, van por cable.',
    tourH: 'La app por dentro',
    tourP: 'Échale un vistazo antes de instalarla; la tienes en español y en inglés, con tema claro y oscuro.',
    checkH: 'Revisa que ninguna foto llegue cortada',
    checkP: 'Algunas cámaras entregan a veces una foto cortada y, como el archivo pesa lo que debe, ni te enteras. Pasó con una ZV-E10 real. La app mira cada foto mientras la copia y, si le falta algo, la vuelve a pedir ella sola.',
    wallH: 'Encuentra fotos sin repasar la tarjeta entera',
    wallP: 'La app reconoce qué sale en tus fotos y las agrupa por tema: gente, paisaje, ciudad, comida... También puedes buscar con palabras, y junta las casi iguales para señalarte la más nítida. Todo pasa en el móvil, sin subir nada a internet. Estas 60 las ha clasificado la app.',
    wallTip: 'Toca una foto y salen las parecidas',
    calH: 'Los días que te faltan por pasar',
    calP: 'Cada día sale en naranja si lo tienes entero en el móvil, en gris si te falta una parte y en blanco si no has pasado nada. Arrastra para elegir varios y sincronízalos de golpe; solo baja lo que falta.',
    sqH: 'Que las fotos no te llenen el móvil',
    sqP: 'Giras un anillo como el de un objetivo y eliges la calidad de los JPG. En Original se guardan tal cual salieron de la cámara; si la bajas, ocupan mucho menos. Los RAW y los vídeos no se tocan. Gíralo y mira cuántas fotos caben en el mismo espacio.',
    getH: 'Descárgala gratis para Android',
    getP: 'La tienes en GitHub, con el código publicado, para Android 10 o posterior. Como no viene de Google Play, el móvil te pedirá permiso para instalarla. Por ahora solo la he probado con una ZV-E10. Si estás en el ordenador, escanea el QR con el móvil.',
    shootH: 'Dispara la cámara desde el móvil',
    shootP: 'Ves en el móvil lo que ve la cámara, tocas para enfocar, cambias los ajustes y disparas. Va por Wi-Fi o por cable, y cada foto te puede llegar al momento. También hace de webcam y, por Bluetooth, le enciendes el Wi-Fi sin tocarla.',
    shootAlt: 'El móvil manejando la cámara, con la imagen en directo, el enfoque y el anillo de ISO',
    skip: 'Ir al contenido',
    sections: 'Secciones',
    langs: 'Idioma',
    theme: 'Tema',
    auto: 'Sistema',
    light: 'Claro',
    dark: 'Oscuro',
    navLink: 'Cable y Wi-Fi',
    navApp: 'La app',
    navWall: 'Reconocimiento',
    navCal: 'Calendario',
    navShoot: 'Control remoto',
    navGet: 'Descargar',
    get: 'Descargar para Android',
    ver: 'Versión',
    min: 'Android 10 o posterior',
    shots: 'Capturas de la app',
    prev: 'Anterior',
    next: 'Siguiente',
    shotAlt: 'Una foto que se copia, llega con un hueco y se completa',
    subject: 'Tema',
    comp: 'Calidad de los JPG',
    each: 'de media por foto',
    sound: 'Clics del anillo',
    basis: 'Media de 10 fotos de 24 megapíxeles sin retocar, hechas con cámaras Sony.',
    code: 'Ver el código',
    latest: 'Última versión en GitHub',
    made: 'Hecho con',
    love: 'amor',
    by: 'por',
    and: 'y Claude (Opus 5.6)',
    indep: 'Proyecto independiente, sin relación con Sony. Sony y Alpha son marcas de su propietario.',
    credits: 'Fotos de ejemplo de Unsplash',
  },
}
/** Capturas del carrusel: archivo, título y explicación, en inglés y en español. */
const SLIDES = [
  ['home', ['Home', 'Inicio'], ['From here you connect the camera, shoot it, use it as a webcam or link it over Bluetooth.', 'Desde aquí conectas la cámara, la disparas, la usas de webcam o la enlazas por Bluetooth.']],
  ['grid', ['The whole card', 'Toda la tarjeta'], ['Photos are grouped by day, with a mark on the ones you’ve already copied by cable or Wi-Fi.', 'Las fotos salen por días, con una marca en las que ya pasaste por cable o por Wi-Fi.']],
  ['view', ['Full-screen photo', 'Foto en grande'], ['Open a photo full screen before deciding whether to download it.', 'Abre una foto a pantalla completa antes de decidir si la descargas.']],
  ['shoot', ['Remote control', 'Control remoto'], ['Shoot, focus and change the settings while you watch the live picture.', 'Dispara, enfoca y cambia los ajustes viendo la imagen en directo.']],
  ['webcam', ['Webcam', 'Webcam'], ['Record on your phone, keep it in a floating window or open it in OBS.', 'Graba en el móvil, déjala en una ventana flotante o ábrela en OBS.']],
  ['topics', ['Folders by subject', 'Carpetas por tema'], ['The app sorts your photos into folders such as people, landscape, city or food.', 'La app reparte las fotos en carpetas como gente, paisaje, ciudad o comida.']],
  ['find', ['Search', 'Buscar'], ['Type beach, dog or snow and you get the photos that show it.', 'Escribe playa, perro o nieve y salen las fotos donde aparece.']],
  ['similar', ['Similar photos', 'Fotos parecidas'], ['Pick a photo and the app shows you the ones most like it.', 'Eliges una foto y la app te enseña las que más se le parecen.']],
  ['alike', ['Grouped bursts', 'Ráfagas agrupadas'], ['Near-identical shots appear together, with the sharpest one marked.', 'Las fotos casi iguales salen juntas, con la más nítida señalada.']],
  ['pick', ['Select several', 'Elegir varias'], ['Drag your finger across the photos to select them without tapping each one.', 'Arrastra el dedo por encima de las fotos y las marcas sin ir una a una.']],
  ['days', ['Calendar', 'Calendario'], ['Each day’s color tells you whether you have all of its photos, some or none.', 'El color de cada día te dice si tienes todas sus fotos, algunas o ninguna.']],
  ['activity', ['Your activity', 'Tu actividad'], ['See which days and hours you shoot most, and your longest streak.', 'Mira qué días y a qué horas haces más fotos, y cuál es tu racha más larga.']],
  ['transfer', ['Download in progress', 'Descarga en marcha'], ['The ring fills up as photos copy, so you can see how much is left.', 'El anillo se va llenando y así ves cuánto queda.']],
  ['clean', ['Free up the card', 'Liberar la tarjeta'], ['Deletes from the camera what’s already on your phone, and checks each copy first.', 'Borra de la cámara lo que ya tienes en el móvil, y antes comprueba cada copia.']],
  ['blue', ['Bluetooth', 'Bluetooth'], ['Turns on the camera’s Wi-Fi without touching it and adds the location to your photos.', 'Le enciende el Wi-Fi a la cámara sin tocarla y pone la ubicación en las fotos.']],
  ['albums', ['Albums', 'Álbumes'], ['Each album you make is a folder on your phone with its photos inside.', 'Cada álbum que haces es una carpeta del móvil con sus fotos dentro.']],
  ['settings', ['Settings', 'Ajustes'], ['Change the language and JPG quality, or turn photo recognition off.', 'Cambia el idioma y la calidad de los JPG, o apaga el reconocimiento de fotos.']],
]
/** Textos que arma el código: [inglés, español]. */
const SAY = {
  subjects: ['Portraits,People,Sports and action,Landscapes,Sea and water,City,Interiors,Night,Sunset,Animals,Food,Flowers and detail,Vehicles,Objects'.split(','),
    'Retratos,Gente,Deporte y acción,Paisaje,Mar y agua,Ciudad,Interiores,Noche,Atardecer,Animales,Comida,Flores y detalle,Vehículos,Objetos'.split(',')],
  unsure: ['No clear subject', 'Sin tema claro'], like: [n => `Similar to ${n}`, n => `Parecidas a ${n}`], photo: ['Photo', 'Foto'],
  all: ['Synced', 'Sincronizado'], some: ['Partial', 'Parcial'], none: ['Pending', 'Pendiente'],
  sync: ['Sync', 'Sincronizar'], syncAll: ['Sync all', 'Sincronizar todo'], done: ['Everything is on the phone', 'Todo está en el móvil'],
  pend: [(n, s) => `${n} pending, ${s}`, (n, s) => `${n} ${n == 1 ? 'pendiente' : 'pendientes'}, ${s}`],
  picked: [n => n == 1 ? '1 day selected' : `${n} days selected`, n => n == 1 ? '1 día seleccionado' : `${n} días seleccionados`],
  days: [n => n == 1 ? '1 day to go' : `${n} days to go`, n => n == 1 ? 'Falta 1 día' : `Faltan ${n} días`],
  of: [(a, b) => `${a} of ${b} synced`, (a, b) => `${a} de ${b} sincronizados`],
  orig: ['Original', 'Original'], 
    lcd: [['Smartphone', 'Connect'], ['Conex.', 'smartphone']], apk: [['Download', 'the app'], ['Descargar', 'la app']],
  /*N*/ copying: ['Copying', 'Copiando'], bad: ['Part is missing, asking for it again', 'Falta un trozo, la pide otra vez'], again: ['Got it back', 'Recuperado'], good: ['Photo complete', 'Foto completa'],
  qual: [q => `Quality ${q}`, q => `Calidad ${q}`], photos: [n => `${n} photos`, n => `${n} fotos`],
  fits: [(q, n) => `At quality ${q}, ${n} times as many photos fit.`, (q, n) => `Con calidad ${q} caben ${n} veces más fotos.`], fits0: ['Saved exactly as they came out of the camera.', 'Tal cual salieron de la cámara.'],
}
const say = (k, ...a) => { const v = SAY[k][root.lang == 'es' ? 1 : 0]; return typeof v == 'function' ? v(...a) : v }
const redraw = []           // lo que hay que rehacer al cambiar de idioma o de tema
const isDark = () => root.dataset.theme == 'dark' || (root.dataset.theme == 'auto' && night.matches)

function speak() {
  const T = TEXT[root.lang], w = k => T[k].replace(/\b(Wi|ZV)-/g, '$1-\u2060').replace(/(\d) (?=MB|GB|KB|px|bits|%)/g, '$1\u00a0')   // sin partir la palabra ni la unidad
  document.title = T.title; $('meta[name=description]').content = T.desc
  for (const e of $$('[data-t]')) e.textContent = w(e.dataset.t)
  for (const e of $$('[data-tl]')) { const v = T[e.dataset.tl]; if (e.tagName == 'IMG') e.alt = v; else e.setAttribute('aria-label', v); if (e.title) e.title = v }
  for (const b of $$('[data-lang]')) b.ariaPressed = b.dataset.lang == root.lang
}
function dress() {
  for (const b of $$('[data-theme-set]')) b.ariaPressed = b.dataset.themeSet == root.dataset.theme
  const d = isDark() ? 'dark' : 'light'
  $('meta[name=theme-color]').content = d == 'dark' ? '#131415' : '#D9DADB'
  for (const i of $$('[data-shot]')) { const u = `/img/shots/${i.dataset.shot}-${root.lang}-${d}.webp`; if (i.getAttribute('src') != u) i.src = u }
}
addEventListener('scroll', () => $('#bar').classList.toggle('on', scrollY > 30), { passive: true })
const refresh = () => { speak(); dress(); redraw.forEach(f => f()) }
for (const b of $$('[data-lang]')) b.onclick = () => { keep('lang', root.lang = b.dataset.lang); history.replaceState(null, '', (root.lang == 'es' ? '/es/' : '/') + location.hash); refresh() }
for (const b of $$('[data-theme-set]')) b.onclick = () => { keep('theme', root.dataset.theme = b.dataset.themeSet); refresh() }
night.addEventListener('change', refresh)

/* ---------- Dibujo ---------- */
/** Ajusta el lienzo a su tamaño en pantalla y devuelve el contexto en píxeles CSS. */
function fit(c, top = 2) {
  const k = Math.min(devicePixelRatio || 1, top), w = c.clientWidth, h = c.clientHeight, g = c.getContext('2d')
  if (c.width != Math.round(w * k) || c.height != Math.round(h * k)) { c.width = Math.round(w * k); c.height = Math.round(h * k) }
  g.setTransform(k, 0, 0, k, 0, 0); g.clearRect(0, 0, w, h); return [g, w, h]
}
/** La α de la app: un cable que hace un lazo. */
const loop = new Path2D('M3.25-2.55C2.75-1.5 1.05 2.25-1 2.25-2.35 2.25-3.35 1.3-3.35 0S-2.35-2.25-1-2.25C1.05-2.25 2.75 1.5 3.25 2.55')
function mark(g, x, y, side, color) { g.save(); g.translate(x, y); g.scale(side / 8, side / 8); g.lineWidth = .95; g.lineCap = 'round'; g.strokeStyle = color; g.stroke(loop); g.restore() }
/** Lleva un elemento de w×h a cuatro esquinas de la pantalla: arriba izquierda y en el sentido del reloj. */
const matrices = (w, h, q) => {
  const [[x0, y0], [x1, y1], [x2, y2], [x3, y3]] = q, dx1 = x1 - x2, dx2 = x3 - x2, sx = x0 - x1 + x2 - x3, dy1 = y1 - y2, dy2 = y3 - y2, sy = y0 - y1 + y2 - y3
  const d = dx1 * dy2 - dx2 * dy1, a = (sx * dy2 - dx2 * sy) / d, b = (dx1 * sy - sx * dy1) / d
  return [(x1 - x0 + a * x1) / w, (y1 - y0 + a * y1) / w, 0, a / w, (x3 - x0 + b * x3) / h, (y3 - y0 + b * y3) / h, 0, b / h, 0, 0, 1, 0, x0, y0, 0, 1]
}
const warp = (e, w, h, q) => { e.style.transform = `matrix3d(${matrices(w, h, q)})` }
/** Dónde cae en la pantalla un punto del elemento ya puesto en perspectiva. */
const through = (m, x, y) => { const k = m[3] * x + m[7] * y + 1; return [(m[0] * x + m[4] * y + m[12]) / k, (m[1] * x + m[5] * y + m[13]) / k] }
const show = (e, a) => { e.style.visibility = a > 0 ? 'visible' : 'hidden'; e.style.opacity = a }
const rows = (s, n) => s.split(',').map(r => parseInt(r, 16).toString(2).padStart(n, '0'))
const CAMERA = rows('1fcde67f,104ff941,174e9b5d,1759c55d,1742315d,10523441,1fd5557f,172300,c44bb68,1bb6c563,fe03f97,1535726b,f487449,128e3601,154cbe4d,280002,1673bae0,c0c0aea,1d43e6e1,13262b8,1e6bd3fb,1dff11,1fc92d55,104f5112,17496bf2,174ca1a5,175b2757,105ac058,1fcc3129', 29)
/** github.com/samilososami/AlphaReimagined/releases/latest */
const LATEST = rows('1fc8336c7f,105071f841,1756a4e75d,1758a9bb5d,174ccbe15d,104d391041,1fd555557f,149c4700,1053f0acce,bbdd41a3a,16d0b60fcf,13028757b9,1cc5f13169,50435a228,e6d7546fb,3b602d7ef,46287fed4,f21588a2a,2f11e1a95,1bacf466e9,1af3087adc,1e396f2694,d7139877b,12844c45fa,13ddc9d261,1534c55fa8,1055761fdb,1136121056,1762625ffe,1933a710,1fcaee2551,1041d19713,174f67dff5,174b0151ca,1743cd9b05,1047744559,1fdf533121', 37)
function code(g, m, x, y, side) {
  const u = side / (m.length + 4)
  g.fillStyle = '#fff'; g.beginPath(); g.roundRect(x, y, side, side, u * 1.5); g.fill(); g.fillStyle = '#0E0F10'
  m.forEach((r, j) => { for (let i = 0; i < r.length; i++) if (r[i] == '1') g.fillRect(x + (i + 2) * u - .15, y + (j + 2) * u - .15, u + .3, u + .3) })
}
/** Lo que enseña la pantalla trasera: 766×508, 100 px por centímetro. */
function screen(c, m, [a, b], small) {
  const g = c.getContext('2d'); g.fillStyle = '#0E0F10'; g.fillRect(0, 0, 766, 508); code(g, m, 46, 82, 344)
  g.fillStyle = '#fff'; g.font = '600 46px Archivo,sans-serif'; g.fillText(a, 424, 190); g.fillText(b, 424, 244)
  g.fillStyle = '#A2A5A9'; g.font = '500 36px Archivo,sans-serif'; g.fillText(small, 424, 330)
  g.fillStyle = ACCENT; g.beginPath(); g.roundRect(424, 364, 120, 8, 4); g.fill()
  const s = g.createLinearGradient(76, 0, 383, 508); s.addColorStop(0, '#ffffff17'); s.addColorStop(1, '#fff0'); g.fillStyle = s; g.fillRect(0, 0, 766, 508)
}
/** Avisa mientras un elemento está cerca de la pantalla. */
const near = (e, f, m = '60%') => new IntersectionObserver(l => f(l.at(-1).isIntersecting), { rootMargin: m }).observe(e)
/** Repite cada fotograma mientras [e] se ve. Con las animaciones quitadas, dibuja solo al desplazar o al cambiar algo. */
function live(e, tick) {
  let on = false, id = 0, was = 0
  const run = t => { tick(t, Math.min(.05, (t - was) / 1000)); was = t; id = on ? requestAnimationFrame(run) : 0 }
  near(e, v => { on = v; if (v && !id) { was = performance.now(); id = requestAnimationFrame(run) } }, '5%')
}

/* ---------- La cámara: portada, mesa con el cable y trasera ---------- */
const TABLE = PLAN.a, PLUGGED = PLAN.a + PLAN.b, BACK = PLUGGED + PLAN.c
const film = $('#film'), pile = $('#pile'), lcd = $('#lcd'), hand = $('#hand'), stage = $('#stage')
{
  const phone = () => innerWidth <= 820, says = $$('.say', stage)
  const blobs = [], maps = new Map(), asked = new Set()
  let pos = 0, dirty = true, drawn = -1, lit = 0, tale = 0, clock = 0, landed = -1, from = 0
  const size = innerWidth * Math.min(devicePixelRatio, 2) > 1000 ? 'l' : 's'
  const name = i => `/cam/${size}/${String(i).padStart(2, '0')}.webp`
  async function fetchOne(i) { if (asked.has(i)) return; asked.add(i); try { const r = await fetch(name(i)); if (r.ok) blobs[i] = await r.blob() } catch { asked.delete(i) } }
  // Primero las tres posturas quietas, luego el recorrido en orden.
  const calm = still.matches || navigator.connection?.saveData
  const queue = [0, PLUGGED, BACK, ...(calm ? [] : Array.from({ length: BACK }, (_, i) => i))]
  const pull = async () => { while (queue.length) { await fetchOne(queue.shift()); dirty = true } }
  fetchOne(0).then(() => { dirty = true; for (let k = 0; k < 5; k++) pull() })

  // Se descodifica por delante de la animación y se suelta lo que queda lejos, como en la app.
  const REACH = 9
  function ahead(at) {
    for (const [i, b] of maps) if (Math.abs(i - at) > REACH + 3) { b?.close(); maps.delete(i) }
    for (let k = 0; k <= REACH; k++) for (const i of k ? [at + k, at - k] : [at]) if (blobs[i] && !maps.has(i)) {
      maps.set(i, null)
      createImageBitmap(blobs[i]).then(b => { if (maps.has(i)) { maps.set(i, b); dirty = true } else b.close() }, () => maps.delete(i))
    }
  }
  const nearest = at => { for (let k = 0; k <= BACK; k++) for (const i of [at - k, at + k]) if (maps.get(i)) return i; return -1 }

  /** Dónde va el fotograma: ancho y centro, para cada postura. */
  function place(p, w, h) {
    const f = Math.min(w, h * 1.75)
    // En el móvil la escena ocupa justo lo que deja libre el texto.
    const top = phone() ? says[0].offsetTop + says[0].parentNode.offsetTop - 74 : 0, tiny = Math.min(w * 1.94, top / .5), P = phone() ? [[tiny, .525, (74 + top / 2 + tiny * .0175) / h], [w * 1.62, .53, .31], [w * 1.86, .52, .36]] : [[f * .98, .722, .55], [f * 1.02, .69, .5], [f * 1.02, .665, .56]]
    const [a, b, t] = p < TABLE ? [P[0], P[1], smooth(p / TABLE)] : p < PLUGGED ? [P[1], P[1], 0] : [P[1], P[2], smooth((p - PLUGGED) / PLAN.c)]
    const s = mix(a[0], b[0], t)
    return [mix(a[1], b[1], t) * w - s / 2, mix(a[2], b[2], t) * h - s * PLAN.aspect / 2, s]
  }
  /** La postura que pide el desplazamiento, en fotogramas. */
  function goal() {
    const h = innerHeight, c = $('#cable-step').getBoundingClientRect().top / h, w = $('#wifi-step').getBoundingClientRect().top / h
    return w < .85 ? mix(PLUGGED, BACK, part(w, .85, .12)) : mix(0, TABLE, part(c, 1.05, .32)) + mix(0, PLAN.b, part(c, .3, .1))
  }

  // Destellos que recorren la trenza, de la cámara al móvil.
  const L = [0]; PLAN.path.forEach(([x, y], i) => { if (i) L.push(L[i - 1] + Math.hypot(x - PLAN.path[i - 1][0], y - PLAN.path[i - 1][1])) })
  const point = d => { let i = 1; while (i < L.length - 1 && L[i] < d) i++; const f = part(d, L[i - 1], L[i]); return [0, 1].map(k => mix(PLAN.path[i - 1][k], PLAN.path[i][k], f)) }
  function light(g, [X, Y, W], energy, heads) {
    const all = L.at(-1); g.lineCap = 'round'
    for (const head of heads) for (let k = 0; k < 6; k++) {
      const a = all * (head * 1.12 - .012 - k * .017), z = a + all * .02; if (z <= 0 || a >= all) continue
      g.beginPath(); for (let j = 0; j <= 4; j++) { const [x, y] = point(clamp(mix(a, z, j / 4), 0, all)); g.lineTo(X + x * W, Y + y * W) }
      const e = energy * (1 - k / 6)
      g.strokeStyle = `rgba(255,179,138,${e * .34})`; g.lineWidth = W * .0135; g.stroke(); g.strokeStyle = `rgba(255,243,234,${e * .92})`; g.lineWidth = W * .0048 * (1 - k * .09); g.stroke()
    }
  }

  // La pantalla del móvil sobre la mesa: el montón de copias y la escala de la que está llegando.
  const TILT = [-3.2, 2.4, -1.1, 3.6, -2.3], SHOTS = [871, 428, 788, 1018, 419, 503, 696, 640].map(n => { const i = new Image; i.src = `/img/p/${n}.webp`; return i })
  const EVERY = 1.7
  function heap(t) {
    const g = pile.getContext('2d'), W = 1500, H = 672; g.save(); g.clearRect(0, 0, W, H); g.beginPath(); g.roundRect(0, 0, W, H, 86); g.clip()
    g.fillStyle = '#0A0B0C'; g.fillRect(0, 0, W, H)
    const r = g.createRadialGradient(W / 2, H / 2, 0, W / 2, H / 2, H * 1.1); r.addColorStop(0, `rgba(74,26,8,${lit})`); r.addColorStop(1, 'rgba(74,26,8,0)'); g.fillStyle = r; g.fillRect(0, 0, W, H)
    const n = Math.floor(t / EVERY), at = t / EVERY - n
    if (n < 1) { g.globalAlpha = lit; mark(g, W / 2, H / 2, H * .64, ACCENT) } else {
      for (let k = Math.max(1, n - 2); k <= n; k++) {
        const s = SHOTS[k % SHOTS.length]; if (!s.complete || !s.width) continue
        const e = k == n ? 1 - (1 - clamp(at * EVERY / .46)) ** 3 : 1, away = 1 - e, over = Math.min(2, n - k), h = H * .6, w = h * 1.5, b = 13
        g.save(); g.globalAlpha = lit; g.translate(W / 2 + W * .62 * away, H * .455); g.rotate((TILT[k % 5] * e + 9 * away) * Math.PI / 180); g.scale(1 - .035 * over, 1 - .035 * over)
        g.shadowColor = '#000a'; g.shadowBlur = 40; g.shadowOffsetY = 12; g.fillStyle = '#F1F1F0'; g.beginPath(); g.roundRect(-w / 2 - b, -h / 2 - b, w + 2 * b, h + 2 * b, 14); g.fill(); g.shadowColor = 'transparent'
        g.drawImage(s, 0, s.height / 6, s.width, s.height * 2 / 3, -w / 2, -h / 2, w, h)
        if (over) { g.fillStyle = `rgba(0,0,0,${Math.min(.6, .34 * over)})`; g.beginPath(); g.roundRect(-w / 2 - b, -h / 2 - b, w + 2 * b, h + 2 * b, 14); g.fill() }
        g.restore()
      }
      for (let k = 0; k < 45; k++) { g.fillStyle = k <= at * 44 ? ACCENT : '#ffffff33'; g.globalAlpha = lit; g.fillRect(W / 2 + (k - 22) * 11 - 1.7, H * .905, 3.4, k % 11 ? 16 : 26) }
    }
    g.globalAlpha = 1; const s = g.createLinearGradient(W * .2, 0, W * .62, H); s.addColorStop(0, '#ffffff21'); s.addColorStop(1, '#fff0'); g.fillStyle = s; g.fillRect(0, 0, W, H); g.restore()
  }

  const face = $('#face'), sheet = $('img', face)
  // El móvil sube, localiza el código, el recuadro se engancha a él, se acerca, lo lee y abre la tarjeta.
  const eye = $('canvas', hand), shot = $('img', hand), END = 4.6
  function finder(t) {
    const p = t / 4.4, seen = ramp(p, .27, .37), close = ramp(p, .40, .62), got = ramp(p, .64, .70), up = ramp(p, .03, .24)
    const [g, w, h] = fit(eye), u = w / 6.74, C = [w / 2, h * .27]
    g.fillStyle = '#17181A'; g.fillRect(0, 0, w, h)
    const side = (2.1 + 1.75 * close) * u, c = [C[0] + ((1 - up) * 1.6 + (1 - close) * .75) * u, C[1] + ((1 - close) * .55 + Math.sin(p * 34) * .05 * (1 - close)) * u], lean = 9 * (1 - close) * Math.PI / 180
    g.save(); g.translate(...c); g.rotate(lean); code(g, CAMERA, -side / 2, -side / 2, side); g.restore()
    const S = mix(5.3 * u, side * 1.2, seen), x = mix(C[0], c[0], seen), y = mix(C[1], c[1], seen), r = S * .12, tint = got > .5 ? ACCENT : '#fff'
    g.save(); g.translate(x, y); g.rotate(lean * seen)
    if (seen > 0) { g.globalAlpha = (.24 + .14 * got) * seen; g.fillStyle = tint; g.beginPath(); g.roundRect(-S / 2, -S / 2, S, S, r); g.fill(); g.globalAlpha = 1 }
    g.strokeStyle = tint; g.lineWidth = .17 * u; g.lineCap = 'round'; const z = S / 2, l = S * .2
    for (let k = 0; k < 4; k++) { g.rotate(Math.PI / 2); g.beginPath(); g.moveTo(-z, -z + l); g.lineTo(-z, -z + r); g.arcTo(-z, -z, -z + r, -z, r); g.lineTo(-z + l, -z); g.stroke() }
    g.restore()
    if (got > 0) {
      g.fillStyle = ACCENT; g.beginPath(); g.arc(...c, .82 * u * got, 0, 7); g.fill()
      g.strokeStyle = '#fff'; g.lineWidth = .17 * u; g.lineJoin = 'round'; g.globalAlpha = part(p, .68, .74); g.beginPath(); g.moveTo(c[0] - .36 * u, c[1] + .02 * u); g.lineTo(c[0] - .1 * u, c[1] + .27 * u); g.lineTo(c[0] + .38 * u, c[1] - .25 * u); g.stroke(); g.globalAlpha = 1
    }
    shot.style.opacity = smooth(part(t, 3.75, 4.25)); return up
  }

  // En el móvil el texto va debajo de la escena: al subir se difumina justo donde la tocaría.
  live(stage, (t, dt) => {
    const lay = phone() && place(pos, innerWidth, innerHeight), floor = lay && lay[1] + lay[2] * (pos < TABLE ? mix(.53, .5, pos / TABLE) : mix(.5, .34, part(pos, PLUGGED, BACK)))
    for (const e of says) { const m = lay ? Math.round(floor - e.getBoundingClientRect().top) : 0, v = m > 0 ? `linear-gradient(#0000 ${m - 6}px,#000 ${m + 34}px)` : ''; if (e.dataset.m != v) { e.dataset.m = v; e.style.maskImage = e.style.webkitMaskImage = v } }
    const to = goal(), d = to - pos
    pos = still.matches ? (to < (TABLE + 0) / 2 ? 0 : to < (PLUGGED + BACK) / 2 ? PLUGGED : BACK) : Math.abs(d) < .02 ? to : pos + d * (1 - Math.exp(-dt * 9))
    const at = Math.round(pos), w = film.clientWidth, h = film.clientHeight; ahead(at)
    const i = nearest(at), box = place(pos, w, h), [X, Y, W] = box, at2 = q => q.map(([x, y]) => [X + x * W, Y + y * W])
    const plugged = pos > PLUGGED - .6 && pos < PLUGGED + .6
    lit = clamp(lit + (plugged ? dt * 3 : -dt * 9)); clock = lit ? (still.matches ? EVERY * 1.9 : clock + dt) : 0
    if (dirty || i != drawn || Math.abs(d) > .02 || lit > 0 || film.clientWidth != landed) {
      const [g] = fit(film); g.imageSmoothingQuality = 'high'; landed = w
      if (i >= 0) g.drawImage(maps.get(i), X, Y, W, W * PLAN.aspect)
      if (lit > 0) light(g, box, lit, still.matches ? [.5] : [(clock / 1.5) % 1, (clock / 1.5 + .5) % 1])
      drawn = i; dirty = false
    }
    // La pantalla del móvil es un hueco en la imagen: la captura va por debajo y se apaga al tumbarse.
    const f = i >= 0 && i < TABLE ? PLAN.face[i] : null; show(face, f ? 1 : 0)
    if (f) { warp(face, 412, 915, at2(f)); sheet.style.opacity = 1 - part(i, 13, 22) }
    show(pile, lit); if (lit > 0) { heap(clock); warp(pile, 1500, 672, at2(PLAN.screen)) }
    // Cada fotograma con sus esquinas: la pantalla no puede ir por delante de la imagen.
    const q = PLAN.lcd[i], glow = q ? part(i, BACK - 12, BACK - 1) : 0
    show(lcd, glow); if (glow) warp(lcd, 766, 508, at2(q))
    const ready = pos > BACK - 1.2
    tale = ready ? (still.matches ? END : Math.min(END, tale + dt)) : 0; from = clamp(from + (ready ? 1 : -dt * 6))
    show(hand, from > 0 && drawn >= 0 ? 1 : 0)
    if (from > 0) {
      const room = says[2].getBoundingClientRect().top - 82, H = phone() ? Math.min(h * .52, w * .98, Math.max(210, room + 10)) : Math.min(h * .74, W * .5), pw = H * .4643, up = ready ? finder(tale) : 1
      if (hand.offsetWidth != Math.round(pw)) hand.style.width = Math.round(pw) + 'px'
      const cx = phone() ? w * .735 : Math.min(X + W * .735, w - pw / 2 - 28), cy = phone() ? Math.max(82 + H / 2, h * .39 - Math.max(0, h * .39 + H / 2 - room - 92)) : h * .575, y = cy + (1 - up * from) * h
      hand.style.transform = `translate(${cx - pw / 2}px,${y - H / 2}px) rotate(${8 * (1 - up)}deg)`
    }
  })
  addEventListener('resize', () => dirty = true)
  redraw.push(() => { screen(lcd, CAMERA, say('lcd'), 'DIRECT-AR16'); dirty = true })
}

/* ---------- Carrusel de capturas ---------- */
{
  const reel = $('#reel'), cap = $('#cap'), dots = $('#dots'), N = SLIDES.length, L = v => v[root.lang == 'es' ? 1 : 0]
  const phones = $$('.phone', reel); for (const e of phones) e.firstChild.removeAttribute('src')      // cada una se pide al acercarse
  const marks = SLIDES.map((_, i) => { const b = document.createElement('button'); b.type = 'button'; b.onclick = () => go(near_(i)); return b }); dots.append(...marks)
  let pos = 0, at = -1, id = 0, seen = false
  const wrap = d => ((d % N) + N * 1.5) % N - N / 2, near_ = i => Math.round(pos) + Math.round(wrap(i - Math.round(pos)))
  /** El de delante, de frente; los de los lados, girados hacia dentro y cada vez más lejos. */
  function lay() {
    const w = phones[0].offsetWidth
    phones.forEach((e, i) => {
      const d = wrap(i - pos), a = Math.abs(d), s = Math.sign(d), k = Math.min(1, a), far = Math.max(0, a - 1)
      if (a > 2.9) { e.style.visibility = 'hidden'; return }
      e.style.visibility = ''; e.style.zIndex = 100 - Math.round(a * 10)
      e.style.transform = `translate(-50%,0) translate3d(${s * w * (k * 1.04 + far * .66)}px,0,${-w * (k * .62 + far * .42)}px) rotateY(${-s * k * 40}deg)`
      e.lastChild.style.opacity = Math.min(1, k * .45 + far * .3); e.style.opacity = a > 2.4 ? (2.9 - a) * 2 : 1
      if (seen && a < 2.6) load(e.firstChild)
    })
    const n = ((Math.round(pos) % N) + N) % N; if (n != at) { at = n; tell() }
  }
  function load(im) { const u = `/img/shots/${im.dataset.n}-${root.lang}-${isDark() ? 'dark' : 'light'}.webp`; if (im.getAttribute('src') != u) im.src = u }
  function tell() {
    const [, name, text] = SLIDES[at]; $('h3', cap).textContent = L(name); $('p', cap).textContent = L(text)
    if (!still.matches) $('div', cap).animate([{ opacity: 0, transform: 'translateY(8px)' }, { opacity: 1, transform: 'none' }], { duration: 320, easing: 'cubic-bezier(.16,.84,.24,1)' })
    marks.forEach((b, i) => b.setAttribute('aria-current', i == at)); phones.forEach((e, i) => e.ariaHidden = i != at)
  }
  function go(to, v = 0) {
    cancelAnimationFrame(id); if (still.matches) { pos = to; return lay() }
    let was = performance.now(); const w = 9.5
    const run = t => { const dt = Math.min(.032, (t - was) / 1000); was = t; for (let k = 0; k < 4; k++) { v += (-w * w * (pos - to) - 2 * w * v) * dt / 4; pos += v * dt / 4 } if (Math.abs(pos - to) < .001 && Math.abs(v) < .01) { pos = to; return lay() } lay(); id = requestAnimationFrame(run) }
    id = requestAnimationFrame(run)
  }
  let grab = null, from = 0, speed = 0, stamp = 0, gone = 0
  reel.onpointerdown = e => { if (e.button) return; cancelAnimationFrame(id); grab = e.clientX; from = pos; speed = gone = 0; stamp = e.timeStamp }
  reel.onpointermove = e => {
    if (grab == null) return; const w = phones[0].offsetWidth * 1.04, by = -(e.clientX - grab) / w, dt = (e.timeStamp - stamp) / 1000; gone += Math.abs(e.clientX - grab); if (gone > 6 && !reel.hasPointerCapture(e.pointerId)) reel.setPointerCapture(e.pointerId)
    grab = e.clientX; stamp = e.timeStamp; if (dt > 0) speed = mix(speed, by / dt, .6); pos += by; lay()
  }
  reel.onpointerup = reel.onpointercancel = e => {
    if (grab == null) return; grab = null
    if (gone < 6) { if (e.type != 'pointerup') return go(Math.round(pos)); const x = e.clientX - reel.getBoundingClientRect().left - reel.clientWidth / 2, w = phones[0].offsetWidth / 2; return go(Math.round(pos) + (Math.abs(x) < w ? 0 : Math.sign(x) * (Math.abs(x) < w * 3 ? 1 : 2))) }
    const v = e.timeStamp - stamp > 90 ? 0 : clamp(speed, -9, 9), to = Math.round(pos + v * .16); go(clamp(to, Math.round(from) - 3, Math.round(from) + 3), v)
  }
  let roll = 0; reel.addEventListener('wheel', e => { if (Math.abs(e.deltaX) <= Math.abs(e.deltaY)) return; e.preventDefault(); const t = e.timeStamp; if (t - roll < 320) return; if (Math.abs(e.deltaX) > 12) { roll = t; go(Math.round(pos) + Math.sign(e.deltaX)) } }, { passive: false })
  $('#prev').onclick = () => go(Math.round(pos) - 1); $('#next').onclick = () => go(Math.round(pos) + 1)
  reel.onkeydown = e => { const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (d) { e.preventDefault(); go(Math.round(pos) + d) } }
  near(reel, v => { if (v) { seen = true; lay() } }, '70%'); addEventListener('resize', lay)
  redraw.push(() => { marks.forEach((b, i) => b.ariaLabel = L(SLIDES[i][1])); phones.forEach((e, i) => { e.firstChild.alt = `${L(SLIDES[i][1])}. ${L(SLIDES[i][2])}`; if (e.firstChild.src) load(e.firstChild) }); at = -1; lay() })
}

/* ---------- El anillo de un objetivo visto de lado ---------- */
const METAL = ['#070708', '#222325', '#3C3E41', '#292A2C', '#0A0A0B']
/** [marks]: cuántas marcas; [major]: cada cuántas hay número; [turn]: giro por marca; [text]: el número. */
function ring(c, p, { marks, major, mid, turn, text, tall, size }) {
  const [g, w, h] = fit(c), r = w * .56, cx = w / 2, top = h * tall, half = Math.PI / 2
  const m = g.createLinearGradient(0, 0, w, 0); METAL.forEach((k, i) => m.addColorStop(i / 4, k)); g.fillStyle = m; g.fillRect(0, 0, w, h)
  let s = g.createLinearGradient(0, 0, 0, 4); s.addColorStop(0, '#ffffff29'); s.addColorStop(1, '#fff0'); g.fillStyle = s; g.fillRect(0, 0, w, 4)
  g.textAlign = 'center'; g.textBaseline = 'middle'; g.font = `500 ${size}px Archivo,sans-serif`
  for (let i = 0; i <= marks; i++) {
    const a = (i - p) * turn; if (Math.abs(a) > half) continue
    const x = cx + r * Math.sin(a), k = Math.cos(a), big = i % major == 0, len = top * (big ? .28 : mid && i % mid == 0 ? .21 : .14)
    g.globalAlpha = k * (big ? 1 : .5); g.fillStyle = i <= p + .02 ? ACCENT : '#fff'; const t = (big ? 2.2 : 1.4) * (.35 + .65 * k) * Math.max(1, size / 19); g.fillRect(x - t / 2, top - len, t, len)
    if (big && k > .13) { g.globalAlpha = k; g.save(); g.translate(x, top * .45); g.scale(k, 1); g.fillText(text(i / major), 0, 0); g.restore() }
  }
  g.globalAlpha = 1; g.fillStyle = '#000c'; g.fillRect(0, top + 1, w, h)
  const y = top + 5, rib = Math.PI / 180 * (w > 900 ? 1.9 : 3.1), over = x => clamp(x, -half, half)
  for (let a = -half - (p * turn) % rib - rib; a < half; a += rib) {
    const x1 = cx + r * Math.sin(over(a)), x2 = cx + r * Math.sin(over(a + rib * .62)), k = Math.cos(over(a + rib * .3)); if (x2 < 0 || x1 > w) continue
    g.fillStyle = '#1B1C1D'; g.fillRect(x1, y, Math.max(.5, x2 - x1), h); g.globalAlpha = clamp(k); g.fillStyle = '#4A4C4F'; g.fillRect(x1, y, Math.max(.5, (x2 - x1) * .45), h); g.globalAlpha = 1
  }
  s = g.createLinearGradient(0, y, 0, h); s.addColorStop(0, '#0008'); s.addColorStop(.5, '#0000'); s.addColorStop(1, '#0008'); g.fillStyle = s; g.fillRect(0, y, w, h)
  g.fillStyle = ACCENT; g.fillRect(cx - 1.6, 0, 3.2, 13)
}

/* ---------- Revisión de cada foto: el desplazamiento gira el anillo, una sola vez ---------- */
{
  const box = $('#check'), c = $('#shot'), g = c.getContext('2d'), img = new Image, W = c.width, H = c.height, B = 32, A = 13 / 32, Z = 19 / 32, FIX = .8
  let now = -1, was = '', wide = 0, p = 0
  img.onload = () => now = -1
  /** Pinta de la fila [a] a la [b], por bloques y con la última a medias, como llega un JPG. */
  function rows_(a, b) {
    const k = img.height / H, from = Math.round(a * H / B), full = Math.floor(b * H / B), rest = b >= 1 ? 0 : Math.floor((b * H / B - full) * W / B) * B
    if (full > from) g.drawImage(img, 0, from * B * k, img.width, (full - from) * B * k, 0, from * B, W, (full - from) * B)
    if (rest && full >= from) g.drawImage(img, 0, full * B * k, rest * k, B * k, 0, full * B, rest, B)
  }
  near(box, v => { if (v && !img.src) img.src = '/img/whole.webp' }, '100%')
  live(box, (t, dt) => {
    const r = box.getBoundingClientRect(), to = clamp(-r.top / (r.height - innerHeight)); p = still.matches ? to : p + (to - p) * (1 - Math.exp(-dt * 10))
    if (Math.abs(p - now) < .0003 && $('#barrel').clientWidth == wide) return
    now = p; wide = $('#barrel').clientWidth
    // Llega con un hueco; al final se recupera y la foto queda completa.
    const f = part(p, .03, .9), fix = part(f, FIX, FIX + .1), state = f < A + .04 ? 'copying' : f < FIX ? 'bad' : f < 1 ? 'again' : 'good'
    g.fillStyle = isDark() ? '#2A2C2E' : '#C3C5C7'; g.fillRect(0, 0, W, H)
    if (img.complete && img.width) { rows_(0, Math.min(f, A)); if (f > Z) rows_(Z, f); if (fix) rows_(A, mix(A, Z, fix)) }
    ring($('#barrel'), f * 100, { marks: 100, major: 10, mid: 5, turn: Math.PI / 180 * 2.35, text: i => i * 10, tall: .52, size: innerWidth > 820 ? 25 : 18 })
    const s = say(state); if (s != was) { $('#state span').textContent = was = s; $('#state').className = state }
  })
  redraw.push(() => { now = -1; was = '' })
}

/* ---------- Fotos por tema y parecidas, con los resultados del modelo de la app ---------- */
{
  const grid = $('#grid'), chips = $('#chips'); let pick = null          // null, {s: tema} o {k: foto}
  const cells = PHOTOS.map((p, k) => {
    const b = document.createElement('button'); b.type = 'button'
    b.innerHTML = `<img src="/img/p/${p.i}.webp" alt="" loading="lazy" width="420" height="420">`; b.onclick = () => set(pick?.k === k ? null : { k }); return b
  })
  grid.append(...cells)
  const themes = [...Array(14).keys()].filter(s => PHOTOS.some(p => p.s == s)).concat(-1)
  const title = s => s < 0 ? say('unsure') : say('subjects')[s]
  /** Las que casan van delante; las demás se apagan. Todo se mueve desde donde estaba. */
  function set(v) {
    pick = v
    const hit = !v ? null : 'k' in v ? [v.k, ...PHOTOS[v.k].l] : PHOTOS.flatMap((p, k) => p.s == v.s ? [k] : [])
    const order = hit ? [...hit, ...[...PHOTOS.keys()].filter(k => !hit.includes(k))] : [...PHOTOS.keys()]
    const a = cells.map(c => c.getBoundingClientRect()), focus = document.activeElement
    grid.append(...order.map(k => cells[k])); if (cells.includes(focus)) focus.focus({ preventScroll: true })
    cells.forEach((c, k) => {
      c.classList.toggle('off', !!hit && !hit.includes(k)); c.classList.toggle('me', v?.k === k); c.ariaPressed = v?.k === k
      const b = c.getBoundingClientRect(), x = a[k].x - b.x, y = a[k].y - b.y
      if ((x || y) && !still.matches) c.animate([{ transform: `translate(${x}px,${y}px)` }, { transform: 'none' }], { duration: 620, easing: 'cubic-bezier(.16,.84,.24,1)', delay: hit?.includes(k) ? hit.indexOf(k) * 18 : 0, fill: 'backwards' })
    })
    bar()
  }
  function bar() {
    const chip = (t, on, go, icon = '') => { const b = document.createElement('button'); b.type = 'button'; b.className = 'chip'; b.ariaPressed = on; b.append(t); if (icon) b.insertAdjacentHTML('beforeend', `<svg><use href="#i-${icon}"/></svg>`); b.onclick = go; return b }
    const had = chips.contains(document.activeElement) && [...chips.children].indexOf(document.activeElement), list = themes.map(s => chip(title(s), pick?.s === s, () => set(pick?.s === s ? null : { s })))
    if (pick && 'k' in pick) list.unshift(chip(say('like', PHOTOS[pick.k].n), true, () => set(null), 'close'))
    chips.replaceChildren(...list); if (had !== false) chips.children[Math.min(had, list.length - 1)].focus({ preventScroll: true })
    if (pick && 'k' in pick) chips.scrollTo({ left: 0, behavior: 'smooth' })
  }
  redraw.push(() => { bar(); cells.forEach((c, k) => c.ariaLabel = `${say('photo')} ${PHOTOS[k].n}, ${title(PHOTOS[k].s)}`) })
}

/* ---------- Calendario ---------- */
{
  const box = $('#months'), now = new Date, three = [0, -1, -2].map(k => new Date(now.getFullYear(), now.getMonth() + k, 1))
  let seed = 11; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647
  // Los días más recientes, sin copiar; alguno a medias; los demás, ya en el móvil.
  const days = new Map; let run = 0
  for (const m of three) for (let d = new Date(m.getFullYear(), m.getMonth() + 1, 0).getDate(); d > 0; d--) {
    const at = new Date(m.getFullYear(), m.getMonth(), d); if (at > now || rnd() > .52) continue
    const n = 4 + Math.floor(rnd() * 60); run++; days.set(+at, { n, got: run < 5 ? 0 : run == 5 || run == 9 ? Math.ceil(n / 3) : run == 7 ? 0 : n })
  }
  const kind = d => d.got == d.n ? 'all' : d.got ? 'some' : 'none', picked = new Set
  const size = n => { const mb = n * 11.4; return new Intl.NumberFormat(root.lang, { maximumFractionDigits: 1 }).format(mb > 999 ? mb / 1000 : Math.round(mb)) + (mb > 999 ? ' GB' : ' MB') }
  const cell = new Map
  function build() {
    cell.clear(); box.replaceChildren(...[...three].reverse().map(m => {
      const e = document.createElement('div'); e.className = 'month'
      const h = document.createElement('h3'); h.textContent = m.toLocaleDateString(root.lang, { month: 'long', year: 'numeric' }).replace(' de ', ' '); e.append(h)
      const first = (m.getDay() + 6) % 7; for (let i = 0; i < first; i++) e.append(document.createElement('span'))
      for (let d = 1; d <= new Date(m.getFullYear(), m.getMonth() + 1, 0).getDate(); d++) {
        const k = +new Date(m.getFullYear(), m.getMonth(), d), v = days.get(k), c = document.createElement(v ? 'button' : 'span')
        if (v) { c.type = 'button'; c.dataset.k = k; const t = document.createElement('i'); t.textContent = d; c.append(t); cell.set(k, c) } else c.textContent = d
        e.append(c)
      }
      return e
    })); paint()
  }
  const left = l => l.reduce((s, d) => s + d.n - d.got, 0)
  function paint() {
    for (const [k, c] of cell) { const v = days.get(k); c.className = kind(v); c.ariaPressed = picked.has(k); c.ariaLabel = `${new Date(k).toLocaleDateString(root.lang, { day: 'numeric', month: 'long' })}, ${say('of', v.got, v.n)}` }
    const all = [...days.values()], n = Object.groupBy ? Object.groupBy(all, kind) : all.reduce((o, d) => ((o[kind(d)] ??= []).push(d), o), {})
    $('#legend').replaceChildren(...['all', 'some', 'none'].map(s => { const e = document.createElement('span'); e.className = s; e.textContent = `${say(s)} ${n[s]?.length ?? 0}`; return e }))
    const mine = picked.size ? [...picked].map(k => days.get(k)) : all, miss = left(mine)
    $('#syncT').textContent = picked.size ? say('picked', picked.size) : left(all) ? say('days', all.filter(d => d.got < d.n).length) : say('done')
    $('#syncN').textContent = miss ? say('pend', miss, size(miss)) : picked.size ? say('done') : ''
    $('#sync').disabled = !miss; $('#sync span').textContent = say(picked.size ? 'sync' : 'syncAll')
  }
  // Tocar elige; arrastrar amplía, igual que en la app.
  let base = null, start = 0, add = true, dragged = false
  const order = () => [...cell.keys()].sort((a, b) => a - b), over = e => +document.elementFromPoint(e.clientX, e.clientY)?.closest('[data-k]')?.dataset.k
  function sweep(k) { const l = order(), a = l.indexOf(start), b = l.indexOf(k); picked.clear(); base.forEach(x => picked.add(x)); for (const x of l.slice(Math.min(a, b), Math.max(a, b) + 1)) add ? picked.add(x) : picked.delete(x); paint() }
  box.onpointerdown = e => { const k = over(e); if (!k || e.button) return; start = k; add = !picked.has(k); base = new Set(picked); dragged = false; e.target.releasePointerCapture?.(e.pointerId) }
  addEventListener('pointermove', e => { if (!base) return; const k = over(e); if (k && (k != start || dragged)) { dragged = true; sweep(k) } })
  addEventListener('pointerup', () => setTimeout(() => base = null)); addEventListener('pointercancel', () => base = null)
  box.onclick = e => { const k = +e.target.closest('[data-k]')?.dataset.k; if (!k) return; if (dragged) { dragged = false; return } picked.has(k) ? picked.delete(k) : picked.add(k); paint() }
  $('#sync').onclick = async () => {
    const l = (picked.size ? [...picked] : order()).filter(k => days.get(k).got < days.get(k).n).sort((a, b) => a - b); picked.clear(); $('#sync').disabled = true
    for (const k of l) { const d = days.get(k); if (!still.matches) { d.got = Math.max(1, d.got); if (d.n > 1) { d.got = Math.min(d.n - 1, d.got); paint(); $('#sync').disabled = true; await new Promise(r => setTimeout(r, 130)) } } d.got = d.n; paint(); $('#sync').disabled = true }
    paint()
  }
  redraw.push(build)
}

/* ---------- Anillo de calidad: inercia, topes y clics ---------- */
{
  const STEPS = SIZES, fitc = $('#fit')
  const c = $('#dial'), last = STEPS.length - 1, SUB = 4, MAX = 22
  let pos = 0, at = 0, line = 0, id = 0, wide = 1, audio = null, clips = {}
  /** Cuánto gira el anillo por marca, en partes de su ancho. */
  const step = () => .56 * Math.PI / 180 * 24.5 * (c.clientWidth > 520 ? .8 : 1)
  const kb = b => new Intl.NumberFormat(root.lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(b / 1e6) + '\u00a0MB'
  // El mismo hueco del móvil: cuanto menos ocupa cada foto, más caben. La superficie de cada una va con su peso real.
  const pics = []
  function mosaic() {
    const [g, w, h] = fit(fitc), p = clamp(pos, 0, last), i = Math.min(last - 1, Math.floor(p)), byte = STEPS[i][1] ** (1 - p + i) * STEPS[i + 1][1] ** (p - i)
    const side = w / 3 * Math.sqrt(byte / STEPS[0][1]), nx = Math.ceil(w / side / 2) + 1, ny = Math.ceil(h / side / 2) + 1; g.fillStyle = isDark() ? '#131415' : '#D9DADB'; g.fillRect(0, 0, w, h); g.imageSmoothingQuality = 'high'
    for (let y = -ny; y <= ny; y++) for (let x = -nx; x <= nx; x++) { const im = pics[(((x + 2) * 7 + (y + 3) * 11) % 60 + 60) % 60]; if (im?.complete && im.width) g.drawImage(im, w / 2 + (x - .5) * side + 1, h * .44 + (y - .5) * side + 1, side - 2, side - 2) }
  }
  const looks = () => { if (pics.length) return; for (const p of PHOTOS) { const im = new Image; im.src = `/img/p/${p.i}.webp`; im.onload = () => { cancelAnimationFrame(looks.id); looks.id = requestAnimationFrame(mosaic) }; pics.push(im) } }
  const draw = () => { ring(c, pos * SUB, { marks: last * SUB, major: SUB, turn: Math.PI / 180 * 24.5 / SUB * (c.clientWidth > 520 ? .8 : 1), text: i => i ? STEPS[i][0] : say('orig'), tall: .58, size: c.clientWidth > 520 ? 19 : 17 }); mosaic() }
  // Los clics son los de la app. El sonido se abre con el primer gesto, nunca antes.
  function open() {
    if (audio || !$('#snd').checked) return; audio = new AudioContext
    for (const n of ['tick', 'notch']) fetch(`/snd/${n}.wav`).then(r => r.arrayBuffer()).then(b => audio.decodeAudioData(b)).then(b => clips[n] = b).catch(() => { })
  }
  function click(strong) { const b = clips[strong ? 'notch' : 'tick']; if (!b || !$('#snd').checked) return; const s = audio.createBufferSource(); s.buffer = b; s.playbackRate.value = .97 + Math.random() * .06; s.connect(audio.destination); s.start() }
  function label() {
    const [q, b] = STEPS[at], n = STEPS[0][1] / b; $('#qN').textContent = kb(b); $('#qS').textContent = at ? say('fits', q, new Intl.NumberFormat(root.lang, { maximumFractionDigits: 1 }).format(n)) : say('fits0'); $('#fitN').textContent = say('photos', Math.round(20 * n)); $('#fitS').textContent = at ? say('qual', q) : say('orig'); c.ariaValueNow = at; c.ariaValueText = at ? say('qual', q) : say('orig')
  }
  function move(to) {
    pos = to; const now = clamp(Math.round(to * SUB), 0, last * SUB)
    if (now != line) { const a = Math.min(line, now), b = Math.max(line, now); let strong = false; for (let i = now > line ? a + 1 : a; i <= (now > line ? b : b - 1); i++) strong ||= i % SUB == 0; line = now; click(strong) }
    const m = clamp(Math.round(to), 0, last); if (m != at) { at = m; label() } draw()
  }
  /** Va pegado al dedo; al soltarlo sigue con su impulso y se frena justo en una marca, sin rebotar. */
  function glide(to, v = 0) {
    cancelAnimationFrame(id); to = clamp(to, 0, last); if (still.matches) return move(to)
    let was = performance.now(); const w = Math.sqrt(130)
    const run = t => { const dt = Math.min(.032, (t - was) / 1000); was = t; for (let k = 0; k < 4; k++) { v += (-w * w * (pos - to) - 2 * w * v) * dt / 4; pos += v * dt / 4 } if (Math.abs(pos - to) < .002 && Math.abs(v) < .02) return move(to); move(clamp(pos, -.4, last + .4)); id = requestAnimationFrame(run) }
    id = requestAnimationFrame(run)
  }
  let grab = null, speed = 0, stamp = 0, gone = 0
  c.onpointerdown = e => { open(); cancelAnimationFrame(id); c.setPointerCapture(e.pointerId); grab = e.clientX; speed = 0; gone = 0; stamp = e.timeStamp; wide = c.clientWidth }
  c.onpointermove = e => {
    if (grab == null) return; const by = -(e.clientX - grab) / (wide * step()), dt = (e.timeStamp - stamp) / 1000; gone += Math.abs(e.clientX - grab); grab = e.clientX
    if (dt > 0) speed = mix(speed, by / dt, .6); stamp = e.timeStamp
    move(clamp(pos + ((pos < 0 && by < 0) || (pos > last && by > 0) ? by * .3 : by), -.4, last + .4))
  }
  c.onpointerup = c.onpointercancel = e => {
    if (grab == null) return; grab = null
    if (gone < 5 && e.type == 'pointerup') return glide(Math.round(pos + (e.clientX - c.getBoundingClientRect().left - wide / 2) / (wide * step())))
    const v = e.timeStamp - stamp > 90 ? 0 : clamp(speed, -MAX, MAX); glide(Math.round(pos + v * .15), v)
  }
  c.onkeydown = e => { const to = { ArrowRight: at + 1, ArrowUp: at + 1, ArrowLeft: at - 1, ArrowDown: at - 1, Home: 0, End: last }[e.key]; if (to == null) return; e.preventDefault(); open(); glide(to) }
  near(c, v => v && looks()); addEventListener('resize', draw)
  redraw.push(() => { label(); draw() })
}

/* ---------- Descarga ---------- */
{
  // Fotograma de la trasera, recortado alrededor de la cámara, con el código encima.
  const a = $('#scan'), i = $('img', a), c = $('canvas', a), big = innerWidth * devicePixelRatio > 1000
  if (big) i.src = `/cam/l/${BACK}.webp`
  function lay() {
    const w = a.clientWidth, W = w / .54, X = -W * .232, Y = -W * .006
    i.style.cssText = `width:${W}px;left:${X}px;top:${Y}px`; warp(c, 766, 508, PLAN.lcd[BACK].map(([x, y]) => [X + x * W, Y + y * W])); show(c, 1)
  }
  new ResizeObserver(lay).observe(a); let v = '1.6'
  redraw.push(() => screen(c, LATEST, say('apk'), `APK ${v}`))
  // La versión de la página nunca se queda atrás; si GitHub no contesta, vale la escrita en el HTML.
  fetch('https://api.github.com/repos/samilososami/AlphaReimagined/releases/latest').then(r => r.ok ? r.json() : null).then(r => {
    const f = r?.assets?.find(x => x.name.endsWith('.apk')); if (!f) return
    v = r.tag_name.replace(/^v/, ''); for (const e of $$('[data-apk]')) e.href = f.browser_download_url
    for (const e of $$('[data-ver]')) e.textContent = v; for (const e of $$('[data-size]')) e.textContent = Math.round(f.size / 1e6); redraw.at(-1)()
  }).catch(() => { })
}

refresh(); root.classList.remove('wait')
document.fonts?.ready.then(() => redraw.forEach(f => f()))
