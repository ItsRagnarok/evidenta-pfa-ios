// Emailurile ȚinCont: textele, forma lor și trimiterea prin căsuța domeniului.
const text = new TextEncoder();
const b64 = (s) => btoa(String.fromCharCode(...text.encode(s)));
const curat = (s) => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
// /deschide pornește aplicația Android, dacă e instalată. Altfel, site-ul duce la varianta din browser.
const SITE = "https://tincont.electrofield.ro", APP = `${SITE}/deschide`, ABONAMENT = `${SITE}/deschide/abonament`;
export const PRETURI = { lunar: "29,99 lei", anual: "249,99 lei" };
const durata = (plan) => plan === "lunar" ? "o lună" : "un an";
export const parti = (t) => Object.fromEntries(new Intl.DateTimeFormat("ro-RO", { timeZone: "Europe/Bucharest", day: "numeric", month: "long", year: "numeric", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(new Date(t * 1000)).map((p) => [p.type, p.value]));
const ora = (t) => { const p = parti(t); return `${p.hour}:${p.minute}`; };
export const cuOra = (t) => { const p = parti(t); return `${p.day} ${p.month}, ora ${p.hour}:${p.minute}`; };
export const ziua = (t) => { const p = parti(t); return `${p.day} ${p.month} ${p.year}`; };
export const lei = (bani) => `${Math.floor(bani / 100).toString().replace(/\B(?=(\d{3})+$)/g, ".")},${String(bani % 100).padStart(2, "0")} lei`;

/** Fiecare: subiect, titlu, propoziții, un tabel mic, un singur buton și o notă. */
export const EMAILURI = {
  /** Butonul deschide browserul, deci îl primește doar cine a cerut codul din browser. În aplicație se scrie codul. */
  cod: (email, cod, cuButon) => ({ subiect: `${cod} este codul tău ȚinCont`, titlu: "Intră în ȚinCont", text: [cuButon ? "Apasă butonul și ai intrat. Poți și să scrii codul în pagina deschisă:" : "Scrie codul acesta în aplicație:"], cod,
    // Adresa și codul stau după #, deci nu ajung la niciun server când se deschide pagina.
    ...(cuButon ? { buton: "Intră în cont", adresa: `${SITE}/app/#/intra/${encodeURIComponent(email)}/${cod}` } : {}), jos: "Codul este bun 10 minute. Nu îl da nimănui: noi nu îl cerem niciodată. Dacă nu ai cerut tu să intri, ignoră mesajul." }),
  proba: (plan, t) => ({ subiect: "Ai 24 de ore gratuite în ȚinCont", titlu: "Contul tău este gata", text: ["Folosești tot, gratuit, timp de 24 de ore."], rand: [["Ai plătit azi", "0 lei"], ["Prima plată", cuOra(t)], ["Suma", `${PRETURI[plan]}, pentru ${durata(plan)}`]],
    buton: "Deschide ȚinCont", adresa: APP, jos: "Nu vrei să continui? Oprești din aplicație, de la Abonament, și nu plătești nimic." }),
  curand: (plan, t, card) => ({ subiect: `La ${ora(t)} se ia prima plată`, titlu: "Mai ai câteva ore gratuite", text: ["Dacă îți place ȚinCont, nu trebuie să faci nimic."], rand: [["Se iau", PRETURI[plan]], ["Când", cuOra(t)], ...(card ? [["Cardul", `•••• ${card}`]] : [])],
    buton: "Vezi sau oprește abonamentul", adresa: ABONAMENT, jos: "Dacă oprești până atunci, nu se ia niciun ban." }),
  platita: (plan, bani, t, retragere) => ({ subiect: "Plata a trecut. Mulțumim!", titlu: "Abonamentul tău este activ", text: ["Plata a trecut și ai acces la tot."], rand: [["Ai plătit", lei(bani)], ["Abonament", plan === "lunar" ? "O lună" : "Un an"], ["Următoarea plată", ziua(t)]],
    buton: "Mergi la evidență", adresa: APP, jos: retragere ? "În primele 14 zile te poți retrage din aplicație și primești toți banii înapoi." : "Oprești oricând din aplicație, de la Abonament." }),
  picata: (plan) => ({ rau: true, subiect: "Plata pentru ȚinCont nu a trecut", titlu: "Contul tău este închis", text: [`Banca nu a aprobat plata de ${PRETURI[plan]}.`, "Datele tale sunt păstrate în siguranță, iar contul se redeschide imediat ce plătești."],
    buton: "Plătește și redeschide contul", adresa: ABONAMENT, jos: plan === "lunar" ? "Poți folosi alt card." : `Poți folosi alt card sau poți alege abonamentul lunar, ${PRETURI.lunar}.` }),
  oprit: (t) => ({ subiect: "Ai oprit abonamentul ȚinCont", titlu: "Abonamentul este oprit", text: ["Nu se mai ia niciun ban."], rand: [["Ai acces până pe", cuOra(t)], ["Datele tale", "Rămân păstrate în cont"]], buton: "Continuă cu abonamentul", adresa: ABONAMENT, jos: "Te-ai răzgândit? Îl pornești la loc din aplicație." }),
  reinnoire: (plan, t) => ({ subiect: `Abonamentul se reînnoiește pe ${ziua(t).replace(/ \d{4}$/, "")}`, titlu: "Se reînnoiește peste 7 zile", text: ["Nu trebuie să faci nimic ca să continui."], rand: [["Se iau", PRETURI[plan]], ["Pe", ziua(t)]], buton: "Vezi abonamentul", adresa: ABONAMENT, jos: "Dacă nu mai vrei, oprește-l din aplicație până atunci." }),
  nereinnoita: (plan) => ({ rau: true, subiect: "Nu am putut reînnoi abonamentul", titlu: "Reînnoirea nu a trecut", text: [`Banca nu a aprobat plata de ${PRETURI[plan]}. Mai încercăm 3 zile, timp în care contul rămâne deschis.`, "Verifică dacă ai bani pe card sau pune alt card."], buton: "Schimbă cardul", adresa: ABONAMENT }),
  retragere: (bani, deNoi) => ({ subiect: `Îți întoarcem ${lei(bani)}`, titlu: "Banii sunt pe drum", text: [deNoi ? "Ți-am întors banii, iar abonamentul s-a oprit." : "Te-ai retras din contract, iar abonamentul s-a oprit."], rand: [["Primești înapoi", lei(bani)], ["Pe", "Cardul cu care ai plătit"], ["Cât durează", "De obicei 5–10 zile"]], jos: "Datele rămân în cont. Le poți descărca sau șterge oricând." }),
  respinsa: (doc) => ({ rau: true, subiect: `ANAF a respins factura ${doc}`, titlu: `Factura ${doc} nu a trecut`, text: ["ANAF a respins factura, deci clientul nu a primit-o în e-Factura.", "Deschide factura în aplicație ca să vezi motivul și ce ai de făcut."], buton: "Deschide ȚinCont", adresa: APP }),
  /** Abonat și în App Store: cel cu cardul se oprește, ca omul să nu plătească de două ori. */
  dublu: (bani, pana) => ({ subiect: "Am oprit abonamentul plătit cu cardul", titlu: "Aveai două abonamente ȚinCont", text: ["Te-ai abonat și din App Store. Ca să nu plătești de două ori, l-am oprit pe cel plătit cu cardul.", ...(bani ? ["Banii pentru el se întorc pe card, de obicei în 5–10 zile."] : [])], rand: [...(bani ? [["Primești înapoi", lei(bani)]] : pana ? [["Cel cu cardul ține până pe", ziua(pana)]] : []), ["Rămâne", "Abonamentul din App Store"]], jos: "Abonamentul din App Store se schimbă de pe iPhone: Configurări, numele tău, Abonamente." }),
  sters: (abonat, laApple) => ({ subiect: "Contul ȚinCont a fost șters", titlu: "Contul tău a fost șters", text: ["Am șters registrul, documentele și setările. Nu se mai pot recupera.", ...(laApple ? ["Abonamentul din App Store nu se oprește singur. Dacă nu l-ai oprit deja, oprește-l de pe iPhone: Configurări, numele tău, Abonamente."] : abonat ? ["Abonamentul s-a oprit și nu se mai ia niciun ban."] : [])], jos: "Actele contabile trebuie păstrate mai mulți ani. Dacă ai descărcat o copie, ține-o într-un loc sigur." }),
};

export function html(m, contact) {
  const rand = (a, b, i) => `<tr><td style="padding:11px 14px;color:#50536b;font-size:14px;white-space:nowrap;vertical-align:top${i ? ";border-top:1px solid #dcdfee" : ""}">${curat(a)}</td><td align="right" style="padding:11px 14px;font-weight:700;font-size:15px${i ? ";border-top:1px solid #dcdfee" : ""}">${curat(b)}</td></tr>`;
  return `<!doctype html><html lang="ro"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><meta name="color-scheme" content="light"><title>${curat(m.subiect)}</title></head><body style="margin:0;background:#f1f2fa;font:16px/1.5 system-ui,-apple-system,'Segoe UI',Roboto,sans-serif;color:#11132b"><div style="max-width:480px;margin:0 auto;padding:22px 16px">
<table role="presentation" cellspacing="0" cellpadding="0" style="margin:0 0 14px 4px"><tr><td align="center" width="34" height="34" style="background:#2337e0;color:#fff;border-radius:9px;font-weight:900;font-size:21px;line-height:34px">T</td><td style="padding-left:10px;font-weight:800;font-size:19px">ȚinCont</td></tr></table>
<div style="background:#fff;border-radius:20px;padding:24px 22px;border-top:5px solid ${m.rau ? "#ff9447" : "#2337e0"}"><h1 style="margin:0 0 12px;font-size:25px;line-height:1.2;font-weight:800">${curat(m.titlu)}</h1>
${m.text.map((x) => `<p style="margin:0 0 12px">${curat(x)}</p>`).join("")}
${m.cod ? `<div style="background:#dfe4ff;border-radius:14px;text-align:center;font-size:34px;font-weight:800;letter-spacing:3px;padding:12px;margin:4px 0 16px">${curat(m.cod)}</div>` : ""}
${m.rand ? `<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background:#f1f2fa;border-radius:14px;margin:4px 0 16px">${m.rand.map(([a, b], i) => rand(a, b, i)).join("")}</table>` : ""}
${m.buton ? `<a href="${curat(m.adresa)}" style="display:block;background:#2337e0;color:#fff;text-align:center;text-decoration:none;font-weight:700;padding:15px;border-radius:14px;margin:6px 0 4px">${curat(m.buton)}</a>` : ""}
${m.jos ? `<p style="margin:12px 0 0;color:#50536b;font-size:14px">${curat(m.jos)}</p>` : ""}</div>
${contact ? `<p style="margin:14px 6px 0;color:#6b6e86;font-size:12px">Ai o întrebare? Scrie-ne la ${curat(contact)}.</p>` : ""}</div></body></html>`;
}
export const simplu = (m, contact) => [m.titlu, ...m.text, m.cod, m.rand?.map(([a, b]) => `${a}: ${b}`).join("\n"), m.buton && `${m.buton}: ${m.adresa}`, m.jos, contact && `Ai o întrebare? Scrie-ne la ${contact}.`].filter(Boolean).join("\n\n");

const antet = (s) => /^[\x20-\x7e]*$/.test(s) ? s : (s.match(/.{1,12}/gsu) ?? []).map((x) => `=?UTF-8?B?${b64(x)}?=`).join("\r\n ");
function mesaj(env, catre, m) {
  const hotar = `tincont-${crypto.randomUUID()}`, afara = `tincont-a-${crypto.randomUUID()}`, contact = m.faraContact ? "" : env.EMAIL_CONTACT, brut = (b) => { let r = ""; for (let i = 0; i < b.length; i += 57) r += btoa(String.fromCharCode(...b.subarray(i, i + 57))) + "\r\n"; return r; }, linii = (x) => b64(x).replace(/.{1,76}/g, "$&\r\n");
  return [`From: ${antet(m.dela ? m.dela.replace(/[",<>@:;()\\[\]]/g, " ") : "ȚinCont")} <${env.SMTP_CONT}>`, `To: <${catre}>`, ...(m.raspuns ?? env.EMAIL_CONTACT ? [`Reply-To: <${m.raspuns ?? env.EMAIL_CONTACT}>`] : []), `Subject: ${antet(m.subiect)}`, `Date: ${new Date().toUTCString().replace("GMT", "+0000")}`,
    `Message-ID: <${crypto.randomUUID()}@${env.SMTP_CONT.split("@")[1]}>`, "Auto-Submitted: auto-generated", "MIME-Version: 1.0", ...(m.atasament ? [`Content-Type: multipart/mixed; boundary="${afara}"`, "", `--${afara}`] : []), `Content-Type: multipart/alternative; boundary="${hotar}"`, "",
    `--${hotar}`, "Content-Type: text/plain; charset=utf-8", "Content-Transfer-Encoding: base64", "", linii(simplu(m, contact)),
    `--${hotar}`, "Content-Type: text/html; charset=utf-8", "Content-Transfer-Encoding: base64", "", linii(html(m, contact)), `--${hotar}--`,
    ...(m.atasament ? ["", `--${afara}`, `Content-Type: ${m.atasament.tip}; name="${m.atasament.nume}"`, "Content-Transfer-Encoding: base64", `Content-Disposition: attachment; filename="${m.atasament.nume}"`, "", brut(m.atasament.b), `--${afara}--`] : [])].join("\r\n");
}
/** Trimite prin căsuța de email a domeniului, pe conexiune criptată. */
async function smtp(env, catre, m) {
  const connect = env.CONEXIUNE ?? (await import("cloudflare:sockets")).connect;
  const s = connect({ hostname: env.SMTP_SERVER, port: 465 }, { secureTransport: "on" }), w = s.writable.getWriter(), r = s.readable.getReader(), d = new TextDecoder();
  let primit = "";
  const spune = async (linie, bun) => {
    if (linie !== null) await w.write(text.encode(linie + "\r\n"));
    for (;;) {
      const x = /^(?:\d{3}-[^\n]*\n)*(\d{3})(?: [^\n]*)?\r?\n/.exec(primit);
      if (x) { primit = primit.slice(x[0].length); if (x[1] !== bun) throw new Error(`smtp ${x[1]} în loc de ${bun}`); return; }
      const { value, done } = await r.read();
      if (done) throw new Error("smtp închis");
      primit += d.decode(value, { stream: true });
    }
  };
  let ceas;
  try {
    await Promise.race([new Promise((_, nu) => { ceas = setTimeout(() => nu(new Error("smtp fără răspuns")), 20_000); }), (async () => {
      await spune(null, "220"); await spune("EHLO tincont.electrofield.ro", "250"); await spune("AUTH LOGIN", "334"); await spune(b64(env.SMTP_CONT), "334"); await spune(b64(env.SMTP_PAROLA), "235");
      await spune(`MAIL FROM:<${env.SMTP_CONT}>`, "250"); await spune(`RCPT TO:<${catre}>`, "250"); await spune("DATA", "354"); await spune(mesaj(env, catre, m) + "\r\n.", "250");
      try { await w.write(text.encode("QUIT\r\n")); } catch {}
    })()]);
  } finally { clearTimeout(ceas); try { await s.close(); } catch {} }
}
/** Până nu e pusă parola căsuței, nu pleacă niciun email. */
export const sePoate = (env) => !!(env.SMTP_PAROLA || env.EMAIL_PORNIT);
export const trimite = (env, catre, m) => env.SMTP_PAROLA ? smtp(env, catre, m) : env.EMAIL.send({ from: { email: env.EXPEDITOR, name: m.dela ?? "ȚinCont" }, to: catre, subject: m.subiect, text: simplu(m, m.faraContact ? "" : env.EMAIL_CONTACT), ...(m.raspuns ? { replyTo: m.raspuns } : {}), ...(m.atasament ? { attachments: [{ filename: m.atasament.nume, type: m.atasament.tip, disposition: "attachment", content: m.atasament.b }] } : {}) });
