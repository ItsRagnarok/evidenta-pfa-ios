# Evidența PFA

Aplicație nativă iOS pentru evidența contabilă și estimarea taxelor la PFA, II și IF, în sistem real sau la normă de venit.

- `Core/`: motorul de calcul în Swift pur (bani, taxe 2025–2027, registru de încasări și plăți, termene, reguli de import).
- `App/`: aplicația SwiftUI (iOS 26+). Proiectul Xcode se generează cu XcodeGen din `project.yml`.

Datele stau criptate pe telefon, fără server propriu. Importul din Oblio merge direct la oblio.eu, doar pentru citire, iar cheia API se păstrează în Keychain. Documentele se citesc pe telefon; pentru facturile în valută se descarcă doar cursul BNR.

Teste:

```bash
swift test --package-path Core
```

Instrument de evidență. Sumele sunt estimări, nu consultanță fiscală sau contabilă. Datele din teste sunt fictive.

Copyright © 2026. Toate drepturile rezervate.
