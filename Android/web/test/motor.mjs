// Motorul din browser dă exact ce dau Android și iPhone, pe cele 150 de evidențe.
import { readFileSync } from "node:fs"; import assert from "node:assert"; import { pathToFileURL } from "node:url";
const { probaMotor } = await import(pathToFileURL(process.argv[2]));
const cazuri = JSON.parse(readFileSync(new URL("../../core/src/test/resources/comparatie.json", import.meta.url)));
assert.equal(cazuri.length, 150);
cazuri.forEach((c, n) => {
  const r = JSON.parse(probaMotor(JSON.stringify(c.evidenta), c.an));
  assert.deepEqual({ net: r.net, nescazute: r.nescazute, taxe: r.taxe ?? null, termene: r.termene, csv: r.csv, fiscal: r.fiscal, fise: r.fise }, { net: c.net, nescazute: c.nescazute, taxe: c.taxe ?? null, termene: [...c.termene].sort(), csv: c.csv, fiscal: c.fiscal, fise: c.fise }, `cazul ${n}`);
  assert.ok(r.laFel, `scriere ${n}`);
});
console.log("motor: 150 de cazuri la fel, la ban");
