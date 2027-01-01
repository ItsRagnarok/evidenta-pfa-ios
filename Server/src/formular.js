// PDF-ul inteligent al unei declarații, dat ca descărcare: în browser arată doar o pagină goală, el cere Adobe Reader.
// ANAF îi schimbă numele la fiecare versiune, deci îl căutăm în pagina formularului. Fișierul trece neschimbat.
const FORMULARE = ["301", "390", "700"], ORIGINE = "https://static.anaf.ro", ZI = 86400, MAXIM = 5_000_000;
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

const fisier = (corp, nr) => new Response(corp, { headers: { "Content-Type": "application/pdf", "Content-Disposition": `attachment; filename="D${nr}.pdf"`, "X-Content-Type-Options": "nosniff", "Cache-Control": "no-store", "Referrer-Policy": "no-referrer" } });

/** Fișierul întreg, doar dacă e chiar un PDF și nu e uriaș; altfel null. */
async function descarca(adresa) {
  const r = await fetch(adresa, { redirect: "manual", signal: AbortSignal.timeout(10000) });
  if (r.status !== 200 || Number(r.headers.get("Content-Length") ?? 0) > MAXIM) { await r.body?.cancel(); return null; }
  const bucati = []; let n = 0;
  for (const c = r.body.getReader(); ;) { const { done, value } = await c.read(); if (done) break; n += value.length; if (n > MAXIM) { await c.cancel(); return null; } bucati.push(value); }
  const b = new Uint8Array(await new Blob(bucati).arrayBuffer());
  return new TextDecoder("latin1").decode(b.subarray(0, 5)) === "%PDF-" ? b : null;
}

/** Formularul, ținut minte o zi. Dacă fișierul nu vine, omul e trimis la el pe static.anaf.ro; dacă nici nu îl găsim, la pagina formularului. null la un număr necunoscut. */
export async function formular(nr, cache = globalThis.caches?.default) {
  if (!FORMULARE.includes(nr)) return null;
  const cheie = `https://tincont.electrofield.ro/api/formular/${nr}`;
  try { const r = await cache?.match(cheie); if (r) return fisier(r.body, nr); } catch (e) { console.error("formular cache", e?.name); }
  let adresa = null, pdf = null;
  try {
    const r = await fetch(pagina(nr), { signal: AbortSignal.timeout(6000) }); if (r.ok) adresa = pdfDin(await r.text(), nr);
    if (adresa) pdf = await descarca(adresa);
  } catch (e) { console.error("formular", nr, e?.name); }
  if (!pdf) return spre(adresa ?? pagina(nr));
  try { await cache?.put(cheie, new Response(pdf, { headers: { "Content-Type": "application/pdf", "Cache-Control": `public, max-age=${ZI}` } })); } catch (e) { console.error("formular cache", e?.name); }
  return fisier(pdf, nr);
}
