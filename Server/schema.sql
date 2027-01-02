CREATE TABLE IF NOT EXISTS conturi (
  id TEXT PRIMARY KEY, email TEXT NOT NULL UNIQUE, creat INTEGER NOT NULL, proba_pana INTEGER NOT NULL,
  client_stripe TEXT, abonament TEXT, stare TEXT, platit_pana INTEGER NOT NULL DEFAULT 0, se_opreste INTEGER NOT NULL DEFAULT 0, google TEXT,
  plan TEXT, taxare INTEGER NOT NULL DEFAULT 0, proba_luata INTEGER NOT NULL DEFAULT 0, a_platit INTEGER NOT NULL DEFAULT 0,
  -- Abonamentul din App Store, separat de cel Stripe. Într-o bază făcută înainte, coloanele se adaugă din migrari/apple.sql.
  apple_tx TEXT, apple_mediu TEXT, apple_stare TEXT, apple_plan TEXT, apple_pana INTEGER NOT NULL DEFAULT 0, apple_taxare INTEGER NOT NULL DEFAULT 0,
  apple_opreste INTEGER NOT NULL DEFAULT 0, apple_suma INTEGER NOT NULL DEFAULT 0, apple_semnat INTEGER NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS conturi_google ON conturi(google);
CREATE UNIQUE INDEX IF NOT EXISTS conturi_apple ON conturi(apple_tx);
CREATE TABLE IF NOT EXISTS coduri (email TEXT PRIMARY KEY, amprenta TEXT NOT NULL, expira INTEGER NOT NULL, incercari INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS sesiuni (amprenta TEXT PRIMARY KEY, cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, dispozitiv TEXT NOT NULL, creata INTEGER NOT NULL, folosita INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS sesiuni_cont ON sesiuni(cont);
CREATE TABLE IF NOT EXISTS evidente (cont TEXT PRIMARY KEY REFERENCES conturi(id) ON DELETE CASCADE, revizie INTEGER NOT NULL, date BLOB NOT NULL, la INTEGER NOT NULL);
-- Câte o copie pe zi, ultimele 60 de zile: o greșeală sau o ștergere se poate repara.
CREATE TABLE IF NOT EXISTS istoric (cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, zi INTEGER NOT NULL, revizie INTEGER NOT NULL, date BLOB NOT NULL, PRIMARY KEY (cont, zi));
CREATE TABLE IF NOT EXISTS documente (cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, id INTEGER NOT NULL, tip TEXT NOT NULL, marime INTEGER NOT NULL, amprenta TEXT NOT NULL, PRIMARY KEY (cont, id));
CREATE TABLE IF NOT EXISTS limite (cheie TEXT PRIMARY KEY, pana INTEGER NOT NULL, n INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS bucati (cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, id INTEGER NOT NULL, n INTEGER NOT NULL, date BLOB NOT NULL, PRIMARY KEY (cont, id, n));
-- Pentru panoul administratorului: doar sume și numere, fără legătură cu un client.
CREATE TABLE IF NOT EXISTS incasari (id TEXT PRIMARY KEY, la INTEGER NOT NULL, suma INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS zile (zi TEXT PRIMARY KEY, abonati INTEGER NOT NULL, activi INTEGER NOT NULL);
-- Facturarea. Datele stau criptate; la vedere rămân doar seria, numărul, ziua și ce trebuie ca numerele să nu se repete.
CREATE TABLE IF NOT EXISTS facturare (cont TEXT PRIMARY KEY REFERENCES conturi(id) ON DELETE CASCADE, date BLOB NOT NULL, sigla TEXT);
CREATE TABLE IF NOT EXISTS sigle (cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, id TEXT NOT NULL, date BLOB NOT NULL, PRIMARY KEY (cont, id));
CREATE TABLE IF NOT EXISTS serii (cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, serie TEXT NOT NULL, tip TEXT NOT NULL, urmator INTEGER NOT NULL, cifre INTEGER NOT NULL, implicita INTEGER NOT NULL DEFAULT 0, inchisa INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (cont, serie));
-- Un document emis nu se mai schimbă (date). Plățile, trimiterile și storno-ul stau separat (stare), cu număr de revizie.
CREATE TABLE IF NOT EXISTS facturi (id TEXT PRIMARY KEY, cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, tip TEXT NOT NULL, serie TEXT NOT NULL, numar INTEGER NOT NULL, emisa TEXT NOT NULL, creat INTEGER NOT NULL, cheie TEXT NOT NULL, date BLOB NOT NULL, stare BLOB NOT NULL, rev INTEGER NOT NULL DEFAULT 0, deschisa INTEGER NOT NULL DEFAULT 0, anaf TEXT, UNIQUE (cont, serie, numar), UNIQUE (cont, cheie));
CREATE INDEX IF NOT EXISTS facturi_lista ON facturi(cont, emisa, creat);
-- Clienții și produsele. Amprenta spune dacă fișa există deja, fără să o arate.
CREATE TABLE IF NOT EXISTS fise (id TEXT PRIMARY KEY, cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, fel TEXT NOT NULL, amprenta TEXT NOT NULL, date BLOB NOT NULL, stearsa INTEGER NOT NULL DEFAULT 0, UNIQUE (cont, fel, amprenta));
-- Gestiunea: fiecare intrare și ieșire, în miimi. Stocul e suma lor.
CREATE TABLE IF NOT EXISTS miscari (id TEXT PRIMARY KEY, cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, produs TEXT NOT NULL, zi TEXT NOT NULL, cant INTEGER NOT NULL, factura TEXT, la INTEGER NOT NULL, date BLOB NOT NULL);
CREATE INDEX IF NOT EXISTS miscari_produs ON miscari(cont, produs, zi);
-- Legătura cu ANAF a fiecărui cont: cheile de acces, criptate. anaf_stari ține legările pornite și neterminate, 30 de minute.
CREATE TABLE IF NOT EXISTS anaf (cont TEXT PRIMARY KEY REFERENCES conturi(id) ON DELETE CASCADE, date BLOB NOT NULL, expira INTEGER NOT NULL, pana INTEGER NOT NULL, stare TEXT NOT NULL, lacat INTEGER NOT NULL DEFAULT 0, primite_la INTEGER NOT NULL DEFAULT 0, primite_pana INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS anaf_stari (amprenta TEXT PRIMARY KEY, cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, expira INTEGER NOT NULL);
-- Arhiva primită de la ANAF: factura și sigiliul ei. ANAF o ține doar 60 de zile.
CREATE TABLE IF NOT EXISTS sigilii (factura TEXT PRIMARY KEY, cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, date BLOB NOT NULL);
CREATE INDEX IF NOT EXISTS facturi_anaf ON facturi(anaf) WHERE anaf IS NOT NULL;
-- Facturile primite de la furnizori, 12 luni. id e numărul mesajului de la ANAF; arhiva stă în bucati, cu același id.
CREATE TABLE IF NOT EXISTS primite (cont TEXT NOT NULL REFERENCES conturi(id) ON DELETE CASCADE, id INTEGER NOT NULL, emisa TEXT NOT NULL, creat INTEGER NOT NULL, stare TEXT NOT NULL, incercari INTEGER NOT NULL DEFAULT 0, marime INTEGER NOT NULL DEFAULT 0, date BLOB NOT NULL, PRIMARY KEY (cont, id));
CREATE INDEX IF NOT EXISTS primite_creat ON primite(creat);
