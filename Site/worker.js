// Site-ul ȚinCont: paginile, APK-urile, aplicația din browser (/app/) și drumul spre server.
// Telefonul vorbește cu serverul la /api/. Browserul vorbește la /web/, cu cheia contului într-un cookie pe care pagina nu îl poate citi.
const SESIUNE = "__Host-tincont", OBLIO = "__Host-oblio", LUNA = 30 * 86400;
const cookie = (nume, v, secunde) => `${nume}=${v}; Path=/; Secure; HttpOnly; SameSite=Strict; Max-Age=${secunde}`;
const citeste = (c, nume) => (c.headers.get("Cookie") ?? "").split(/;\s*/).find((x) => x.startsWith(nume + "="))?.slice(nume.length + 1);
const eroare = (cod, mesaj) => Response.json({ eroare: mesaj }, { status: cod, headers: { "Cache-Control": "no-store" } });
const cu = (r, ...cookies) => { const h = new Headers(r.headers); for (const c of cookies) h.append("Set-Cookie", c); h.set("Cache-Control", "no-store"); return new Response(r.body, { status: r.status, headers: h }); };
const inB64 = (s) => btoa(String.fromCharCode(...new TextEncoder().encode(s))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const dinB64 = (s) => new TextDecoder().decode(Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0)));

async function web(cerere, env, u) {
  const cale = u.pathname.slice(4), metoda = cerere.method;
  // Doar pagina noastră poate trimite cereri: antetul propriu nu poate fi pus de alt site.
  if (cerere.headers.get("X-TinCont") !== "1" || (cerere.headers.get("Origin") ?? u.origin) !== u.origin) return eroare(403, "Cerere refuzată.");
  const spreServer = (c, token, corp) => {
    const h = new Headers();
    for (const k of ["Content-Type", "Content-Length", "CF-Connecting-IP", "X-Cont"]) if (cerere.headers.has(k) && !(corp !== undefined && k === "Content-Length")) h.set(k, cerere.headers.get(k));
    if (token) h.set("Authorization", `Bearer ${token}`);
    return env.API.fetch(new Request(u.origin + c + u.search, { method: metoda, headers: h, body: corp ?? (metoda === "GET" || metoda === "HEAD" ? undefined : cerere.body), redirect: "manual", duplex: "half" }));
  };
  if (metoda === "POST" && ["/google", "/cod", "/intra"].includes(cale)) {
    const r = await spreServer(cale);
    if (!r.ok || cale === "/cod") return r;
    const { token, ...rest } = await r.json();
    return cu(Response.json(rest), cookie(SESIUNE, token, LUNA));
  }
  const token = citeste(cerere, SESIUNE);
  if (!/^[0-9a-f]{64}$/.test(token ?? "")) return eroare(401, "Intră în cont.");
  // Cookie-ul e comun tuturor filelor. O pagină care schimbă ceva trebuie să spună pentru ce cont, altfel ar putea scrie în al altuia.
  if (metoda !== "GET" && !cerere.headers.get("X-Cont")) return eroare(403, "Aplicația s-a actualizat. Reîncarcă pagina.");
  if (cale.startsWith("/curs/")) return curs(cale.slice(6));
  if (cale === "/oblio" || cale.startsWith("/oblio/")) return oblio(cerere, env, u, cale.slice(6), token);
  const r = await spreServer(cale, token);
  if (r.status === 401 || (r.ok && (cale === "/iesire" || (cale === "/cont" && metoda === "DELETE")))) return cu(r, cookie(SESIUNE, "", 0), cookie(OBLIO, "", 0));
  // După plată, Stripe întoarce omul la /gata; de acolo ajunge înapoi în browser, nu în aplicația de telefon.
  if (r.ok && ["/plata", "/portal"].includes(cale)) return cu(r, "tincont-web=1; Path=/gata; Secure; HttpOnly; SameSite=Lax; Max-Age=7200");
  if (r.ok && cale === "/cont") return cu(r, cookie(SESIUNE, token, LUNA));
  return r;
}

/** Cursurile publice BNR și BCE, care nu răspund direct paginilor web. */
async function curs(ce) {
  const an = new Date().getUTCFullYear();
  const adresa = ce === "zi" ? "https://curs.bnr.ro/nbrfxrates.xml" : ce === "bce" ? "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist-90d.xml"
    : /^20[12]\d$/.test(ce) && ce <= an ? `https://curs.bnr.ro/files/xml/years/nbrfxrates${ce}.xml` : null;
  if (!adresa) return eroare(404, "Curs necunoscut.");
  for (let i = 0; i < 2; i++) {
    try {
      const r = await fetch(adresa, { cf: { cacheTtl: 1800, cacheEverything: true } }), t = r.ok ? await r.text() : "";
      if (t.includes("<Cube")) return new Response(t, { headers: { "Content-Type": "text/xml; charset=utf-8", "Cache-Control": "private, max-age=1800" } });
    } catch {}
  }
  return eroare(502, "Cursul nu este disponibil acum.");
}

/** Oblio nu răspunde direct paginilor web. Cheia omului stă doar în browserul lui, într-un cookie, și trece pe aici fără să fie păstrată. */
async function oblio(cerere, env, u, cale, token) {
  const cont = await env.API.fetch(new Request(u.origin + "/cont", { headers: { Authorization: `Bearer ${token}`, ...(cerere.headers.get("X-Cont") ? { "X-Cont": cerere.headers.get("X-Cont") } : {}) } }));
  if (!cont.ok) return cont;
  const email = (await cont.json()).email;
  const cheama = async (c, o) => {
    let r; try { r = await fetch("https://www.oblio.eu/api/" + c, { redirect: "manual", ...o }); } catch { throw eroare(502, "Oblio nu răspunde acum. Încearcă mai târziu."); }
    if (r.status === 200) return r;
    if ([401, 403].includes(r.status) || (r.status === 400 && c === "authorize/token")) throw eroare(422, "Oblio nu a acceptat emailul sau cheia. Cheia se schimbă când îți resetezi parola Oblio.");
    // La emitere și încasare, Oblio spune ce nu e bine: seria, clientul, factura deja încasată.
    if (r.status >= 400 && r.status < 500 && r.status !== 429 && o?.method && c !== "authorize/token") {
      let m = ""; try { m = String((await r.json()).statusMessage ?? "").replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim().slice(0, 300); } catch {}
      throw eroare(422, m ? `Oblio a refuzat: ${m}` : "Oblio a refuzat cererea. Verifică datele.");
    }
    throw eroare(502, r.status === 429 ? "Prea multe cereri către Oblio. Încearcă din nou peste un minut." : `Oblio nu a putut răspunde acum (cod ${r.status}). Încearcă mai târziu.`);
  };
  const autentifica = async (x) => { try { return (await (await cheama("authorize/token", { method: "POST", body: new URLSearchParams({ client_id: x.email, client_secret: x.cheie }) })).json()).access_token; } catch (e) { throw e instanceof Response ? e : eroare(502, "Oblio a trimis un răspuns neașteptat."); } };
  const text = (r) => new Response(r.body, { headers: { "Content-Type": "application/json", "Cache-Control": "no-store" } });
  // Cheia e legată de contul care a pus-o: alt cont intrat în același browser nu o poate folosi.
  let salvat = null; try { const x = JSON.parse(dinB64(citeste(cerere, OBLIO) ?? "")); if (x.cont === email) salvat = x; } catch {}
  try {
    if (cerere.method === "GET" && cale === "") return Response.json({ firma: salvat && { cif: salvat.cif, company: salvat.company } }, { headers: { "Cache-Control": "no-store" } });
    if (cerere.method === "POST" && cale === "/deconecteaza") return cu(Response.json({ ok: true }), cookie(OBLIO, "", 0));
    if (cerere.method === "POST" && ["/firme", "/conecteaza"].includes(cale)) {
      const b = await cerere.text(); let x; try { x = JSON.parse(b); } catch {}
      const bune = ["email", "cheie", ...(cale === "/firme" ? [] : ["cif", "company"])].every((k) => typeof x?.[k] === "string" && x[k] && x[k].length < 300);
      if (!bune) return eroare(400, "Cerere greșită.");
      if (cale === "/firme") return text(await cheama("nomenclature/companies", { headers: { Authorization: `Bearer ${await autentifica(x)}` } }));
      return cu(Response.json({ ok: true }), cookie(OBLIO, inB64(JSON.stringify({ cont: email, email: x.email, cheie: x.cheie, cif: x.cif, company: x.company })), LUNA * 6));
    }
    const cerut = `${cerere.method} ${cale}`;
    if (!["GET /facturi", "GET /serii", "GET /clienti", "GET /produse", "GET /factura", "POST /factura", "PUT /incasare", "POST /spv"].includes(cerut)) return eroare(404, "Pagina nu există.");
    if (!salvat) return eroare(409, "Conectează întâi contul Oblio.");
    const antet = async () => ({ Authorization: `Bearer ${await autentifica(salvat)}` });
    const scurt = (v, max = 60) => typeof v === "string" && v.length > 0 && v.length <= max;
    const LISTA = { draft: "0", canceled: "0", withCollects: "1", withEinvoiceStatus: "1" };
    if (cerut === "GET /serii") return text(await cheama("nomenclature/series?" + new URLSearchParams({ cif: salvat.cif }), { headers: await antet() }));
    if (cerut === "GET /clienti" || cerut === "GET /produse") {
      const offset = u.searchParams.get("offset") ?? "0";
      if (!/^\d{1,5}$/.test(offset)) return eroare(400, "Cerere greșită.");
      return text(await cheama(`nomenclature/${cerut === "GET /clienti" ? "clients" : "products"}?` + new URLSearchParams({ cif: salvat.cif, offset }), { headers: await antet() }));
    }
    if (cerut === "GET /factura") {
      const [serie, numar] = ["serie", "numar"].map((k) => u.searchParams.get(k) ?? "");
      if (!scurt(serie) || !scurt(numar, 20)) return eroare(400, "Cerere greșită.");
      return text(await cheama("docs/invoice/list?" + new URLSearchParams({ cif: salvat.cif, seriesName: serie, number: numar, ...LISTA }), { headers: await antet() }));
    }
    if (cerere.method !== "GET") {
      const b = await cerere.text(); let x; try { x = JSON.parse(b); } catch {}
      if (!x || typeof x !== "object" || Array.isArray(x) || b.length > 20_000) return eroare(400, "Cerere greșită.");
      if (cerut === "POST /factura") {
        const p = x.products;
        if (!scurt(x.idempotencyKey, 80) || !scurt(x.seriesName) || !scurt(x.client?.name, 300) || !Array.isArray(p) || p.length !== 1 || !scurt(p[0]?.name, 1000) || !(p[0].price > 0)) return eroare(400, "Cerere greșită.");
        // Firma vine din contul legat, nu din pagină.
        return text(await cheama("docs/invoice", { method: "POST", headers: { ...(await antet()), "Content-Type": "application/json" }, body: JSON.stringify({ ...x, cif: salvat.cif }) }));
      }
      if (!scurt(x.serie) || !scurt(x.numar, 20)) return eroare(400, "Cerere greșită.");
      const act = { cif: salvat.cif, seriesName: x.serie, number: x.numar };
      if (cerut === "POST /spv") return text(await cheama("docs/einvoice", { method: "POST", headers: await antet(), body: new URLSearchParams(act) }));
      if (!["Ordin de plata", "Alta incasare numerar"].includes(x.tip) || !scurt(x.document, 30) || !/^\d{1,9}\.\d\d$/.test(x.valoare ?? "") || !/^\d{4}-\d\d-\d\d$/.test(x.data ?? "")) return eroare(400, "Cerere greșită.");
      return text(await cheama("docs/invoice/collect", { method: "PUT", headers: await antet(), body: new URLSearchParams({ ...act, "collect[type]": x.tip, "collect[documentNumber]": x.document, "collect[value]": x.valoare, "collect[issueDate]": x.data }) }));
    }
    const [de, pana, offset] = ["de", "pana", "offset"].map((k) => u.searchParams.get(k) ?? "");
    if (!/^\d{4}-\d\d-\d\d$/.test(de) || !/^\d{4}-\d\d-\d\d$/.test(pana) || !/^\d{1,5}$/.test(offset)) return eroare(400, "Cerere greșită.");
    const q = new URLSearchParams({ cif: salvat.cif, issuedAfter: de, issuedBefore: pana, ...LISTA, orderBy: "id", orderDir: "ASC", limitPerPage: "100", offset });
    return text(await cheama("docs/invoice/list?" + q, { headers: await antet() }));
  } catch (e) { if (e instanceof Response) return e; throw e; }
}

/** Amprenta publică a semnăturii aplicației Android: dovada că legăturile site-ului îi aparțin. */
const SEMNATURA = "C2:1C:61:D7:21:06:AD:BE:14:4C:82:4A:A8:70:CD:F1:86:2D:B0:52:D6:A6:99:76:F7:62:03:66:C6:3C:C5:AD";
const STRICT = "default-src 'none'; style-src 'unsafe-inline'; img-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";
const APLICATIE = "default-src 'none'; script-src 'self' 'wasm-unsafe-eval' https://accounts.google.com/gsi/client; style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style; img-src 'self' blob: data:; font-src 'self' data:; connect-src 'self' data: https://accounts.google.com/gsi/; frame-src https://accounts.google.com/gsi/; worker-src 'self' blob:; base-uri 'none'; form-action https://webserviceapl.anaf.ro; frame-ancestors 'none'";
/** Google trimite aici biletul de intrare, iar pagina îl dă aplicației de iPhone care l-a cerut. Nimic nu se păstrează. */
async function dinGoogle(cerere) {
  let b = ""; try { b = String((await cerere.formData()).get("id_token") ?? ""); } catch {}
  const la = `tincont://google${/^[\w-]+\.[\w-]+\.[\w-]+$/.test(b) && b.length < 5000 ? `?bilet=${b}` : ""}`;
  return new Response(`<!doctype html><html lang="ro"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><meta http-equiv="refresh" content="0;url=${la}"><title>ȚinCont</title><style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#2337e0;font:18px system-ui}a{padding:16px 24px;border-radius:16px;background:#fff;color:#11132b;font-weight:700;text-decoration:none}</style><a href="${la}">Înapoi în aplicație</a></html>`,
    { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store", "Referrer-Policy": "no-referrer", "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'" } });
}
export default {
  async fetch(cerere, env) {
    const u = new URL(cerere.url), p = u.pathname;
    if (p === "/gata" && citeste(cerere, "tincont-web") === "1") {
      // Serverul citește întâi plata de la Stripe, ca pagina să se deschidă cu contul deja pornit.
      try { await env.API.fetch(new Request(u.origin + p + u.search, { headers: { "CF-Connecting-IP": cerere.headers.get("CF-Connecting-IP") ?? "" } })); } catch {}
      return Response.redirect(`${u.origin}/app/#/${u.searchParams.has("anulat") ? "abonament" : "acasa"}`, 302);
    }
    if (p.startsWith("/api/") || p === "/gata") return env.API.fetch(new Request(u.origin + (p === "/gata" ? p : p.slice(4)) + u.search, cerere));
    if (p.startsWith("/web/")) return web(cerere, env, u);
    // Legăturile din emailuri: Android le deschide direct în aplicație, dacă e instalată. În rest, ajung aici.
    if (p === "/deschide" || p.startsWith("/deschide/")) return Response.redirect(`${u.origin}/app/${p === "/deschide/abonament" ? "#/abonament" : ""}`, 302);
    if (p === "/.well-known/assetlinks.json") return Response.json([{ relation: ["delegate_permission/common.handle_all_urls"], target: { namespace: "android_app", package_name: "ro.tincont.app", sha256_cert_fingerprints: [SEMNATURA] } }]);
    if (p === "/google" && cerere.method === "POST") return dinGoogle(cerere);
    if (p === "/descarca") return Response.redirect(u.origin + "/TinCont.apk", 302);
    if (p === "/descarca-pc") return Response.redirect(u.origin + "/TinCont-PC.apk", 302);
    const r = await env.ASSETS.fetch(cerere), h = new Headers(r.headers);
    h.set("Content-Security-Policy", p.startsWith("/app") ? APLICATIE : STRICT);
    h.set("X-Content-Type-Options", "nosniff");
    h.set("Referrer-Policy", "strict-origin-when-cross-origin");
    h.set("Strict-Transport-Security", "max-age=31536000");
    if (p.endsWith(".apk") && r.ok) {
      h.set("Content-Type", "application/vnd.android.package-archive");
      h.set("Content-Disposition", `attachment; filename="${p.slice(1)}"`);
    }
    // Datele de limbă pentru citirea pozelor se dezarhivează în aplicație, nu de browser.
    if (p.endsWith(".gz")) { h.set("Content-Type", "application/octet-stream"); h.delete("Content-Encoding"); }
    return new Response(r.body, { status: r.status, headers: h });
  },
};
