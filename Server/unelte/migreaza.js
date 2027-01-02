// Pune într-o bază existentă doar ce lipsește din migrari/apple.sql. Se poate rula de oricâte ori.
import { readFileSync } from "node:fs";

export const MIGRARE = readFileSync(new URL("../migrari/apple.sql", import.meta.url), "utf8").replace(/^--.*$/gm, "").split(";").map((x) => x.trim()).filter(Boolean);
/** Instrucțiunile care mai trebuie, după coloanele pe care le are deja tabelul (PRAGMA table_info(conturi)). */
export const deRulat = (coloane) => MIGRARE.filter((s) => { const c = /ADD COLUMN (\w+)/.exec(s)?.[1]; return !c || !coloane.includes(c); });
/** DB: o bază D1. Totul intră odată sau deloc. */
export async function migreaza(DB) {
  const l = deRulat((await DB.prepare("PRAGMA table_info(conturi)").all()).results.map((c) => c.name));
  await DB.batch(l.map((s) => DB.prepare(s))); return l.length;
}
// node unelte/migreaza.js email creat ... : scrie pe ecran doar ce mai e de rulat, pentru coloanele date.
if (process.argv[1]?.endsWith("migreaza.js")) console.log(deRulat(process.argv.slice(2)).join(";\n") + ";");
