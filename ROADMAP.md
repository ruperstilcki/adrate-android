# AdRate: roadmap

> Šta i kako je opisano u [SPEC.md](SPEC.md). Ovde stoji **redosled**.
> Faze idu redom, a svaka se završava aplikacijom koja radi.
> **Trenutno:** kod za faze 0–6 je napisan i prolazi build, lint i testove. Sledeće su nalozi (Supabase, Google OAuth), pa testiranje na telefonu i zatvoreno testiranje na Play-u.
> **Stanje 23. 12. 2026:** Supabase projekat `adrate` i Web OAuth klijent rade (na njima od 6. 12. radi i web verzija, https://adrate.pages.dev, repo `web/`). Sve CI tajne su postavljene, a svaki push na `main` šalje AAB na Closed testing – Alpha kao nacrt (`PLAY_RELEASE_STATUS=draft`). Play API (23. 12.): na Alpha je izdanje 0.1.0 (12) sa statusom „completed“ (isti build i na internom testiranju), a 0.2.0 (15) stoji kao nacrt; da li je prvi pregled završen, pa `PLAY_RELEASE_STATUS` treba obrisati — proveriti.

| Faza | Cilj | Status |
|---|---|---|
| 0 | Osnova projekta | ✅ |
| 1 | Nalozi i prijava | 🔄 kod gotov; Supabase i Web OAuth rade; ostaju Android OAuth klijenti i prvi admin (proveriti) |
| 2 | Admin postavljanje reklama | 🔄 kod gotov; testirati na telefonu |
| 3 | Gledanje, ocena i poeni | 🔄 kod gotov; testirati na telefonu |
| 4 | Komentari i moderacija | 🔄 kod gotov; testirati na telefonu |
| 5 | Profil i statistika | 🔄 kod gotov; testirati na telefonu |
| 6 | Monetizacija | 🔄 kod gotov; AdMob ID-jevi postavljeni; fali `app-ads.txt` |
| 7 | Objava | 🔄 0.1.0 (12) na Alpha; CI šalje nacrte (0.2.0 (15)); pregled proveriti |

---

## Faza 0: Osnova projekta

- [x] Git repozitorijum (`main`), Gradle kostur iz DokuFlow-a, verzija iz `gradle.properties` / taga
- [x] `AdRateApp`, `AppContainer`, `AppLocale`, tema, ikonica
- [x] Stringovi: engleski i srpski latinica (uz `plurals`)
- [x] SPEC.md i ROADMAP.md
- [x] `supabase/` (config, migracije, pgTAP testovi)
- [x] Release build sa R8 prolazi

## Faza 1: Nalozi i prijava

- [x] Migracija `core`: profili, poeni, ledger, `app_config`, `admin_settings`, RLS, onboarding, brisanje naloga
- [x] Google prijava (Credential Manager + Supabase ID token), odjava, ekran „nije podešeno“
- [x] Onboarding (nadimak, 18+, uslovi, opciona demografija), ban ekran, „potrebno ažuriranje“
- [x] Podešavanja: jezik, blokirani, pravne stranice, verzija, odjava, brisanje naloga
- [x] **Ti:** Supabase projekat (EU, Frankfurt), pa `supabase link` i `supabase db push` (play/README.md §2)
  - Projekat je povezan (`supabase/.temp`), a web verzija na njemu radi od 6. 12. Proveriti region: adresa pooler-a je `eu-central-2` (Cirih), ne Frankfurt.
- [ ] **Ti:** Google Cloud OAuth: Web klijent + Android klijenti (debug, upload i Play App Signing SHA-1) (play/README.md §3)
  - Web klijent radi (prijava na webu). Android klijente proveriti u Google Cloud-u.
- [x] **Ti:** u `local.properties` upisati `supabase.url`, `supabase.key`, `google.webClientId`
- [ ] **Ti:** prijaviti se jednom, pa sebe postaviti za admina u SQL editoru
- [x] Objaviti `play/site/privacy-policy.html`, `terms.html`, `account-deletion.html` (GitHub Pages)

**Gotovo kad:** prijava, onboarding, odjava i brisanje naloga rade na telefonu (debug i release).

## Faza 2: Admin postavljanje reklama

- [x] Migracija `ads` + Storage bucket-i i politike
- [x] Izbor MP4, čitanje metapodataka, provera (5–120 s, ≤ 50 MB), upload sa napretkom u pozadini
- [x] Lista reklama, izmena, uključivanje/isključivanje, pregled sa premotavanjem
- [ ] Na telefonu: postaviti 3 reklame (720p, ~2 Mbps), pregledati i uključiti

## Faza 3: Gledanje, ocena i poeni

- [x] Migracija `watch_rate`: `start_view`, `complete_view` (serverski sat), `submit_rating` (limit, budžet, idempotentno), feed, moje ocene
- [x] Plejer bez premotavanja (`NoSeekPlayer`), `WatchTracker`, keš 150 MB, pauza u pozadini, upozorenje pri izlasku
- [x] Ekran za ocenu: zvezdice, like/dislike, oznake, „zašto“, javni komentar
- [x] Feed sa dnevnim napretkom, „Moje ocene“
- [x] Sajt oglašivača posle gledanja (6. 12. 2026, SPEC §7.6): migracija `ad_website`, `record_site_visit`, broj posetilaca u admin statistici
- [ ] Ručni test (matrica ispod)

## Faza 4: Komentari i moderacija

- [x] Migracija `comments`: vidljivost posle ocene, odgovori, lajkovi, prijave (3 → sakriveno), blokiranje, ban
- [x] Ekran komentara sa prosekom, odgovorima, lajkom, prijavom, blokiranjem i brisanjem, plus „Sledeća reklama“
- [x] Admin: prijavljeni komentari (sakrij, odbaci, suspenduj)
- [ ] **Ti:** posle ove faze pokrenuti Play zatvoreno testiranje (12 testera, 14 dana), paralelno sa fazama 5–6

## Faza 5: Profil i statistika

- [x] Profil: stanje, nivo, statistika, izmena profila, istorija poena
- [x] Migracija `stats`: `ad_summary` (posle ocene), `admin_ad_stats`, `admin_ad_details` (oznake, uzrast, pol, razlozi)
- [x] Admin statistika reklame

## Faza 6: Monetizacija (isključena)

- [x] Migracija `monetization`: `ad_pauses`, `buy_ad_pause`, `my_status`
- [x] `InterstitialPolicy` (N ≥ 2, razmak, pauza, saglasnost), `InterstitialController` (Next-Gen SDK, preloader), UMP
- [x] Pauza reklama za poene u Podešavanjima (samo dok su reklame uključene)
- [x] Admin „Monetizacija“ sa kalkulatorom `PausePricing`
- [ ] **Ti (sada, pre zatvorenog testa):** AdMob nalog, aplikacija i interstitial jedinica; ID-jevi u `local.properties` / CI; `app-ads.txt`; „Contains ads“ u Play Console-u
  - ID-jevi su u `local.properties` i CI tajnama (6. 12.). `app-ads.txt` još ne postoji u repo-u `ruperstilcki.github.io`. „Contains ads“ proveriti u Play Console-u.
- [ ] Test sa test reklamama: interstitial na svake N ocena uz razmak; pauza skida poene i gasi reklame

## Faza 7: Objava

- [x] `play/`: uputstvo, listing tekstovi, pravne stranice, „šta je novo“
- [x] `.github/workflows/play.yml` (svaki push na `main` → AAB → Closed testing – Alpha; version code = broj commit-ova)
- [x] Upload ključ (`upload-keystore.jks`, `keystore.properties`; nisu u git-u)
- [x] Ikonica 512, baner 1024×500 i snimci ekrana (`play/listing/en-US/images/`, 4 snimka)
- [ ] Data safety, Content rating (UGC), Target audience 18+, Ads deklaracija, URL za brisanje naloga
- [x] CI tajne za potpis i `PLAY_TRACK=alpha`
- [x] CI tajne: Supabase, OAuth, service account (posle prvog ručnog izdanja), AdMob (5. i 6. 12. 2026)
- [x] `PLAY_RELEASE_STATUS=draft` dok aplikacija ne prođe prvi pregled; posle odobrenja ga obrisati

## Ručna matrica testova (telefon)

| Slučaj | Očekivano |
|---|---|
| Prijava → onboarding → feed | profil napravljen, uslovi prihvaćeni |
| Gledanje: pokušaj premotavanja, brzina, Bluetooth dugmad | ništa se ne pomera |
| Rotacija tokom gledanja | nastavlja bez prekida |
| Pozadina, poziv | pauza; nastavak posle povratka |
| Avionski režim usred videa | greška sa „Pokušaj ponovo“; pregled se ne priznaje |
| `adb shell am kill app.adrate` usred videa | gledanje kreće ispočetka |
| Ocena → komentari → „Sledeća reklama“ | poeni dodati, komentari vidljivi tek sada |
| Dnevni limit | posle limita ocena važi, ali bez poena |
| Prijava komentara 3 puta (3 naloga) | komentar sakriven, vidi se u admin prijavama |
| Blokiranje | komentari blokiranog nestaju; odblokiranje ih vraća |
| Brisanje naloga | odjava; ocene ostaju anonimno |
| Admin: upload 3 reklame | napredak, neaktivne dok se ne uključe |
| Jezik: EN ↔ SR | ceo UI se menja; telefon na `sr` dobija latinicu |
| Faza 6 (test reklame): N = 2, razmak 90 s | interstitial posle 2. ocene, ne pre 90 s |
| Pauza 1 h | poeni skinuti, reklama se ne prikazuje do isteka |

## Kasnije (TODO)

- Isplate (KYC, porez, Play Integrity, nalog po uređaju, zadržavanje 30 dana) — SPEC §9.3
- Kontrolno pitanje posle reklame („Koji brend je bio u reklami?“)
- Portal i izveštaji za firme (B2B), bonus poeni za kvalitetan komentar, niz dana (streak), bedževi, rang lista
- Push notifikacije za nove reklame, preporuka prijatelja (tek uz isplate)
- Jeftiniji hosting videa (Cloudflare R2 / Bunny) kad saobraćaj poraste
