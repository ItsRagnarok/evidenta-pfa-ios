// Abonamentul luat de pe iPhone, văzut în browser: serverul adevărat, cu starea pe care ar scrie-o după ce întreabă Apple.
const { chromium } = require("playwright"), assert = require("node:assert"), { om } = require("./unelte.cjs");
const [U, P] = process.argv.slice(2);
(async () => {
  require("node:fs").mkdirSync(P, { recursive: true }); const b = require("./ziua.cjs")(await chromium.launch()), erori = [];
  for (const tel of [false, true]) {
    const { p, du, scrie, but, foto, nimic, F } = await om(b, tel, U, P, erori), email = `nou-${F}@exemplu.ro`, cere = async (c) => { const r = await fetch(U + c); assert(r.ok, `${c} ${r.status}`); };
    const pune = async (q, apoi) => { await cere(`/test/apple?email=${email}&${q}`); if (apoi) await cere(apoi); await p.goto(U + "/app/#/acasa"); await p.reload(); await p.waitForTimeout(500); };
    const post = (r) => p.evaluate(async (r) => { const A = { "X-TinCont": "1", "Content-Type": "application/json" }; A["X-Cont"] = (await (await fetch("/web/cont", { headers: A })).json()).id; const q = await fetch("/web" + r, { method: "POST", headers: A, body: "{}" }); return [q.status, (await q.json()).eroare]; }, r);
    await pune("stare=active&plan=lunar"); await du("abonament"); await scrie("Abonament din App Store, activ"); await scrie("până pe 29 ianuarie 2027"); await nimic(/Stripe|29,99/); await foto("apple-activ");
    for (const r of ["/plata", "/portal", "/opreste", "/reia", "/retragere"]) { const [cod, e] = await post(r); assert.equal(cod, 409, r); assert.match(e, /iPhone/, r); }
    await pune("stare=active&opreste=1"); await du("abonament"); await scrie("Abonament din App Store, oprit"); await du("sterge"); await scrie("Se șterg definitiv"); await nimic(/Apple ia banii/);
    await pune("stare=trialing&zile=2"); await scrie("începe plata prin App Store"); await du("abonament"); await scrie("Zile gratuite din App Store"); await du("sterge"); await scrie("Abonamentul din App Store nu se oprește de aici");
    // Plata nu trece: fără card cât Apple mai încearcă, nici dacă noi i-am dat zile gratuite
    await pune("stare=past_due&zile=0"); await scrie("Plata din App Store nu a trecut."); await nimic(/^Plătește/); await but("Verifică din nou").click(); await scrie("Plata nu a ajuns încă");
    await pune("stare=past_due&zile=0", "/test/fara-card"); await du("abonament"); await scrie("Plata din App Store nu a trecut"); await scrie("Ai acces gratuit, încă"); await nimic(/Continuă la plată/); await foto("apple-picata-gratuit"); await du("sterge"); await scrie("Abonamentul din App Store nu se oprește de aici");
    // S-a terminat: se poate plăti cu cardul, iar ștergerea știe și pe contul închis dacă are facturi
    await pune("stare=canceled&zile=0"); await but(/^Plătește/).waitFor(); await nimic(/App Store/); await p.route("**/web/facturare", (r) => r.abort()); await p.getByText("Șterge contul").first().click(); await scrie("facturile făcute aici, dacă ai"); await foto("apple-sterge-inchis"); await p.unroute("**/web/facturare"); await p.reload(); await scrie("Se șterg definitiv"); await p.waitForTimeout(800); await nimic(/facturile făcute aici/);
    await p.context().close();
  }
  assert.deepEqual(erori, []); await b.close(); console.log("abonamentul din App Store, în browser: bine");
})().catch((e) => { console.error(e); process.exit(1); });
