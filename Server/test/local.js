// Pornește serverul pe calculator, cu bază și depozit reale rulate local. Emailurile nu pleacă: ultimul se citește la /test/email.
import { createServer } from "node:http";
import { readFileSync } from "node:fs";
import { Miniflare } from "miniflare";
import server from "../src/index.js";
import { anafDeProba } from "./furnizori.js";

const mf = new Miniflare({ modules: true, script: "export default { fetch() { return new Response() } }", compatibilityDate: "2026-06-01", d1Databases: ["DB"] });
const b = await mf.getBindings();
let email;
const env = { DB: b.DB, EMAIL: { send: async (m) => { email = m; } }, CHEIE_DATE: Buffer.alloc(32, 7).toString("base64"), EXPEDITOR: "cont@exemplu.ro", PROBA_ORE: "24", ADMIN: "sef@exemplu.ro", ANAF_CLIENT: "client-proba", ANAF_SECRET: "secret-proba", ANAF_PORNIT: "1" };
for (const s of readFileSync(new URL("../schema.sql", import.meta.url), "utf8").replace(/--.*$/gm, "").split(";").filter((x) => x.trim())) await env.DB.prepare(s).run();
createServer(async (q, r) => {
  const bucati = []; for await (const x of q) bucati.push(x);
  const corp = Buffer.concat(bucati), u = new URL(q.url, "http://localhost");
  let a;
  if (u.pathname === "/cod") await env.DB.prepare("DELETE FROM limite").run(); // testele cer multe coduri de pe aceeași adresă
  if (u.pathname === "/test/email") a = Response.json(email);
  else if (u.pathname === "/test/expira") { await env.DB.prepare("UPDATE conturi SET proba_pana = 1 WHERE email = ?").bind(u.searchParams.get("email")).run(); a = new Response("ok"); }
  else if (u.pathname === "/test/iesiri") { await env.DB.prepare("DELETE FROM sesiuni").run(); a = new Response("ok"); }
  else a = await server.fetch(new Request(u, { method: q.method, headers: q.headers, body: corp.length ? corp : undefined }), env);
  r.writeHead(a.status, Object.fromEntries(a.headers)); r.end(Buffer.from(await a.arrayBuffer()));
}).listen(Number(process.argv[2] ?? 0), "127.0.0.1", function () { console.log(`PORT ${this.address().port}`); });
// ANAF de probă: o firmă și un PFA inventate. Restul cererilor merg mai departe.
{ const vechi = globalThis.fetch; const anaf = anafDeProba(); globalThis.fetch = async (u, o) => { const a = anaf.raspunde(String(u), o); if (a) return a; if (!String(u).startsWith("https://webservicesp.anaf.ro/")) return vechi(u, o); const cui = JSON.parse(o.body)[0].cui, nume = { 12345674: "MARIN ANA PERSOANĂ FIZICĂ AUTORIZATĂ", 10000008: "EXEMPLU SRL" }[cui]; return Response.json({ found: nume ? [{ date_generale: { cui, denumire: nume, adresa: "JUD. BIHOR, MUN. ORADEA", nrRegCom: "J2020000001057" }, adresa_domiciliu_fiscal: { ddenumire_Strada: "Str. Exemplu", dnumar_Strada: "1", ddenumire_Localitate: "Mun. Oradea", dcod_JudetAuto: "BH" }, inregistrare_scop_Tva: { scpTVA: false }, stare_inactiv: {} }] : [], notFound: [] }); }; }
