# ȚinCont

Aplicații native pentru iPhone și Android, pentru cei care își țin singuri evidența: PFA, II, IF și cabinete ale profesiilor liberale, neplătitori de TVA, fără angajați. Calculează și taxele, în sistem real sau la normă de venit.

- `Core/`: motorul de calcul în Swift pur (bani, taxe 2025–2027, registru de încasări și plăți, termene, reguli de import).
- `App/`: aplicația de iPhone, SwiftUI (iOS 26+). Proiectul Xcode se generează cu XcodeGen din `project.yml`.
- `Android/`: aplicația Android (Android 9+), Kotlin și Jetpack Compose. Motorul ei dă aceleași sume la ban, verificat automat.
- `Android/web/`: aplicația din browser (tincont.electrofield.ro/app), cu exact motorul din `Android/core`, compilat pentru browser. Se construiește cu `construieste.sh`; proba completă e în `Site/test/`.
- `Site/`: pagina de prezentare, ajutorul, termenii și confidențialitatea; tot ea trece aplicația spre server, la `/api/`. `pagini.js` scrie paginile, `incarca.py` urcă paginile și APK-urile. La fiecare versiune nouă de Android se urcă ambele APK-uri și `versiune.json`.
- `Server/`: conturile clienților, sincronizarea și abonamentul, prin Stripe sau Apple. Fiecare cont e separat și criptat cu cheia lui.
- `AppStore/`: `text.md` are tot ce se completează în App Store Connect. `verifica.py` verifică textele, `arhiva.py` aplicația, iar `capturi.py` alege pozele.

Datele stau pe telefon și se păstrează și în contul clientului, pe iPhone, Android și în browser. De pe telefon, legătura cu Oblio (încasări, facturi neplătite, emitere, trimitere în SPV) merge direct la oblio.eu și nu schimbă nimic acolo fără confirmare, iar cheia API se păstrează criptat, doar pe telefon. Documentele se citesc pe telefon; pentru facturile în valută se descarcă doar cursul BNR.

Calculele de taxe sunt verificate automat cu exemplele publicate de ANAF în ghidurile pentru activități independente.

Teste:

```bash
swift test --package-path Core
```

```bash
cd Server && npm ci && npm test
```

```bash
cd Android && ./gradlew test
```

Trimiterea în App Store pornește doar de mână, din Actions, App Store: `capturi` face pozele, `arhiva` doar verifică, iar `trimite` așteaptă aprobarea în mediul `app-store`, unde stau cheile.

Instrument de evidență, independent de ANAF. Sumele sunt estimări, nu consultanță fiscală sau contabilă. Datele din teste sunt fictive.

Copyright © 2026. Toate drepturile rezervate.
