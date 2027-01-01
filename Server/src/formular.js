// Legătura directă spre PDF-ul inteligent al unei declarații. ANAF îi schimbă numele la fiecare versiune, deci îl căutăm în pagina formularului.
const FORMULARE = ["301", "390", "700"], ORIGINE = "https://static.anaf.ro", ZI = 86400;
const pagina = (nr) => `${ORIGINE}/static/10/Anaf/Declaratii_R/${nr}.html`;
const spre = (adresa) => new Response(null, { status: 302, headers: { Location: adresa, "Cache-Control": "no-store", "Referrer-Policy": "no-referrer" } });

/** Primul PDF „soft A” din pagină, doar dacă stă la ANAF; altfel null. */
export function pdfDin(html, nr) {
  for (const [, href, text] of html.matchAll(/<a\s[^>]*?href\s*=\s*["']?([^"'\s>]+)[^>]*>([^]*?)<\/a>/gi)) {
    if (!/^\s*soft\s+A(?![\w*])/i.test(text.replace(/<[^>]*>|&nbsp;/g, " "))) continue;
    let u; try { u = new URL(href, pagina(nr)); } catch { continue; }
    if (u.origin === ORIGINE && !u.username && !u.password && /^\/static\/[\w./-]+\.pdf$/i.test(u.pathname)) return u.origin + u.pathname;
  }
  return null;
}

/** Redirecționează spre formular. Adresa găsită se ține o zi; dacă ANAF nu răspunde, omul ajunge la pagina formularului. null la un număr necunoscut. */
export async function formular(nr, cache = globalThis.caches?.default) {
  if (!FORMULARE.includes(nr)) return null;
  const cheie = `https://tincont.electrofield.ro/api/formular/${nr}`;
  try { const r = await cache?.match(cheie), a = r && await r.text(); if (a) return spre(a); } catch (e) { console.error("formular cache", e?.name); }
  let adresa = null;
  try { const r = await fetch(pagina(nr), { signal: AbortSignal.timeout(6000) }); if (r.ok) adresa = pdfDin(await r.text(), nr); } catch (e) { console.error("formular", nr, e?.name); }
  if (!adresa) return spre(pagina(nr));
  try { await cache?.put(cheie, new Response(adresa, { headers: { "Cache-Control": `public, max-age=${ZI}` } })); } catch (e) { console.error("formular cache", e?.name); }
  return spre(adresa);
}
