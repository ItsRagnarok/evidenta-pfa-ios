// Proba aplicației din browser, de la prima intrare până la ștergerea contului: node browser.cjs <adresa> <folder poze>
const { chromium } = require("playwright"), assert = require("node:assert"), fs = require("node:fs");
const [U, P] = process.argv.slice(2); fs.mkdirSync(P, { recursive: true });
const poza = (p, n, toata = false) => p.screenshot({ path: `${P}/${n}.png`, fullPage: toata });
(async () => {
  const b = await chromium.launch(), erori = []; globalThis.nav = b; globalThis.erori = erori;
  const nou = async (o = {}) => {
    const c = await b.newContext({ locale: "ro-RO", viewport: { width: 1280, height: 860 }, permissions: ["clipboard-read", "clipboard-write"], ...o });
    // În locul scriptului Google: un buton care dă un bilet semnat cu cheia de probă.
    await c.route(/accounts\.google\.com\/gsi\/client/, (r) => r.fulfill({ contentType: "text/javascript", body: `window.google={accounts:{id:{disableAutoSelect(){},initialize(o){this.o=o},renderButton(e){const b=document.createElement("button");b.textContent="Continuă cu Google";b.onclick=async()=>this.o.callback({credential:await(await fetch("/test/bilet?email="+(window.emailProba||"ana@gmail.com"))).text()});e.append(b)}}}}` }));
    const p = await c.newPage(); p.setDefaultTimeout(12000);
    p.on("console", (m) => { if (m.type() === "error" && !/400|401|403|409|422|502/.test(m.text())) erori.push(m.text()); }); p.on("pageerror", (e) => erori.push("pagina: " + e.message));
    return p;
  };
  const camp = (p, n) => p.getByLabel(n, { exact: false }).first();
  const but = (p, n) => p.getByRole("button", { name: n, exact: true });
  const adauga = async (p, x) => {
    await p.goto(U + "/app/#/adauga/0"); if (x.plata) await p.getByRole("radio", { name: "Plată" }).click();
    await camp(p, "Suma, lei").fill(x.suma); await camp(p, "Factură sau bon").fill(x.doc); await camp(p, x.plata ? "Furnizor" : "Client").fill(x.nume);
    if (x.data) await camp(p, "Data").fill(x.data); if (x.categorie) await camp(p, "Categorie").selectOption({ label: x.categorie });
    await but(p, "Salvează").first().click(); await p.getByText(x.nume).first().waitFor();
  };

  const p = await nou();
  await p.goto(U + "/app/"); await but(p, "Continuă cu Google").waitFor(); await poza(p, "01-intrare"); await p.getByRole("link", { name: "ȚinCont" }).click(); await p.waitForURL(U + "/"); await p.goBack(); await but(p, "Continuă cu Google").waitFor(); await but(p, "Continuă cu Google").click();
  // Întâi cardul: azi 0 lei. Fără card nu se trece mai departe.
  const card = async (q, plan, ce) => { await q.getByRole("heading", { name: "Încearcă gratuit" }).waitFor(); await q.getByRole("radio", { name: plan }).click(); await but(q, "Începe cele 24 de ore gratuite").click(); await q.waitForURL(/test.stripe/); const t = await q.locator("#ce").textContent(); await q.getByRole("link", { name: ce }).click(); return t; };
  await p.getByText("Mâine, la").waitFor(); await poza(p, "02a-card"); await p.setViewportSize({ width: 390, height: 844 }); await poza(p, "02b-card-telefon"); assert(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth)); await p.setViewportSize({ width: 1280, height: 860 }); assert.match(await card(p, /O lună/, "Înapoi"), /^price_l 1 Azi plătești 0 lei\. După 24 de ore se iau 29,99 lei/); await p.getByRole("heading", { name: "Încearcă gratuit" }).waitFor(); await p.goto(U + "/app/#/registru"); await p.getByRole("heading", { name: "Încearcă gratuit" }).waitFor();
  assert.match(await card(p, /Un an/, "Card bun"), /^price_a 1 .*249,99 lei/);
  // Primul pas: CUI-ul. Cifre greșite, un SRL, apoi un PFA; la urmă, completarea de mână.
  await p.getByRole("heading", { name: "Care e CUI-ul tău?" }).waitFor(); assert(await but(p, "Caută").isDisabled()); await poza(p, "02c-cui"); await camp(p, "CUI").fill("12345675"); await but(p, "Caută").click(); await p.getByText("CUI-ul nu este corect").waitFor(); await but(p, "Am înțeles").click();
  await camp(p, "CUI").fill("10000008"); await but(p, "Caută").click(); await p.getByText("nu pentru SRL").waitFor(); assert(await but(p, "Da, continuă").isDisabled()); await poza(p, "02d-srl"); await but(p, "Oprește abonamentul").click(); await p.getByText("Abonamentul este oprit. Nu se ia niciun ban.").waitFor(); assert.equal((await (await p.evaluate(async () => (await fetch("/web/reia", { method: "POST", headers: { "X-TinCont": "1" } })).json())).seOpreste), false); await p.evaluate(() => document.dispatchEvent(new Event("visibilitychange"))); await but(p, "Oprește abonamentul").waitFor(); await but(p, "Alt CUI").click();
  await camp(p, "CUI").fill("RO12345674"); await but(p, "Caută").click(); await p.getByText("Marin Ana PFA").waitFor(); await p.getByText("JUD. BIHOR, MUN. ORADEA").waitFor(); await poza(p, "02e-gasit"); await but(p, "Da, continuă").click(); await p.getByRole("heading", { name: "Cum ești impozitat?" }).waitFor(); await but(p, "Înapoi").click(); await but(p, "Completez singur").click();
  await p.getByRole("heading", { name: "Ce formă ai?" }).waitFor(); assert.equal(await camp(p, "Numele activității").inputValue(), "Marin Ana PFA");
  await camp(p, "Numele activității").fill("Ana Marin"); await p.getByRole("button", { name: /Cabinet individual/ }).click(); await poza(p, "02-forma"); await but(p, "Continuă").click();
  assert.equal(await p.getByRole("button", { name: /Normă de venit/ }).count(), 0, "cabinetul nu are normă"); await but(p, "Înapoi").click();
  await p.getByRole("button", { name: /^PFA/ }).click(); await but(p, "Continuă").click(); assert.equal(await p.getByRole("button", { name: /Normă de venit/ }).count(), 1);
  await but(p, "Continuă").click(); await but(p, "Începe").click(); await p.getByText("îți rămân după taxe").waitFor(); await poza(p, "03-gol");
  console.log("intrare și primii pași: bine");

  await adauga(p, { suma: "150.000", doc: "AM 1", nume: "Studio Nord", data: "2026-10-05" }); await poza(p, "04-registru");
  await adauga(p, { plata: true, suma: "30000", doc: "F 22", nume: "Colaborator", data: "2026-10-08" });
  await p.goto(U + "/app/#/acasa"); await p.getByText("îți rămân după taxe").waitFor();
  const bani = (await p.locator(".bani").innerText()).replace(/\s+/g, " "); console.log("Acasă:", bani); assert(bani.includes("75.330,00") && bani.includes("44.670,00") && bani.includes("30.000,00")); await poza(p, "05-acasa");
  assert.equal(await p.evaluate(() => document.cookie), "", "cheia nu se poate citi din pagină"); assert.equal(await p.evaluate(() => localStorage.length + sessionStorage.length), 0);

  // „Telefonul”: același cont, altă sesiune, direct la server.
  const api = async (m, c, t, x) => { const r = await fetch(U + "/api" + c, { method: m, headers: t ? { Authorization: "Bearer " + t } : {}, body: x && JSON.stringify(x) }); return r.json(); };
  const tel = (await api("POST", "/google", null, { bilet: await (await fetch(U + "/test/bilet?email=ana@gmail.com")).text() })).token;
  const telefon = async (nume, id) => { const v = await api("GET", "/evidenta", tel), e = JSON.parse(v.date), o = structuredClone(e.registru.operatiuni[0]); Object.assign(o, { id, document: "TEL " + id, explicatie: nume, suma: { valoare: 100000 } }); e.registru.operatiuni.push(o); const r = await api("PUT", "/evidenta", tel, { baza: v.revizie, date: JSON.stringify(e) }); assert(r.revizie, JSON.stringify(r)); };
  await p.goto(U + "/app/#/adauga/0"); await camp(p, "Suma, lei").fill("200"); await camp(p, "Factură sau bon").fill("AM 2"); await camp(p, "Client").fill("Din browser"); await camp(p, "Data").fill("2026-10-20");
  await telefon("De pe telefon", 3); await but(p, "Salvează").first().click(); await p.getByText("Din browser").first().waitFor(); assert(await p.getByText("De pe telefon").first().isVisible(), "ce s-a adăugat pe telefon rămâne");
  const dupa = JSON.parse((await api("GET", "/evidenta", tel)).date).registru.operatiuni; assert.deepEqual(dupa.map((o) => o.id).sort(), [1, 2, 3, 4]); console.log("telefon și browser în același timp: nimic pierdut");

  // Facturi: PDF cu text, apoi poză citită cu OCR.
  const f = await nou(); await f.setContent(`<body style="font:18px Arial;padding:30px;background:#fff"><h2>FACTURA seria HX nr. 4471</h2><p>Furnizor: Hartie Exact SRL</p><p>CIF: RO12345674</p><p>Data emiterii: 12.10.2026</p><table width=100%><tr><td>Rechizite</td><td align=right>1.000,00</td></tr><tr><td>TVA 21%</td><td align=right>210,00</td></tr><tr><td><b>TOTAL DE PLATA</b></td><td align=right><b>1.210,00 lei</b></td></tr></table></body>`);
  const pdf = await f.pdf(), png = await f.screenshot(); await f.context().close();
  const citit = async (fisier) => { await p.goto(U + "/app/#/registru"); await p.goto(U + "/app/#/adauga/0"); await p.getByRole("radio", { name: "Plată" }).click(); const t = Date.now(); await p.locator("input[type=file]").first().setInputFiles(fisier); await p.getByText(/Document atașat/).waitFor({ timeout: 45000 }); const r = [await camp(p, "Suma, lei").inputValue(), await camp(p, "Data").inputValue(), await camp(p, "Factură sau bon").inputValue(), await camp(p, "Furnizor").inputValue()]; console.log(fisier.name, (Date.now() - t) / 1000 + " s", r); return r; };
  const r1 = await citit({ name: "factura.pdf", mimeType: "application/pdf", buffer: pdf }); assert.equal(r1[0], "1.210,00"); assert.equal(r1[1], "2026-10-12"); assert(/4471/.test(r1[2]) && r1[3] === "Hartie Exact SRL"); await poza(p, "06-document");
  await but(p, "Salvează").first().click(); await p.getByRole("button", { name: "Vezi documentul" }).waitFor(); assert.equal((await api("GET", "/documente", tel)).documente.length, 1);
  const [fila] = await Promise.all([p.context().waitForEvent("page"), p.getByRole("button", { name: "Vezi documentul" }).click()]); await fila.waitForURL(/^blob:/).catch(() => {}); await fila.close();
  const r2 = await citit({ name: "poza.png", mimeType: "image/png", buffer: png }); assert.equal(r2[0], "1.210,00"); assert.equal(r2[1], "2026-10-12"); assert(await p.getByText(/Ai deja în registru/).isVisible());
  await p.locator("main header .renunta").click(); await but(p, "Renunță la ele").click(); await p.getByText("îți rămân după taxe").waitFor();

  // Extras bancar
  await p.goto(U + "/app/#/extras"); await p.locator("input[type=file]").first().setInputFiles({ name: "extras.csv", mimeType: "text/csv", buffer: Buffer.from("Data;Partener;Detalii;Debit;Credit\n03.12.2026;ORANGE ROMANIA;abonament;55,20;\n04.12.2026;Papetaria Mea;hartie;100,00;\n05.12.2026;Client Nou SRL;factura 9;;2.500,00\n") });
  await p.getByText("ORANGE ROMANIA").waitFor(); await poza(p, "07-extras"); await p.getByRole("checkbox", { name: /Papetaria/ }).click(); await camp(p, "Categorie").selectOption({ label: "Materiale și marfă" }); await but(p, "Gata").click();
  await p.getByRole("checkbox", { name: /Client Nou/ }).click(); await but(p, "Importă 3").click(); await p.getByText("Mișcările sunt în registru").waitFor(); assert(await p.getByText("Client Nou SRL").first().isVisible());

  // Oblio, cu cheie greșită și apoi bună
  await p.goto(U + "/app/#/oblio"); await camp(p, "Emailul din Oblio").fill("ana@exemplu.ro"); await camp(p, "Cheia secretă").fill("gresita"); await but(p, "Conectează").click(); await p.getByText("Oblio nu a acceptat").waitFor(); await but(p, "Am înțeles").click();
  await camp(p, "Cheia secretă").fill("buna"); await but(p, "Conectează").click(); await p.getByText("CIF 12345674").waitFor(); await but(p, "Caută încasările din 2026").click(); await p.getByText("Client din Oblio").waitFor(); await poza(p, "08-oblio"); await but(p, "Importă 1").click(); await p.getByText("Încasările sunt în registru").waitFor();

  // Facturile din Oblio: cine nu a plătit, extras legat de factură, emitere și încasare de mână
  const oblio = async () => (await fetch(U + "/test/oblio")).json(), incasate = async () => (await oblio()).filter((x) => x["collect[type]"]), suna = async (t) => p.getByText(t).first().waitFor();
  await p.goto(U + "/app/#/acasa"); await suna("De încasat: 12.400,00 lei"); await suna("Studio Nord întârzie"); await poza(p, "20-acasa-facturi"); await p.getByRole("link", { name: /De încasat/ }).click();
  await suna("12.400,00 lei de încasat"); await suna("3 facturi neplătite"); await suna("Întârziată"); await poza(p, "21-facturi");
  await p.goto(U + "/app/#/extras"); await p.locator("input[type=file]").first().setInputFiles({ name: "extras2.csv", mimeType: "text/csv", buffer: Buffer.from("Data;Partener;Detalii;Debit;Credit;Referinta\n28.12.2026;ATELIER BRAD SRL;plata servicii;;4.000,00;OP77\n29.12.2026;Ion Pop;diverse;;3.200,00;OP78\n") });
  await suna("plătește factura AM 0015"); assert(await p.getByRole("checkbox", { name: /ATELIER BRAD/ }).isChecked()); await poza(p, "22-extras-factura");
  await p.getByRole("button", { name: /Ion Pop/ }).click(); await camp(p, "Factura plătită").selectOption({ label: "AM 0016, Casa Lemn, 3.200,00 lei" }); await but(p, "Gata").click(); await suna("plătește factura AM 0016"); await p.getByRole("checkbox", { name: /Ion Pop/ }).click();
  await but(p, "Importă 1").click(); await suna("Mișcările sunt în registru"); await suna("AM 0015");
  assert.deepEqual(await incasate(), [{ cif: "12345674", seriesName: "AM", number: "0015", "collect[type]": "Ordin de plata", "collect[documentNumber]": "OP77", "collect[value]": "4000.00", "collect[issueDate]": "2026-12-28" }]);
  await p.goto(U + "/app/#/oblio"); await but(p, "Caută încasările din 2026").click(); await p.locator(".ales", { hasText: "AM 0015" }).getByText("Deja în registru").waitFor(); assert(await p.getByRole("button", { name: "Importă 0" }).isDisabled());
  // Încasare trecută de mână, numerar, parțial
  await p.goto(U + "/app/#/facturi"); await suna("8.400,00 lei de încasat"); await p.getByRole("link", { name: /Casa Lemn/ }).click(); await suna("A fost plătită"); await poza(p, "23-factura");
  await camp(p, "Suma, lei").fill("9000"); await but(p, "Trece încasarea").click(); await suna("Suma e mai mare"); await but(p, "Am înțeles").click(); await camp(p, "Suma, lei").fill("1.200,50"); await p.getByRole("radio", { name: "Numerar" }).click(); await but(p, "Trece încasarea").click();
  await suna("7.199,50 lei de încasat"); assert.deepEqual((await incasate()).slice(1).map((x) => [x["collect[type]"], x["collect[value]"]]), [["Alta incasare numerar", "1200.50"]]);
  await p.getByRole("link", { name: /Casa Lemn/ }).click(); await suna("Rest de plată din 3.200,00"); await but(p, "Trimite în SPV").click(); await suna("Factura a plecat în SPV"); assert((await oblio()).includes("spv 0016"));
  // Factură nouă: lipsuri, refuz, apoi emisă
  await p.goto(U + "/app/#/facturanoua"); await camp(p, "Numele clientului").fill("studio"); await p.getByRole("button", { name: /Studio Nord/ }).click(); await but(p, "Emite factura").click(); await suna("Scrie pentru ce este factura."); await but(p, "Am înțeles").click();
  await camp(p, "Pentru ce").fill("refuza"); await camp(p, "Suma, lei").fill("5.000,50"); await poza(p, "24-factura-noua"); await but(p, "Emite factura").click(); await poza(p, "25-confirma"); await but(p, "Emite").click(); await suna("Oblio a refuzat: Seria nu este activă ."); await but(p, "Am înțeles").click();
  await camp(p, "Pentru ce").fill("Design, decembrie"); await but(p, "Emite factura").click(); await but(p, "Emite").click(); await suna("Factura AM 0017 e emisă"); await suna("12.200,00 lei de încasat");
  const emise = async () => (await oblio()).filter((x) => x.products); assert.equal((await emise())[1].cif, "12345674"); assert.equal((await emise())[1].products[0].price, 5000.5); assert.notEqual((await emise())[0].idempotencyKey, (await emise())[1].idempotencyKey); assert((await oblio()).includes("spv 0017"));
  // Oblio emite, dar răspunsul se pierde: factura se regăsește, nu se emite din nou
  await p.goto(U + "/app/#/facturanoua"); await camp(p, "Numele clientului").fill("Ion Pop"); await camp(p, "Pentru ce").fill("pica"); await camp(p, "Suma, lei").fill("100"); await but(p, "Emite factura").click(); await suna("Pentru o persoană fizică trebuie"); await but(p, "Am înțeles").click();
  await camp(p, "Județ").fill("Cluj"); await camp(p, "Localitate").fill("Turda"); await camp(p, "Adresă").fill("Strada Mică 3"); await but(p, "Emite factura").click(); await but(p, "Emite").click(); await suna("Oblio nu a răspuns. Apasă"); await but(p, "Am înțeles").click(); await poza(p, "26-verifica");
  const cate = (await emise()).length; await but(p, "Verifică factura").click(); await suna("Factura AM 0018 e emisă"); assert.equal((await emise()).length, cate); await suna("12.300,00 lei de încasat");

  // Toate ecranele, pe calculator și pe telefon
  const stare = await p.context().storageState(), m = await nou({ storageState: stare, viewport: { width: 390, height: 800 }, isMobile: true, hasTouch: true });
  await p.goto(U + "/app/#/taxe"); await p.getByText(/prag CAS|Prag CAS/).first().waitFor(); await p.getByText(/CASS (minimă|nu mai crește)|Plafon CASS/).first().waitFor(); await p.goto(U + "/app/#/acasa"); await p.getByText("încasați de firmă în 2026").waitFor();
  for (const [n, r] of [["acasa", "acasa"], ["registru", "registru/24321"], ["adauga", "adauga/2"], ["taxe", "taxe"], ["termene", "termene"], ["declaratie", "declaratie/2026"], ["inventar", "inventar/2026"], ["cumfac", "cumfac"], ["subiect", "subiect/efactura"], ["setari", "setari"], ["abonament", "abonament"], ["facturi", "facturi"], ["factura", "factura/14"], ["facturanoua", "facturanoua"], ["sterge", "sterge"]]) for (const [q, k] of [[p, "c"], [m, "m"]]) {
    await q.goto(`${U}/app/#/${r}`); await q.locator("main").waitFor(); await q.waitForTimeout(120); await q.screenshot({ path: `${P}/${k}-${n}.png` });
    const x = await q.evaluate(() => ({ lat: document.documentElement.scrollWidth - innerWidth, gol: [...document.querySelectorAll("button,a,input,select")].filter((e) => !(e.textContent.trim() || e.getAttribute("aria-label") || e.closest("label")?.textContent.trim())).length })); assert(x.lat <= 0 && x.gol === 0, `${k}-${n} ${JSON.stringify(x)}`);
  }
  await p.goto(U + "/app/#/termene"); await p.getByText("Declarația unică și plata").first().click(); await p.getByText("Am făcut asta").click(); await p.waitForTimeout(400); await poza(p, "09-termen");

  // Documentul de semnat
  await p.goto(U + "/app/#/registru/24321"); await p.evaluate(() => { window.print = () => {}; }); await p.locator("header .meniu summary").click(); await p.getByRole("button", { name: "Registrul lunii (PDF)" }).click(); await p.waitForTimeout(200); await p.pdf({ path: `${P}/registru.pdf`, preferCSSPageSize: true });
  // Stornare, închidere, copie
  await p.locator(".operatiune .meniu summary").first().click(); await but(p, "Stornează").first().click(); await poza(p, "10-intrebare"); await p.locator("dialog").getByRole("button", { name: "Stornează" }).click(); await p.waitForTimeout(500);
  await p.locator("header .meniu summary").click(); await but(p, "Închide luna").click(); await p.locator("dialog").getByRole("button", { name: "Închide luna" }).click(); await p.getByText("Corectezi doar prin stornare").waitFor();
  await p.goto(U + "/app/#/setari"); const [d] = await Promise.all([p.waitForEvent("download"), but(p, "Descarcă o copie").click()]); JSON.parse(fs.readFileSync(await d.path(), "utf8"));

  // Intrarea pe iPhone: din pagină în aplicație, cu cod legat de secretul ei
  { const secret = "x".repeat(43), sha = require("node:crypto").createHash("sha256").update(secret).digest("hex"), t = await nou({ storageState: await p.context().storageState() }); let cod;
    await t.goto(`${U}/app/#/telefon/${sha}`); await poza(t, "12-telefon"); t.on("request", (r) => { if (r.url().startsWith("tincont:")) cod = r.url(); }); const [r] = await Promise.all([t.waitForResponse((r) => r.url().endsWith("/web/telefon")), but(t, "Continuă în aplicație").click()]);
    const j = await api("POST", "/telefon/intra", null, { cod: (await r.json()).cod, secret, dispozitiv: "iPhone" }); assert.equal(j.cont.email, "ana@gmail.com"); console.log("intrarea pe iPhone: bine");
    // Aceeași intrare cu email: mesajul are doar codul, pentru că butonul ar deschide altă filă.
    const t2 = await nou(); await t2.goto(`${U}/app/#/telefon/${sha}`); await camp(t2, "Emailul tău").fill("telefon@exemplu.ro"); await but(t2, "Continuă cu emailul").click(); await t2.getByText("Scrie aici codul din el.").waitFor();
    const m = await (await fetch(U + "/test/email")).json(); assert(!m.text.includes("https://")); await camp(t2, "Codul din email").fill(m.subject.slice(0, 6)); await but(t2, "Continuă în aplicație").waitFor(); }
  // Întoarcerea de la Google spre aplicația de iPhone
  const g = async (t) => (await fetch(U + "/google", { method: "POST", body: new URLSearchParams({ id_token: t }) })).text(); assert((await g("a.b-_1.c")).includes('url=tincont://google?bilet=a.b-_1.c"')); assert(!(await g('a.b.c"><script>')).includes("bilet="));
  // Legăturile din emailuri, când aplicația Android nu e instalată
  for (const [de, la] of [["/deschide", "/app/"], ["/deschide/abonament", "/app/#/abonament"]]) assert((await fetch(U + de, { redirect: "manual" })).headers.get("location").endsWith(la));
  assert.equal((await (await fetch(U + "/.well-known/assetlinks.json")).json())[0].target.package_name, "ro.tincont.app");

  // Alt cont nu vede nimic; perioada încheiată lasă doar citirea
  const z = await nou(); await z.addInitScript(() => { window.emailProba = "ion@gmail.com"; }); await z.goto(U + "/app/"); await but(z, "Continuă cu Google").click(); await card(z, /Un an/, "Card fără bani"); await z.getByRole("heading", { name: "Care e CUI-ul tău?" }).waitFor(); console.log("alt cont: gol");
  await camp(z, "CUI").fill("12345674"); await but(z, "Caută").click(); await but(z, "Da, continuă").click(); await but(z, "Continuă").click(); await but(z, "Începe").click(); await z.getByText("Gratuit încă").waitFor(); await z.getByText("se plătesc 249,99 lei. Vezi sau oprește.").waitFor(); await adauga(z, { suma: "700", doc: "F1", nume: "Client Ion", data: "2026-12-02" });
  for (const h of [{}, { "X-TinCont": "1", Origin: "https://rau.ro" }]) assert.equal((await fetch(U + "/web/cont", { headers: h })).status, 403);
  // Oprirea în primele 24 de ore și răzgândirea
  await p.goto(U + "/app/#/abonament"); await p.getByText("Gratuit până mâine, la").waitFor(); await poza(p, "11-abonament-proba"); await but(p, "Oprește, nu vreau să plătesc").click(); await but(p, "Oprește").click(); await p.getByText("Nu se ia niciun ban, iar contul se închide atunci.").waitFor(); await poza(p, "11a-oprit"); await but(p, "Continuă cu abonamentul").click(); await p.getByText("După aceea se plătesc 249,99 lei").waitFor();
  // Trec cele 24 de ore: un card merge, celălalt nu are bani
  await fetch(U + "/test/trec24"); await p.goto(U + "/app/#/acasa"); await p.reload(); await p.getByText("îți rămân după taxe").waitFor(); assert.equal(await p.getByText("Gratuit încă").count(), 0); await p.goto(U + "/app/#/abonament"); await p.getByText("Activ până pe").waitFor(); await poza(p, "11b-activ");
  await z.goto(U + "/app/#/registru"); await z.reload(); await z.getByRole("heading", { name: "Contul este închis" }).waitFor(); await z.getByText("Plata de 249,99 lei nu a trecut.").waitFor(); assert.equal(await z.getByText("Client Ion").count(), 0); await poza(z, "11c-inchis"); await z.setViewportSize({ width: 390, height: 844 }); await poza(z, "11d-inchis-telefon");
  { const [d] = await Promise.all([z.waitForEvent("download"), but(z, "Descarcă o copie a datelor").click()]); assert(fs.readFileSync(await d.path(), "utf8").includes("Client Ion")); }
  await but(z, "Plătește 29,99 lei pe lună").click(); await z.waitForURL(/test.stripe/); assert.match(await z.locator("#ce").textContent(), /^price_l fara Oprești oricând/); await z.getByRole("link", { name: "Card bun" }).click(); await z.getByText("pui deoparte pentru taxe").waitFor(); await z.goto(U + "/app/#/registru"); await z.getByText("Client Ion").waitFor(); console.log("plată picată: închis, plătit, redeschis");
  // Intrarea cu email: cod scris, cod greșit, apoi butonul din mesaj. Contul se face singur, iar același email găsește același cont.
  const em = await nou(); await em.goto(U + "/app/"); await camp(em, "Emailul tău").fill("maria@exemplu.ro"); await poza(em, "13-email"); await but(em, "Continuă cu emailul").click(); await em.getByRole("heading", { name: "Verifică emailul" }).waitFor(); await poza(em, "13a-cod");
  const mesaj = async () => (await fetch(U + "/test/email")).json(); let msg = await mesaj(); assert.equal(msg.to, "maria@exemplu.ro"); const codul = msg.subject.slice(0, 6);
  await camp(em, "Codul din email").fill(codul === "111111" ? "222222" : "111111"); await em.getByText("Codul nu este bun").waitFor(); await but(em, "Am înțeles").click(); await camp(em, "Codul din email").fill(codul); await card(em, /Un an/, "Card bun"); await em.getByRole("heading", { name: "Care e CUI-ul tău?" }).waitFor();
  const em2 = await nou(); await em2.goto(U + "/app/"); await camp(em2, "Emailul tău").fill("Maria@Exemplu.ro"); await but(em2, "Continuă cu emailul").click(); await em2.getByRole("heading", { name: "Verifică emailul" }).waitFor(); msg = await mesaj(); const legatura = /https:\/\/tincont\.electrofield\.ro(\/app\/#\/intra\/\S+)/.exec(msg.text)[1];
  const pag = await em2.context().newPage(); await pag.goto(U + legatura); await pag.getByRole("heading", { name: "Care e CUI-ul tău?" }).waitFor(); assert(!pag.url().includes("intra")); await em2.bringToFront(); await em2.evaluate(() => document.dispatchEvent(new Event("visibilitychange"))); await em2.getByRole("heading", { name: "Care e CUI-ul tău?" }).waitFor();
  const em3 = await nou(); await em3.goto(U + legatura); await em3.getByText("Codul nu este bun sau a expirat").waitFor(); console.log("intrarea cu email: bine");
  // Administrarea: fără card și fără pornire, cu acțiuni pe contul unui client; un client obișnuit nu o vede
  const ad = await nou(); await ad.goto(U + "/app/"); await camp(ad, "Emailul tău").fill("sef@gmail.com"); await but(ad, "Continuă cu emailul").click(); await ad.getByRole("heading", { name: "Verifică emailul" }).waitFor(); await camp(ad, "Codul din email").fill((await mesaj()).subject.slice(0, 6));
  await ad.getByRole("heading", { name: "Administrare" }).waitFor(); await ad.getByText("De la cont la plată").waitFor(); await poza(ad, "14-panou");
  { const nr = () => ad.locator(".grafic").first().locator(".coloanele > i").count(); assert.equal(await nr(), 30); await ad.getByRole("radio", { name: "12 luni" }).click(); await ad.waitForFunction(() => document.querySelector(".grafic .coloanele").children.length === 12);
    const pl = ad.locator(".grafic").nth(1).locator(".coloanele"), cap = ad.locator(".grafic").nth(1).locator("> small"); await pl.hover({ position: { x: 5, y: 50 } }); assert.match(await cap.textContent(), /^\S+ 20\d\d$/); await ad.mouse.move(2, 2); assert.match(await cap.textContent(), /dinainte|În ultimele/); }
  // Panoul plin, cu date de exemplu: doar pentru poze și ca să meargă întoarcerea la datele adevărate
  await ad.evaluate(async () => { window.fetchVechi = window.fetch; window.fetch = (u, o) => window.fetchVechi(String(u).startsWith("/web/admin?") ? u + "&exemplu=1" : u, o); }); await ad.getByRole("radio", { name: "30 de zile" }).click(); await ad.waitForFunction(() => document.querySelector(".cifre b").textContent.length > 10); await poza(ad, "14p-plin", true); await ad.setViewportSize({ width: 390, height: 844 }); await poza(ad, "14q-plin-telefon"); assert(await ad.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "panoul iese din ecran"); await ad.emulateMedia({ colorScheme: "dark" }); await poza(ad, "14r-plin-intunecat"); await ad.emulateMedia({ colorScheme: "light" }); await ad.setViewportSize({ width: 1280, height: 860 });
  await ad.evaluate(() => { window.fetch = window.fetchVechi; }); await ad.getByRole("radio", { name: "7 zile" }).click(); await ad.waitForFunction(() => document.querySelector(".grafic .coloanele").children.length === 7); await ad.getByRole("radio", { name: /^Clienți, / }).click(); await ad.getByText("maria@exemplu.ro").waitFor(); await poza(ad, "14-admin"); await ad.getByLabel("Caută după email").fill("MARIA"); await ad.getByText("ion@gmail.com").waitFor({ state: "detached" }); assert.equal(await ad.getByLabel("Caută după email").inputValue(), "MARIA");
  await ad.getByText("maria@exemplu.ro").click(); await ad.getByText("Dispozitive conectate").waitFor(); await poza(ad, "14a-client"); await ad.setViewportSize({ width: 390, height: 844 }); await poza(ad, "14b-client-telefon"); 
  // Aplicația văzută ca un client: date inventate, nicio cerere la server, iar la ieșire totul e ca înainte.
  { let cereri = 0; const vede = (r) => { if (r.url().includes("/web/")) cereri++; }; await but(ad, "Vezi ca el").click(); await ad.getByText("Așa vede maria@exemplu.ro").waitFor(); await ad.getByText("îți rămân după taxe").waitFor(); ad.on("request", vede); await poza(ad, "14d-ca-el"); await ad.goto(U + "/app/#/registru"); await ad.getByText("Studio Nord SRL").first().waitFor(); await ad.goto(U + "/app/#/setari"); await but(ad, "Ieși din cont").click(); await ad.locator("dialog").getByRole("button", { name: "Ieși" }).click(); await ad.getByText("doar o previzualizare").waitFor(); await but(ad, "Am înțeles").click(); assert.equal(cereri, 0); ad.off("request", vede); assert(await ad.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "previzualizarea iese din ecran");
    await ad.locator(".previz button").click(); await ad.getByText("Așa vede").waitFor({ state: "detached" }); await fetch(U + "/api/cod", { method: "POST", body: JSON.stringify({ email: "liber@exemplu.ro" }) }); await fetch(U + "/api/intra", { method: "POST", body: JSON.stringify({ email: "liber@exemplu.ro", cod: (await mesaj()).subject.slice(0, 6), dispozitiv: "Test" }) }); await ad.goto(U + "/app/#/admin"); await ad.getByRole("radio", { name: /^Clienți, / }).click(); await ad.getByText("liber@exemplu.ro").click(); await ad.getByText("Dispozitive conectate").waitFor(); await but(ad, "3 zile").click(); await poza(ad, "14e-zile"); await but(ad, "Salvează zilele").click(); await ad.getByText(/Acces gratuit până pe|Prima plată se mută/).waitFor(); await ad.getByRole("link", { name: "Înapoi" }).click(); await ad.getByText("maria@exemplu.ro").click(); await ad.getByText("Dispozitive conectate").waitFor(); }
  await but(ad, "Oprește reînnoirea").click(); await ad.locator("dialog").getByRole("button", { name: "Oprește reînnoirea" }).click(); await ad.getByText("Abonamentul nu se mai reînnoiește.").waitFor(); await but(ad, "Repornește abonamentul").waitFor();
  await but(ad, "Șterge contul").click(); await ad.locator("dialog").getByRole("button", { name: "Șterge contul" }).click(); await ad.getByText("Contul este șters.").waitFor(); await ad.getByText("maria@exemplu.ro").waitFor({ state: "detached" }); await ad.getByLabel("Caută după email").fill(""); await ad.getByText("ion@gmail.com").waitFor(); await poza(ad, "14c-admin-telefon"); assert(await ad.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "administrarea iese din ecran");
  await ad.getByText("Fac și evidența mea").click(); await ad.getByRole("heading", { name: "Care e CUI-ul tău?" }).waitFor(); await p.goto(U + "/app/#/admin"); await p.getByText("îți rămân după taxe").waitFor(); assert.equal(await p.getByText("Administrare").count(), 0); console.log("administrarea: bine");
  // Ieșirea și ștergerea
  await p.goto(U + "/app/#/setari"); await but(p, "Ieși din cont").click(); await p.locator("dialog").getByRole("button", { name: "Ieși" }).click(); await but(p, "Continuă cu Google").waitFor(); assert.equal((await p.context().cookies()).filter((c) => c.name.startsWith("__Host")).length, 0, "cookie-urile se șterg");
  await but(p, "Continuă cu Google").click(); await p.getByText("îți rămân după taxe").waitFor(); await p.goto(U + "/app/#/sterge"); await p.getByText("Am înțeles că nu se mai pot").click(); await but(p, "Șterge tot").click(); await p.getByText("au fost șterse").waitFor(); assert((await api("GET", "/cont", tel)).eroare);
  assert.deepEqual(erori, []); console.log("TOTUL BINE"); await b.close();
})().catch(async (e) => { console.error(e, globalThis.erori); let i = 0; for (const c of nav.contexts()) for (const q of c.pages()) await q.screenshot({ path: `${P}/oprit-${i++}.png` }).catch(() => {}); process.exit(1); });
