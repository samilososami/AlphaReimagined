// /download/ lleva al APK de la última versión publicada en GitHub, se llame como se llame.
// Lee la web de GitHub y no su API, que limita las peticiones por IP y las de Vercel son compartidas.
const REPO = 'https://github.com/samilososami/AlphaReimagined'

module.exports = async (req, res) => {
  let to = REPO + '/releases/latest', cache = 'no-store'
  try {
    const get = u => fetch(u, { redirect: 'manual', signal: AbortSignal.timeout(4000) })
    const tag = (await get(to)).headers.get('location').split('/tag/')[1]
    const page = await (await get(`${REPO}/releases/expanded_assets/${tag}`)).text()
    to = 'https://github.com' + page.match(/href="(\/samilososami\/AlphaReimagined\/releases\/download\/[^"]+\.apk)"/)[1]
    cache = 'public, max-age=0, s-maxage=300'
  } catch (e) { console.error(e) } // Sin APK a la vista, la página de la última versión.
  res.writeHead(302, { Location: to, 'Cache-Control': cache }).end()
}
