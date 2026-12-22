# AdRate: specifikacija

> Verzija 0.1 · 4. 12. 2026 · usklađeno sa kodom 23. 12. 2026 · status: kod za faze 0–6 napisan; Supabase i web verzija rade, Android čeka testiranje na telefonu i prvi Google-ov pregled
> Redosled rada je u [ROADMAP.md](ROADMAP.md).

---

## 1. Vizija

**AdRate** je Android aplikacija u kojoj korisnici gledaju kratke video reklame i ocenjuju ih.

- Ocenu čine 1–5 zvezdica, „dopada mi se / ne dopada mi se“, brze oznake i opciono „zašto“.
- Ocena je moguća **tek kad je reklama odgledana do kraja**. Premotavanja nema.
- Svaka reklama ima klasične komentare: odgovori, lajkovi, prijava, blokiranje.
- Za ocene korisnik skuplja **poene**. Kasnije mogu da se pretvore u novac; za sada nemaju garantovanu vrednost.
- Vlasnik zarađuje od Google reklama (AdMob) i, kasnije, od firmi koje plaćaju za proverene ocene.

Isplate su na početku **isključene**. Google reklame (AdMob) idu **od prvog izdanja**, čim postoje AdMob ID-jevi.
Oba se uključuju prekidačem u admin ekranu.

## 2. Principi

1. **Vlasnik nikad nije u minusu.** Isplate idu samo iz novca koji je stvarno primljen (§9.3), a pauza reklama nikad ne košta više nego što donose njeni poeni (§9.2).
2. **Server odlučuje.** Poeni, pregledi, ocene i pauze upisuju se samo kroz SQL funkcije koje proveravaju sve. Klijent ne može ništa da upiše direktno.
3. **Poštena pravila Google-a.** Poeni se nikad ne daju za Google reklame, a interstitial ide najviše posle svake druge ocene (§10.1).
4. **Nepristrasne ocene.** Tuđe ocene i komentari vide se tek posle sopstvene ocene.
5. **Bez obećanja novca** dok isplate ne postoje. Poeni su „nagrada za mišljenje“, kao u panelu za istraživanje tržišta.

## 3. Identitet

| Šta | Vrednost |
|---|---|
| Ime | AdRate |
| Paket | `app.adrate` (ne menja se posle prve objave) |
| Pravne stranice | `https://ruperstilcki.github.io/adrate-android/play/site` (GitHub Pages iz `main`), menja se ključem `legal.baseUrl` |
| Jezici | engleski (podrazumevano) i srpski latinica |
| Uzrast | samo 18+ |

## 4. Arhitektura

```
Android (Compose, Media3, AdMob Next-Gen, UMP)
        │  supabase-kt (Auth, PostgREST, Storage)
        ▼
Supabase: Postgres + RLS + SECURITY DEFINER funkcije · Auth (Google) · Storage (videi, sličice)
```

### 4.1 Tehnologije

- AGP 9.5.3 (bez `kotlin-android` plugina), Kotlin 2.4.21, Compose BOM 2026.09.00, Material 3, minSdk 26, targetSdk 37.
- Ručni DI: `AppContainer` u `AdRateApp`. Bez Hilt-a i Room-a.
- Navigation Compose 2.10 sa `@Serializable` rutama.
- supabase-kt 3.9 (auth, postgrest, storage), Ktor OkHttp.
- Credential Manager + `googleid` za Google prijavu.
- Media3 ExoPlayer 1.11 (`media3-ui-compose`, `SimpleCache` 150 MB).
- Google Mobile Ads **Next-Gen SDK** (`ads-mobile-sdk`) i UMP 4 za saglasnost.
- Coil 3 za slike.

### 4.2 Struktura

```
supabase/migrations/   core, ads, watch_rate, comments, stats, monetization, ad_website (+ tests/database pgTAP)
app/src/main/java/app/adrate/
  data/      Supabase klijent, modeli, repozitorijumi, RpcError, AdUploader
  player/    NoSeekPlayer, WatchTracker, keš i plejer, VideoMetadata + UploadValidator
  ads/       InterstitialPolicy, PausePricing, ConsentManager, InterstitialController
  ui/        navigation (AuthGate, AppNavHost), auth, onboarding, feed, watch, rate, comments, history, profile, settings, admin, common, theme
  util/      formatiranje, nivoi, sajt oglašivača (Website.kt)
app/src/test/  JVM testovi
play/          Play listing, pravne stranice, uputstvo za objavu
```

### 4.3 Konfiguracija

Vrednosti dolaze iz `local.properties` (nije u git-u), a na CI-u iz env promenljivih:

| Ključ u `local.properties` | Env (CI) | Šta |
|---|---|---|
| `supabase.url` | `SUPABASE_URL` | adresa Supabase projekta |
| `supabase.key` | `SUPABASE_KEY` | publishable (anon) ključ |
| `google.webClientId` | `GOOGLE_WEB_CLIENT_ID` | OAuth **Web** client ID (i za Android prijavu) |
| `admob.appId` | `ADMOB_APP_ID` | samo release; debug uvek koristi Google-ove test ID-jeve |
| `admob.interstitialId` | `ADMOB_INTERSTITIAL_ID` | samo release |
| `legal.baseUrl` | `LEGAL_BASE_URL` | opciono, podrazumevano `https://ruperstilcki.github.io/adrate-android/play/site` |

Build bez Supabase vrednosti ne pada: aplikacija prikazuje ekran „Server nije podešen“.

### 4.4 Prijava

Prijava je samo Google nalogom: Credential Manager vraća Google ID token sa hešovanim nonce-om, a Supabase (`signInWith(IDToken)`) pravi sesiju.
- Ako nijedan nalog nije ranije korišćen, prikazuje se „Sign in with Google“ dugme (rezervna opcija).
- Pri odjavi se briše i stanje Credential Manager-a, pa sledeća prijava ponovo nudi izbor naloga.

### 4.5 Tok pri pokretanju (`AuthGate`)

nije podešeno → prijava → učitavanje `my_status` i `app_config` → ban ekran → „potrebno ažuriranje“ (`min_app_version`) → onboarding (novi korisnik ili nova verzija uslova) → aplikacija.

## 5. Model podataka i bezbednost

| Tabela | Sadržaj | Ko čita | Ko piše |
|---|---|---|---|
| `profiles` | nadimak, avatar, uloga, verzija uslova, 18+, ban | prijavljeni | samo funkcije |
| `profile_details` | godište, pol, grad (opciono) | vlasnik i admin | `complete_onboarding`, `update_my_profile` |
| `point_balances` | stanje (≥ 0), ukupno zarađeno | vlasnik | samo funkcije |
| `points_ledger` | svaka promena poena; `unique(reason, ref_id)` | vlasnik | samo funkcije |
| `app_config` | jedan red: limit, AdMob, N, razmak, pauza, cene, uslovi, min. verzija | svi prijavljeni | admin (samo dozvoljene kolone) |
| `admin_settings` | eCPM, vrednost poena, fond, pretpostavke kalkulatora | admin | admin |
| `ads` | naslov, brend, kategorija, video i sličica, trajanje 3–180 s, poeni, budžet, aktivna, sajt oglašivača (`website_url`, samo https) | aktivne svi, sve admin | admin; nema brisanja |
| `ad_site_visits` | ko je otvorio sajt oglašivača; jedan red po korisniku i reklami | niko direktno (admin zbirno) | samo `record_site_visit` |
| `ad_views` | početak, kraj, napušteno; **jedan otvoren pregled po korisniku** | vlasnik | samo funkcije |
| `ratings` | zvezdice, like, oznake, privatno „zašto“, poeni; `unique(user, ad)` | vlasnik i admin | samo `submit_rating` |
| `comments`, `comment_likes`, `comment_reports`, `user_blocks` | komentari i moderacija | po pravilima §8 | samo funkcije |
| `ad_pauses` | kupljene pauze | vlasnik | samo `buy_ad_pause` |

Storage: javni bucket-i `ad-videos` (MP4, ≤ 50 MB) i `ad-thumbnails` (JPEG/WebP, ≤ 2 MB), putanje `<adId>/video.mp4` i `<adId>/thumb.jpg`. Upload, listanje i brisanje samo za admina.

**Bezbednost:**
- RLS je uključen na svim tabelama. `anon` nema nikakav pristup, a `authenticated` ima samo SELECT (plus kolone koje admin sme da menja).
- Sve funkcije su `SECURITY DEFINER` sa `set search_path = ''`. Pomoćne funkcije su u šemi `private`.
- Greške su stabilni kodovi (`already_rated`, `not_watched`…), a aplikacija ih prevodi (`RpcError`).
- Prvi admin se postavlja ručno u SQL editoru: `update public.profiles set role = 'admin' where id = '<uuid>';`

## 6. Nalog i profil

### 6.1 Onboarding
Nadimak (2–30 znakova), potvrda 18+, prihvatanje uslova i politike privatnosti (verzija se čuva). Godište, pol i grad su opcioni i služe samo za anonimnu statistiku.
Kad admin poveća `terms_version`, svi ponovo prolaze kroz ovaj ekran.

### 6.2 Brisanje naloga
U aplikaciji (Podešavanja → Obriši nalog) i preko web stranice (`account-deletion.html`), kako Play traži.
- `delete_my_account()` briše `auth.users`, a profil, poeni, komentari i blokade se brišu kaskadno.
- Ocene ostaju anonimno (`user_id = null`), zbog statistike.
- Admin ne može da obriše sebe iz aplikacije.

## 7. Gledanje i ocena

### 7.1 Feed
Aktivne reklame koje korisnik još nije ocenio. Reklama koja je odgledana, a nije ocenjena, ima „Oceni sada“.
Na vrhu je dnevni napredak (nagrađene ocene danas / limit).

### 7.2 Gledanje bez premotavanja
1. `start_view(ad)` pokreće **serverski sat** i zatvara prethodni otvoreni pregled. Ograničenje je 120 pokretanja na sat. Reprodukcija počinje tek posle toga.
2. `NoSeekPlayer` (ForwardingPlayer) uklanja sve komande za premotavanje i brzinu; odgovarajuće metode ne rade ništa. Nema MediaSession-a, pa nema ni kontrola sa lock screen-a ili Bluetooth-a.
3. `WatchTracker` broji samo vreme stvarnog puštanja (≥ 90% trajanja), kao proveru na klijentu.
4. Na kraju se poziva `complete_view`. Server prihvata kraj tek kad je prošlo `trajanje − 1,5 s` od početka; ako je prerano, vraća koliko je ostalo, a klijent ponavlja poziv.
5. Pregled ističe posle 2 sata.
6. Pauza kad aplikacija ode u pozadinu, ekran ostaje upaljen, a pri izlasku stiže upozorenje da se napredak gubi. Ako sistem ugasi proces, gledanje kreće ispočetka.

### 7.3 Keš videa
`SimpleCache` od 150 MB, sa ključem keša jednakim putanji u Storage-u. Ponovno gledanje istog videa ne troši saobraćaj.

### 7.4 Ocena
- Obavezno: zvezdice i „dopada / ne dopada“. Opciono: do 5 oznaka i „zašto“ (do 1000 znakova), uz izbor „objavi i kao javni komentar“.
- `submit_rating` traži završen pregled i zaključava stanje poena.
- Poeni se dodeljuju dok važe dnevni limit i budžet reklame (`max_rewarded_ratings`). Posle toga ocena važi, ali bez poena.
- Funkcija je idempotentna: ponovljen poziv vraća isti rezultat.
- Posle slanja: eventualno interstitial (§10.2), zatim komentari te reklame sa porukom o poenima i dugmetom „Sledeća reklama“.

### 7.5 Istorija
„Moje ocene“: sve ocene sa zvezdicama, oznakama, razlogom i poenima. Dodir otvara komentare.

### 7.6 Sajt oglašivača
- Ako reklama ima sajt, dugme „Poseti example.com“ je na ekranu za ocenu, u diskusiji i u „Mojim ocenama“, znači tek **posle gledanja**. Dok reklama traje, linka nema.
- Sajt se otvara u pregledaču (Android: `ACTION_VIEW`; web: nova kartica sa `noopener noreferrer`). AdRate sajtu ne šalje ništa o korisniku.
- `record_site_visit(ad)` traži završen pregled i beleži korisnika jednom po reklami, za statistiku. Za posetu nema poena, da ne bi bilo lažnih klikova.
- Adresa: samo `https://`, host sa tačkom, bez `korisnik@` dela, do 500 znakova (provera u bazi, `Website.kt` i `web/src/lib/website.ts`). Admin može da upiše `example.com`; aplikacija dodaje `https://`, a `http://` pretvara u `https://`.

## 8. Komentari i moderacija

### 8.1 Ko šta vidi
Komentari i prosek (`ad_summary`) vide se **tek posle sopstvene ocene**. Sakriveni komentari i komentari blokiranih i banovanih autora se ne vide.

### 8.2 Pisanje
`post_comment` traži ocenu reklame i dozvoljava najviše 20 komentara na sat. Odgovor je moguć samo na komentar prvog nivoa. Lajk je jedan po korisniku, a autor može da obriše svoj komentar.

### 8.3 Blokiranje
Blokiran korisnik se ne vidi u komentarima. Lista i odblokiranje su u Podešavanjima.

### 8.4 Prijave i moderacija
- Razlozi prijave: spam, uznemiravanje, govor mržnje, seksualni sadržaj, drugo. Tri prijave automatski sakrivaju komentar.
- Admin ekran „Prijavljeni komentari“ nudi: sakrij/prikaži, odbaci prijave, suspenduj/vrati autora.
- Banovan korisnik vidi samo ekran o suspenziji.

## 9. Poeni i ekonomija

### 9.1 Ledger
Svaka promena poena je red u `points_ledger` sa razlogom: `rating`, `ad_pause`, `admin_adjust` ili `payout`.
- `unique(reason, ref_id)` sprečava da se ista ocena plati dvaput.
- Stanje ne može da padne ispod nule (CHECK).
- Korisnik vidi istoriju poena u profilu.

### 9.2 Cena pauze reklama
```
propuštene reklame = min(ocena_na_sat × sati, dnevni_limit × ⌈sati/24⌉) / N
najniža cena (poeni) = ⌈ marža × propuštene reklame × eCPM / 1000 / vrednost_poena ⌉
```
Primer: 20 ocena na sat, N = 2, eCPM 3 $, poen 0,001 $, marža 2 → **60 poena za 1 h**.
Kalkulator u admin ekranu „Monetizacija“ računa najnižu cenu iz tvojih podataka i upozorava kad je postavljena cena ispod nje. Stvarnu cenu postavljaš ti.

### 9.3 Isplate (kasnije, sada isključene)
- Mesečni fond = **p% stvarno primljenog prihoda** (AdMob, kasnije uplate firmi). Podrazumevano je 40%, a najviše 90%.
- Isplata po poenu = min(nominalna vrednost, fond / svi poeni za isplatu), raspoređeno srazmerno.
- Zato isplate nikad ne prelaze prihod. Ostatak pokriva Supabase, porez i zaradu.
- Pre uključivanja potrebni su: pravni okvir (preduzetnik/firma, porez), KYC, Play Integrity, jedan nalog po uređaju, zadržavanje poena 30 dana i kontrolno pitanje posle reklame.

### 9.4 Nivoi
Nivo se računa iz ukupno zarađenih poena (pragovi 0, 100, 300, 700, 1.500, 3.000, 6.000, 12.000, 25.000, 50.000). Trošenje na pauzu ne spušta nivo.

## 10. Google reklame (AdMob)

### 10.1 Pravila koja poštujemo
- Poeni se **nikad** ne daju za gledanje ili klik na Google reklamu, i nema „rewarded“ reklama. AdMob zabranjuje nagrade koje se mogu pretvoriti u novac.
- Najviše jedan interstitial na **dve** radnje korisnika (N ≥ 2, i baza to proverava), uz minimalni razmak od 90 s (najmanje 30 s). Reklama se ne prikazuje pri otvaranju aplikacije.
- Debug build uvek koristi Google-ove test ID-jeve.

### 10.2 Interstitial posle ocena
`InterstitialPolicy` proverava redom:
1. reklame su uključene;
2. postoji saglasnost (UMP);
3. nema aktivne pauze;
4. bilo je bar N ocena od poslednje reklame;
5. prošao je minimalni razmak.

Brojač se čuva na uređaju. Reklama se unapred učitava (`InterstitialAdPreloader`), a prikazuje se posle slanja ocene i pre prelaska na komentare. Ako reklama nije spremna, brojač ostaje i pokušava se sledeći put.

### 10.3 Pauza za poene
Pauza od 1 h ili 24 h nudi se **samo dok su Google reklame uključene** i dok je prodaja pauza uključena.
- Pauze se nadovezuju, ukupno do `pause_max_hours`.
- Plaća se poenima kroz `buy_ad_pause`, sa zaključanim stanjem.

### 10.4 Saglasnost
UMP poruka se traži i SDK se pokreće **samo dok je AdMob uključen**. Ko nikad ne vidi reklame, ne vidi ni dijalog za saglasnost. Za EEA/UK korisnike Podešavanja imaju „Podešavanja privatnosti reklama“.

## 11. Admin

Uloga `admin` je u `profiles`. Svaka admin funkcija i svaka RLS politika proverava je na serveru.

### 11.1 Lista reklama
Za svaku reklamu: status, pregledi (završeni / započeti), broj ocena, prosek i isplaćeni poeni. Dugme „Nova reklama“.

### 11.2 Postavljanje reklame
1. Izbor videa (Photo Picker, `video/mp4`). `VideoMetadata` čita trajanje, dimenzije (uz rotaciju), veličinu i sličicu.
2. `UploadValidator` traži MP4 sa video zapisom, dužine 5–120 s i do 50 MB, uz upozorenje iznad 20 MB.
3. `AdUploader` u `applicationScope`, pa se upload nastavlja i kad se izađe sa ekrana: sličica, zatim video sa napretkom, zatim red u `ads` sa `is_active = false`. Ako upis ne uspe, fajlovi se brišu.
   Uz naslov, brend, kategoriju i opis admin može da upiše i sajt oglašivača (§7.6); menja se i kasnije, u izmeni reklame.
4. Pregled (običan plejer sa premotavanjem), pa uključivanje.

Preporuka je 720p sa oko 2 Mbps. Postavljaj samo reklame za koje imaš dozvolu.

### 11.3 Statistika reklame
Pregledi (započeti, završeni, napušteni, procenat završavanja), prosek i raspodela zvezdica, procenat „dopada“, oznake, uzrast i pol (prosek po grupi) i poslednjih 100 privatnih „zašto“. Ako reklama ima sajt: koliko je korisnika otvorilo sajt (adminovi klikovi se ne broje). Na istom ekranu su uključivanje i isključivanje, izmena i pregled.

### 11.4 Prijave
Vidi §8.4.

### 11.5 Monetizacija
- AdMob prekidač, N i minimalni razmak.
- Prodaja pauza, cene i najduža pauza.
- eCPM, vrednost poena, fond (%), ocena na sat, marža, dnevni limit.
- Kalkulator (§9.2): prihod po oceni, fond po oceni, koliko poena po oceni fond pokriva, najniža cena za 1 h i 24 h.
- Napredno: verzija uslova i najmanja verzija aplikacije.

## 12. Jezici

Engleski (`values/`) i srpski latinica (`values-b+sr+Latn/`), sa izborom u Podešavanjima.
- Android 13+ koristi sistemski jezik po aplikaciji, a starije verzije umotan `Context`.
- Telefon na srpskom (ćirilica, `sr`), hrvatskom ili bosanskom pri prvom pokretanju automatski dobija srpsku latinicu.
- Brojevi poena, ocena i sati su `plurals` (srpski ima tri oblika).

## 13. Privatnost, bezbednost i Play pravila

- **UGC:** prihvatanje uslova, prijava, blokiranje, moderacija, ban i sakrivanje automatski posle 3 prijave.
- **Nalog:** brisanje u aplikaciji i preko web stranice.
- **Uzrast:** 18+ (potvrda u onboarding-u; Target audience u Play Console-u: 18+).
- **Data safety:**
  - podaci: e-mail i ime (Google prijava), nadimak, opciona demografija, ocene i komentari, AdMob podaci (reklamni ID, IP adresa, interakcije, dijagnostika);
  - ništa se ne prodaje; šifrovano u prenosu; brisanje na zahtev.
- **Reklame:** „Contains ads“ i Advertising ID = Yes u Play Console-u; `app-ads.txt` na domenu developera.
- **Backup:** podešavanja se ne prenose (`backup_rules` i `data_extraction_rules` isključuju sve).

## 14. Van opsega (za sada)

Isplate, portal za firme, push notifikacije, preporuke prijatelja, iOS verzija, video sa drugih servisa. Web verzija postoji u `web/` (zaseban repo `ruperstilcki/adrate`, specifikacija u `web/SPEC.md`).

## 15. Rizici i otvorena pitanja

1. AdMob može da ograniči prikazivanje u aplikacijama zasnovanim na nagradama. Ekonomija zato ne sme da zavisi samo od AdMob-a; glavni prihod treba da budu firme (B2B).
2. Isplate u Srbiji traže pravni okvir (preduzetnik/firma, porez na „druge prihode“, način isplate). Rešava se pre uključivanja.
3. SHA-1 ključa iz Play App Signing-a mora biti u Google OAuth-u, inače prijava ne radi u verziji sa Play-a.
4. Saobraćaj videa: besplatan Supabase ima mali egress (proveriti aktuelne limite). Za ozbiljniji rad računati na Supabase Pro ili jeftiniji CDN (R2/Bunny).
5. Autorska prava na reklame: samo uz dozvolu firme.

## 16. Dnevnik odluka

| Datum | Odluka |
|---|---|
| 4. 12. 2026 | Ime **AdRate**, paket `app.adrate`. |
| 4. 12. 2026 | Admin sam postavlja MP4 reklame iz aplikacije; backend je Supabase; prijava samo Google nalogom. |
| 4. 12. 2026 | Jezici: engleski + srpski latinica. |
| 4. 12. 2026 | AdMob: admin prekidač + pauza reklama za poene. Poeni samo za ocene, nikad za Google reklame (pravilo AdMob-a). |
| 4. 12. 2026 | Interstitial najviše posle svake 2. ocene i uz razmak od ≥ 90 s, umesto posle svake ocene (pravilo AdMob-a). |
| 4. 12. 2026 | Isplate kasnije, samo iz fonda od p% stvarnog prihoda, srazmerno; pauza košta najmanje 2× prihod koji odnese. |
| 4. 12. 2026 | Komentari i prosek vide se tek posle sopstvene ocene. |
| 4. 12. 2026 | Video upload kroz `uploadAsFlow` (sa napretkom) umesto TUS; bucket-i su javni da bi plejer mogao da kešira po putanji. |
| 4. 12. 2026 | Compose BOM ostaje 2026.09.00 (2026.12.00 traži compileSdk 37.1), kao u ostalim projektima. |
| 5. 12. 2026 | Svaki push na `main` šalje build na Play zatvoreno testiranje (Closed testing – Alpha), kao FamilyTreeAtlas i DokuPal; version code je broj commit-ova. Pravne stranice na GitHub Pages umesto Cloudflare-a. |
| 6. 12. 2026 | Google reklame (AdMob) od prvog izdanja, ne „kad dođe vreme“. Dozvola `AD_ID` ostaje, deklaracija Advertising ID = Yes. |
| 6. 12. 2026 | Web verzija (korisnički deo i admin) na istim Supabase funkcijama, u `web/` kao zaseban javni repo `ruperstilcki/adrate`, hosting Cloudflare Pages. Google reklame na webu (AdSense) kasnije. |
| 6. 12. 2026 | Sajt oglašivača: link tek posle gledanja (ocena, diskusija, Moje ocene), ne tokom reklame. Broji se koliko je korisnika otvorilo sajt (jednom po reklami), bez poena. Samo https. |
