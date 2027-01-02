# ȚinCont: reguli

1. **Pentru cine.** Doar cine are voie să își țină singur evidența: PFA, II, IF și cabinete, neplătitori de TVA, fără angajați. Nu SRL.
2. **Fără contabil.** Nu trimitem omul la contabil. Dacă un caz nu e acoperit, spunem ce lipsește și unde e regula oficială.
3. **Calcule din surse oficiale.** Orice regulă fiscală vine cu sursă și test. `ExempleANAFTests` iese la leu.
4. **Concret.** Ce face omul, unde, cu ce sume, până când. Română simplă.
5. **Datele sunt ale clientului.** Conturi complet separate. Merge și fără internet. Fără reclame sau urmărire. Nimic nu intră în registru fără confirmare.
6. **Fișierele vechi se citesc mereu.** Câmpurile noi din `Evidenta` sunt opționale și au test cu o evidență veche.
7. **Aceleași sume peste tot.** Orice calcul se schimbă în ambele motoare; `ComparatieTests` și `ComparatieTest` verifică la ban.
8. **Repo public.** Doar date fictive. Fără facturi, CUI-uri sau chei reale. Cheile de semnare și de criptare stau în afara repo-ului; pierdute, nu se mai recuperează.
9. **Proiecte separate.** Nu atingem bazele altor aplicații.
10. **Publicare.** iPhone și Android rămân native. Întâi serverul, apoi aplicațiile. Ultima versiune Android care trece testele ajunge pe site.

## Unde e fiecare lucru

- `Core/`, `App/`, `UITests/`: motorul Swift, iPhone, probele lui.
- `Android/core`, `app`, `web`: motorul Kotlin, Android, browserul (același motor).
- `Site/`: prezentarea și probele de browser.
- `Server/`: conturi, sincronizare, abonament, facturare (`npm test`).
  - `facturare.js`, `modele.js`, `pdf.js`, `efactura.js`: un document emis nu se mai schimbă. După orice schimbare de XML, validatorul ANAF.
  - `primite.js`: facturile furnizorilor, 12 luni. Devin cheltuieli doar când omul spune că le-a plătit.
  - `anaf.js`: o factură nu pleacă de două ori; un răspuns pierdut se caută, nu se retrimite. Fără `ANAF_PORNIT`, doar administratorul vede legătura; la pornire se scoate „o deschidem treptat” din `Site/pagini.js`.
  - `apple.js`: abonamentul din App Store. Starea se cere mereu de la Apple, nu se ia de pe telefon. Cine are și Stripe nu plătește de două ori.
  - `recenzie.js`: conturile pentru verificarea App Store, doar cât există secretul `RECENZIE`.
  - `migrari/`: se rulează pe bază înainte de publicarea serverului.
  - `formular.js`: formularele 301, 390 și 700, luate de la ANAF.
- Nu scriem că suntem aprobați de ANAF și nu folosim siglele lor.
- Numele vechi, `evidenta-pfa`, rămâne la repo, bundle id, bază și server.
