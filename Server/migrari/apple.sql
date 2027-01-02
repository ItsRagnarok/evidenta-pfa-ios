-- Abonamentul din App Store, pentru o bază făcută înainte. Se rulează întâi, apoi se publică serverul.
-- Înainte de publicare, verifici că cele nouă coloane există: SELECT COUNT(*) FROM pragma_table_info('conturi') WHERE name LIKE 'apple_%' trebuie să dea 9.
-- Fără ele, cine plătește rămâne deschis, dar trimiterea facturilor la ANAF, panoul și cumpărările din App Store nu merg.
-- Serverul vechi merge și cu coloanele noi: nimic din ce există nu se schimbă și nu se șterge.
-- Rulat a doua oară, se oprește la prima linie cu „duplicate column name: apple_tx” și nu schimbă nimic.
-- unelte/migreaza.js pune doar ce lipsește, deci se poate rula oricând.
ALTER TABLE conturi ADD COLUMN apple_tx TEXT;
ALTER TABLE conturi ADD COLUMN apple_mediu TEXT;
ALTER TABLE conturi ADD COLUMN apple_stare TEXT;
ALTER TABLE conturi ADD COLUMN apple_plan TEXT;
ALTER TABLE conturi ADD COLUMN apple_pana INTEGER NOT NULL DEFAULT 0;
ALTER TABLE conturi ADD COLUMN apple_taxare INTEGER NOT NULL DEFAULT 0;
ALTER TABLE conturi ADD COLUMN apple_opreste INTEGER NOT NULL DEFAULT 0;
ALTER TABLE conturi ADD COLUMN apple_suma INTEGER NOT NULL DEFAULT 0;
ALTER TABLE conturi ADD COLUMN apple_semnat INTEGER NOT NULL DEFAULT 0;
CREATE UNIQUE INDEX IF NOT EXISTS conturi_apple ON conturi(apple_tx);
