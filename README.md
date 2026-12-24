# Evidența PFA

Aplicație nativă iOS pentru cei care își țin singuri evidența: PFA, II și IF, neplătitori de TVA, fără angajați. Calculează și taxele, în sistem real sau la normă de venit.

- `Core/`: motorul de calcul în Swift pur (bani, taxe 2025–2027, registru de încasări și plăți, termene, reguli de import).
- `App/`: aplicația SwiftUI (iOS 26+). Proiectul Xcode se generează cu XcodeGen din `project.yml`.

Datele stau criptate pe telefon, fără server propriu. Importul din Oblio merge direct la oblio.eu, doar pentru citire, iar cheia API se păstrează în Keychain. Documentele se citesc pe telefon; pentru facturile în valută se descarcă doar cursul BNR.

Calculele de taxe sunt verificate automat cu exemplele publicate de ANAF în ghidurile pentru activități independente.

Teste:

```bash
swift test --package-path Core
```

Instrument de evidență. Sumele sunt estimări, nu consultanță fiscală sau contabilă. Datele din teste sunt fictive.

Copyright © 2026. Toate drepturile rezervate.
