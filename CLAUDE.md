# ȚinCont: reguli de produs

1. **Pentru cine e.** Strict pentru cei care pot și au voie legal să își țină singuri evidența: PFA, II și IF, în partidă simplă sau la normă de venit. Nu pentru SRL sau alte firme cu contabilitate în partidă dublă.
2. **Fără contabil.** Aplicația nu trimite utilizatorul la un contabil și nu presupune că are unul. Dacă un caz nu e acoperit, spune clar ce lipsește și unde e regula oficială (ANAF, Codul fiscal).
3. **Calculele se verifică din surse oficiale.** Exemplele ANAF din `ExempleANAFTests` trebuie să iasă la leu. O regulă fiscală nouă vine cu sursa ei și cu test.
4. **Concret.** Fiecare obligație spune ce face utilizatorul, unde, cu ce sume și până când. Textele sunt în română simplă.
5. **Datele sunt ale clientului.** Fiecare client are contul lui, separat complet de ceilalți; telefonul lucrează pe copia lui și fără internet. Registrul de pe telefon nu pleacă niciodată în contul altcuiva. Fără reclame sau urmărire. Nimic nu intră în registru fără confirmare.
6. **Datele vechi se citesc mereu.** Câmpurile noi din `Evidenta` sunt opționale în fișier și au test cu o evidență veche.
7. **Proiecte separate.** Baza `evidenta-pfa` din Cloudflare e doar a acestei aplicații. Nu folosește și nu atinge bazele altor aplicații.
8. **iPhone și Android dau aceleași sume.** `ComparatieTests` (Swift) scrie cazurile, `ComparatieTest` (Kotlin) le verifică la ban. Orice schimbare de calcul se face în ambele.
9. **Repo public.** Doar date fictive. Niciodată extrase, facturi, CUI-uri sau chei reale.

## Unde e fiecare lucru

- `Core/`, `App/`: motorul Swift și aplicația de iPhone.
- `Android/core`, `Android/app`: motorul Kotlin și aplicația Android.
- `Server/`: conturi, sincronizare, abonament și facturare (Cloudflare Worker, D1). Teste: `npm test` în `Server`.
- Facturarea stă pe server, o singură dată: `facturare.js` (serii, emitere, stoc), `modele.js` și `pdf.js` (PDF-ul), `efactura.js` (XML pentru ANAF). Un document emis nu se mai schimbă. După orice schimbare a XML-ului se verifică din nou cu validatorul public ANAF.
- `primite.js`: facturile de la furnizori, aduse din e-Factura și ținute 12 luni. O factură primită devine cheltuială doar când omul spune că a plătit-o.
- `anaf.js`: legarea cu e-Factura și drumul fiecărei facturi (coloana `anaf`: detrimis, trimite, prelucrare, nesigur, ok, nok). O factură nu pleacă de două ori; un răspuns pierdut se caută la ANAF, nu se retrimite. Cât variabila `ANAF_PORNIT` lipsește, legătura o vede doar administratorul. Când se deschide tuturor, se scoate din `Site/pagini.js` propoziția „o deschidem treptat”. Nu scriem nicăieri că suntem aprobați de ANAF și nu folosim siglele lor.
- Numele vechi, „Evidența PFA”, a rămas în locurile tehnice care nu se pot schimba fără pierderi: repo, bundle id-ul de iPhone, baza și serverul `evidenta-pfa`.
- Cheia de semnare Android și cheia de criptare a datelor nu stau în repo. Fără prima nu se mai pot face actualizări; fără a doua datele clienților nu se mai pot citi.
