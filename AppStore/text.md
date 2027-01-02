# ȚinCont în App Store

Tot ce se completează în App Store Connect, în ordinea ecranelor. Ecranele sunt în engleză, deci câmpurile au numele de acolo.

Fișierul e public. Ce e între `[PARANTEZE]` se scrie doar în App Store Connect: numele, telefonul, adresa și codurile conturilor de probă. Lungimile, cuvintele interzise și lista de date se verifică așa:

```bash
python3 AppStore/verifica.py
```

## 1. Business

- **Agreements:** semnezi Paid Apps Agreement, cu banca și datele fiscale. Trebuie să fie Active înainte de prima probă de cumpărare.
- **Compliance, Digital Services Act:** Yes, I'm a trader. Adresa, telefonul și emailul apar pe pagina aplicației.
- **DAC7:** No.
- **Small Business Program:** te înscrii separat, după ce contractul e Active.

## 2. Apps, +, New App

| Câmp | Valoare |
|---|---|
| Platforms | iOS |
| Name | ȚinCont: evidență PFA |
| Primary Language | Romanian |
| Bundle ID | ro.evidentapfa.EvidentaPFA |
| SKU | tincont-ios |
| User Access | Full Access |

## 3. General, App Information

Adaugi și limba English (U.K.): în România, App Store o arată celor cu telefonul în engleză.

### Name (RO), max 30 caractere

```text
ȚinCont: evidență PFA
```

### Subtitle (RO), max 30 caractere

```text
Registru, facturi și taxe
```

### Name (EN), max 30 caractere

```text
ȚinCont: PFA bookkeeping
```

### Subtitle (EN), max 30 caractere

```text
Ledger, invoices and deadlines
```

| Câmp | Valoare |
|---|---|
| Category, Primary | Business |
| Category, Secondary | Finance |
| Content Rights | Yes, it contains, shows, or accesses third-party content, și confirmi că ai dreptul: registrul public ANAF și cursurile BNR și BCE |
| License Agreement | Apple's Standard License Agreement |
| App Store Server Notifications, Production Server URL | `https://tincont.electrofield.ro/api/apple/anunturi`, Version 2 |
| App Store Server Notifications, Sandbox Server URL | `https://tincont.electrofield.ro/api/apple/anunturi`, Version 2 |

Dacă apare **Digital Goods and Services in Your Apps**: folosește doar Apple In-App Purchase. Pentru Uniunea Europeană, răspunsul nu se mai poate schimba 12 luni.

## 4. General, App Information, Age Ratings

| Întrebare | Răspuns |
|---|---|
| Parental Controls | No |
| Age Assurance | No |
| Unrestricted Web Access | No |
| User-Generated Content | No |
| Social Media | No |
| Messaging and Chat | No |
| Shared Location | No |
| Advertising | No |
| Profanity or Crude Humor | None |
| Horror/Fear Themes | None |
| Alcohol, Tobacco, or Drug Use or References | None |
| Dating and Relationships | No |
| Medical or Treatment Information | None |
| Health or Wellness Topics | No |
| Mature or Suggestive Themes | None |
| Sexual Content or Nudity | None |
| Graphic Sexual Content and Nudity | None |
| Cartoon or Fantasy Violence | None |
| Realistic Violence | None |
| Prolonged Graphic or Sadistic Realistic Violence | None |
| Guns or Other Weapons | None |
| Gambling | No |
| Simulated Gambling | None |
| Contests | None |
| Loot Boxes | No |
| Age Categories and Override | Not Applicable |

Rezultatul trebuie să fie 4+.

## 5. General, App Privacy

**Privacy Policy URL**, la ambele limbi: `https://tincont.electrofield.ro/confidentialitate`

**Do you or your third-party partners collect data from this app?** Yes, we collect data from this app.

La fiecare tip de mai jos: **Linked to the user's identity:** Yes. **Used for tracking:** No. Aceeași listă e în `App/PrivacyInfo.xcprivacy`.

| Tip | Cheia din PrivacyInfo | Purposes | De ce |
|---|---|---|---|
| Name | Name | App Functionality | numele activității, clienții de pe facturi |
| Email Address | EmailAddress | App Functionality | intrarea în cont |
| Phone Number | PhoneNumber | App Functionality | telefonul de pe facturi, dacă îl scrii |
| Physical Address | PhysicalAddress | App Functionality | adresa de pe facturi |
| Payment Info | PaymentInfo | App Functionality | IBAN-ul de pe facturi; cardul nu ajunge la noi |
| Other Financial Info | OtherFinancialInfo | App Functionality | încasări, plăți, salarii, taxe |
| Photos or Videos | PhotosorVideos | App Functionality | pozele bonurilor |
| Other User Content | OtherUserContent | App Functionality | documente, facturi, clienți, produse |
| User ID | UserID | App Functionality | codul contului |
| Device ID | DeviceID | App Functionality | amprenta adresei IP, cam o zi, împotriva ghicirii codurilor |
| Purchase History | PurchaseHistory | App Functionality, Analytics | starea abonamentului, câți abonați sunt |
| Product Interaction | ProductInteraction | App Functionality, Analytics | ziua ultimei folosiri, câți folosesc aplicația |

La toate celelalte tipuri, nebifat: Other User Contact Info, Health, Fitness, Credit Info, Precise Location, Coarse Location, Sensitive Info, Contacts, Emails or Text Messages, Audio Data, Gameplay Content, Customer Support, Browsing History, Search History, Advertising Data, Other Usage Data, Crash Data, Performance Data, Other Diagnostic Data, Environment Scanning, Hands, Head, Other Data Types.

La sfârșit apeși Publish.

## 6. Monetization, Pricing and Availability

| Câmp | Valoare |
|---|---|
| Price Schedule, Base Country or Region | Romania |
| Price | 0,00 (aplicația se descarcă gratuit, plata e abonamentul) |
| App Availability | Specific Countries or Regions: Romania |
| Make available in future countries or regions | nebifat |
| Tax Category | App Store software |
| iPhone and iPad Apps on Apple Silicon Macs, Apple Vision Pro | nebifat |

## 7. Monetization, Subscriptions

Numele abonamentelor nu pot avea diacritice, așa că aici scriem TinCont.

| Câmp | Valoare |
|---|---|
| Subscription Group Reference Name | TinCont |
| App Name în pagina de abonamente | Use App Name |
| Levels | ambele abonamente la nivelul 1 |

### Subscription Group Display Name (RO), max 30 caractere

```text
TinCont
```

### Subscription Group Display Name (EN), max 30 caractere

```text
TinCont
```

### Abonamentele

| Câmp | Lunar | Anual |
|---|---|---|
| Reference Name | TinCont lunar | TinCont anual |
| Product ID | ro.evidentapfa.pro.lunar | ro.evidentapfa.pro.anual |
| Subscription Duration | 1 Month | 1 Year |
| Availability | Romania | Romania |
| Subscription Price | 29,99 lei, Romania | 249,99 lei, Romania |
| Introductory Offer | Free, 3 Days, Romania, fără dată de sfârșit | Free, 3 Days, Romania, fără dată de sfârșit |
| Tax Category | Match to parent app | Match to parent app |
| Family Sharing | oprit, nu se mai poate opri după pornire | oprit |
| Multiseat purchases | No, don't allow | No, don't allow |
| Billing Grace Period | oprit | oprit |
| App Review Screenshot | ecranul de abonament de pe iPhone | ecranul de abonament de pe iPhone |

### Display Name lunar (RO), max 30 caractere

```text
TinCont lunar
```

### Description lunar (RO), max 45 caractere

```text
Registru, facturi și taxe, timp de o lună
```

### Display Name anual (RO), max 30 caractere

```text
TinCont anual
```

### Description anual (RO), max 45 caractere

```text
Registru, facturi și taxe, timp de un an
```

### Display Name lunar (EN), max 30 caractere

```text
TinCont monthly
```

### Description lunar (EN), max 45 caractere

```text
Ledger, invoices and taxes for one month
```

### Display Name anual (EN), max 30 caractere

```text
TinCont yearly
```

### Description anual (EN), max 45 caractere

```text
Ledger, invoices and taxes for one year
```

### Review Notes la ambele abonamente, max 4000 caractere

```text
Both subscriptions unlock the same full app; only the duration differs. To see the purchase screen, sign in with review account 2 from the App Review notes. The screen shows the price, period, renewal terms, Restore Purchases, Terms and Privacy.
```

## 8. iOS App, versiunea 1.0.0

**Screenshots**, doar iPhone: 6 până la 8 poze, 1206 × 2622. Dacă Apple cere și ecranul mare, 1320 × 2868. Ies din Actions, App Store, `capturi`, cu date inventate. Aceleași poze la ambele limbi.

### Promotional Text (RO), max 170 caractere

```text
Vezi cât îți rămâne din ce ai încasat, cât pui deoparte pentru taxe și ce ai de făcut până la următorul termen. Registrul și facturile stau în același loc.
```

### Description (RO), max 4000 caractere

```text
Ai PFA, II, IF sau un cabinet și îți ții singur evidența? ȚinCont îți arată cât ai încasat, cât pui deoparte pentru taxe și cât îți rămâne. Apoi îți spune ce ai de făcut, unde, cu ce sume și până când.

PENTRU CINE E
PFA, II, IF și cabinete, neplătitori de TVA, fără angajați. Nu e pentru SRL. Verifici înainte să te abonezi dacă ți se potrivește.

REGISTRUL
• Scrii încasările și plățile, iar aplicația îți spune ce se scade și de ce
• Fotografiezi bonul sau alegi PDF-ul. Suma, data și furnizorul se citesc pe telefon, iar tu le verifici
• Imporți extrasul bancar în format CSV, CAMT.053 sau MT940 și confirmi ce intră în registru
• Sumele în valută se trec în lei la cursul BNR

TAXELE
• CAS, CASS și impozit estimate, la sistem real sau la normă de venit
• Valorile pentru Declarația unică, gata de copiat. Declarația o depui tu
• Termenele tale, cu pași de bifat
• Notificări înainte de termen, dacă le ceri

FACTURILE
• Facturi, proforme, chitanțe și storno, cu seria, sigla și culoarea ta
• Vezi cine nu a plătit, iar banii primiți îi treci direct în registru
• Clienți, produse și stoc
• Fișierul pentru RO e-Factura, pe care îl încarci tu în SPV

DOCUMENTELE
• Registrul de încasări și plăți, inventarul și registrul de evidență fiscală, în PDF

CONTUL ȘI DATELE TALE
• Intri cu adresa de email și un cod. Nu ai nevoie de parolă
• Datele stau pe telefon și, criptate, în contul tău, ca să le găsești și pe alt dispozitiv
• Registrul merge și fără internet. Facturile au nevoie de internet
• Fără reclame și fără urmărire
• Poți bloca aplicația cu Face ID
• Exporți o copie oricând și ștergi contul din Setări

ABONAMENTUL
Aplicația se folosește cu abonament, pe o lună sau pe un an, cu tot inclus. Dacă ai dreptul la o perioadă gratuită, vezi cât ține și cât plătești după ea înainte să confirmi. Plata se face prin contul tău Apple. Abonamentul se reînnoiește singur dacă nu îl oprești cu cel puțin 24 de ore înainte de sfârșitul perioadei. Îl oprești din setările contului Apple. După ce se termină, datele rămân în cont: exporți registrul și salvezi facturile în PDF.

ȚinCont este un program independent. Nu este făcut, aprobat sau recomandat de ANAF ori de altă instituție. Sumele sunt estimări. Verifică-le înainte să depui.

Termeni: https://tincont.electrofield.ro/termeni
Licența Apple: https://www.apple.com/legal/internet-services/itunes/dev/stdeula/
Confidențialitate: https://tincont.electrofield.ro/confidentialitate
```

### Keywords (RO), max 100 octeți

```text
contabilitate,impozit,cass,d212,declaratie unica,incasari,plati,chitanta,proforma,extras,norma,stoc
```

### Promotional Text (EN), max 170 caractere

```text
See what is left from your income, how much to set aside for tax and what to do before the next deadline. The app is in Romanian, for sole traders in Romania.
```

### Description (EN), max 4000 caractere

```text
ȚinCont is for people in Romania who run a PFA, II, IF or an individual practice and keep their own books. It shows what you earned, how much to set aside for tax and what is left. Then it tells you what to do, where, with what amounts and by when.

The app is in Romanian only and follows Romanian tax rules.

WHO IT IS FOR
PFA, II, IF and individual practices that are not registered for VAT and have no employees. It is not for companies (SRL). You can check whether it suits you before you subscribe.

LEDGER
• Write down income and expenses and see what is deductible and why
• Photograph a receipt or choose a PDF. The amount, date and supplier are read on your iPhone and you check them
• Import a bank statement as CSV, CAMT.053 or MT940 and confirm what goes into the ledger
• Foreign currency amounts are converted to lei at the National Bank of Romania rate

TAXES
• Estimated CAS, CASS and income tax, for actual income or fixed income norm
• Values for the yearly return (Declarația unică), ready to copy. You file it yourself
• Your deadlines, with steps to tick off
• Reminders before each deadline, if you ask for them

INVOICES
• Invoices, proformas, receipts and credit notes with your own series, logo and colour
• See who has not paid and add payments straight to the ledger
• Clients, products and stock
• The RO e-Factura file, which you upload yourself

DOCUMENTS
• The income and expense ledger, the inventory and the tax register, as PDF

YOUR ACCOUNT AND DATA
• Sign in with your email address and a code. No password
• Your data stays on your iPhone and, encrypted, in your account, so you find it on another device
• The ledger works offline. Invoices need an internet connection
• No ads and no tracking
• Lock the app with Face ID
• Export a copy at any time and delete your account in Settings

SUBSCRIPTION
The app needs a subscription, monthly or yearly, with everything included. If you are eligible for a free period, you see how long it lasts and what you pay afterwards before you confirm. Payment is charged to your Apple Account. The subscription renews automatically unless you cancel at least 24 hours before the end of the period. You cancel it in your Apple Account settings. After it ends, your data stays in your account: you can export the ledger and save your invoices as PDF.

ȚinCont is an independent program. It is not made, approved or recommended by ANAF, the Romanian tax office, or by any other institution. Amounts are estimates. Check them before you file.

Terms: https://tincont.electrofield.ro/termeni
Apple licence: https://www.apple.com/legal/internet-services/itunes/dev/stdeula/
Privacy: https://tincont.electrofield.ro/confidentialitate
```

### Keywords (EN), max 100 octeți

```text
accounting,sole trader,romania,receipt,scanner,income,expenses,tax,cass,d212,bank statement,proforma
```

| Câmp | Valoare |
|---|---|
| Support URL, la ambele limbi | `https://tincont.electrofield.ro/ajutor` |
| Marketing URL | gol |
| Version | 1.0.0 |
| Copyright | 2027 [NUMELE TITULARULUI] |
| Build | cel trimis din Actions, App Store, `trimite` |
| Export compliance | nu întreabă: răspunsul e deja în aplicație |

### App Review Information

| Câmp | Valoare |
|---|---|
| Sign-in required | bifat |
| User name | [EMAIL_ACTIV] |
| Password | [COD_ACTIV] |
| First name, Last name, Phone number, Email | [CONTACTUL TITULARULUI], telefonul cu +40 |

Conturile sunt cele din secretul `RECENZIE` al serverului. Folosești adrese greu de ghicit: după 20 de coduri greșite într-o zi, adresa se blochează până a doua zi. Înainte de trimitere intri tu cu ele, pe iPhone.

După aprobare:

1. Ștergi secretul `RECENZIE` sau pui alte coduri. Cine a intrat deja rămâne conectat.
2. În Administrare ștergi ambele conturi. Dacă vrei să le păstrezi, apeși la fiecare „Deconectează toate dispozitivele” și „Oprește accesul gratuit”.

Accesul contului activ se închide oricum la 30 de zile după ultima intrare.

### Review Notes, max 4000 octeți

```text
WHAT IT IS
TinCont is a bookkeeping and invoicing tool for Romanian sole traders (PFA, II, IF, individual practices) who legally keep their own single-entry books. It is not for companies, VAT payers or employers. The interface is in Romanian because the forms and laws it covers exist only in Romania. It is offered only in Romania and works the same for every user.

It does not move money, hold funds, give loans, trade or file tax returns. It keeps records and shows estimates; the user checks and files everything. It is independent and has no partnership with ANAF, the Romanian tax office. This is stated in Settings and in the description. The developer is a registered Romanian sole trader and sells the app under their own legal name.

SIGN IN (email and a 6-digit code, no password)
These two review accounts get no email; the code is fixed.
1. Full access, fictional data: [EMAIL_ACTIV], code [COD_ACTIV]
2. Expired access, to test the purchase: [EMAIL_EXPIRAT], code [COD_EXPIRAT]
Type the email, tap "Continuă cu emailul", then type the code. If you delete account 1, signing in again creates it again with its sample data.
An account is needed because the ledger, invoices and their legal numbering are kept in sync between devices. "Vezi cu date de exemplu" on the first screen shows the app with sample data, without an account.

WHAT TO TRY (account 1)
- Acasă (Home): income, estimated taxes, what is left, to-do list.
- Registru (Ledger): entries by month, with PDF and CSV export.
- Adaugă (+): "Fotografiază un bon" scans a receipt; text is read on the device. "Încasare" is income, "Plată" is an expense, "Extras bancar" imports a bank statement file.
- Facturi (Invoices): "Factură nouă" creates an invoice, "Emite" issues it. The RO e-Factura file is exported for the user to upload; the app does not send it.
- Taxe (Taxes): estimates with the calculation, values for the yearly return, deadlines and reminders.
- Settings (the initial on Home): subscription, Face ID, devices, "Ajutor" (help), "Scrie-ne" (contact), privacy, terms and "Șterge contul" (delete account).

SUBSCRIPTION
Auto-renewable, monthly or yearly, sold in the app only through In-App Purchase. Account 2 opens on "Contul este închis" (account closed), where you can buy or tap "Restaurează abonamentul" (Restore Purchases). Export, issued invoices, delete account and sign out work there without paying.
Please test the purchase only with account 2. One App Store subscription belongs to one TinCont account. If you already subscribed from another account with the same Apple Account, sign in to that account or use another sandbox account.
People who subscribed on our website can sign in and use the app, under guideline 3.1.3(b).

NEW ACCOUNT
After signing in with any other email, the app first asks for the Romanian tax ID (CUI), so that people the app does not suit never pay. Tap "Completez singur" to fill it in without a tax ID. The purchase screen comes next.

OPTIONAL
Users of Oblio, a Romanian invoicing service, can link their own account with their own API key. It is not needed for anything else.

EXTERNAL SERVICES
Our server on Cloudflare (accounts, sync, invoices). The public ANAF business registry: one lookup for the tax ID the user types, to fill in their profile or an invoice; we build no database from it. Public exchange rates from the National Bank of Romania and the ECB. No ads, analytics SDKs, tracking or AI services.

PERMISSIONS
Camera: receipts and invoices. Face ID: optional lock. Notifications: optional deadline reminders.

TESTED ON
[MODELUL IPHONE, VERSIUNEA IOS]
```

| Câmp | Valoare |
|---|---|
| App Store Version Release | Manually release this version |

## 9. Trimiterea

1. Actions, App Store, Run workflow, `trimite`. Aprobi jobul care așteaptă.
2. TestFlight, Internal Testing: instalezi pe iPhone și încerci intrarea, cumpărarea, restaurarea, oprirea și ștergerea contului. Plățile de acolo nu iau bani.
3. Versiunea 1.0.0, grupul de abonamente și cele două abonamente: **Add for Review**, toate în aceeași trimitere.
4. **Submit for Review.** Dacă Apple întreabă ceva, răspunzi în App Review. Trimiți din nou doar dacă trebuie alt build.
5. După aprobare: **Release This Version.**
