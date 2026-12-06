# AdRate: podešavanje servisa i objava na Google Play

Sve za objavu je u ovom folderu. Tekstovi za prodavnicu su na engleskom (`listing/en-US`) i srpskom (`listing/sr`), a uputstvo je na srpskom.

| Šta | Gde |
|---|---|
| Naziv, kratak i pun opis | `listing/<jezik>/title.txt`, `short_description.txt`, `full_description.txt` |
| Ikonica 512×512, baner 1024×500, snimci ekrana | `listing/en-US/images/` (napraviti) |
| „Šta je novo“ za sledeće izdanje | `whatsnew/whatsnew-en-US` (najviše 500 znakova) |
| Sajt sa pravnim stranicama | `site/` (politika privatnosti, uslovi, brisanje naloga) |

Redosled: **1** sajt → **2** Supabase → **3** Google prijava → **4** telefon: prvi admin i reklame → **5** Play Console i prvo izdanje → **6** automatsko slanje sa GitHub-a → **7** AdMob (od prvog izdanja).

Upload ključ (`upload-keystore.jks` + `keystore.properties`, u korenu projekta, nisu u git-u) postoji od 5. 12. 2026.
**Napravi rezervnu kopiju oba fajla** (USB i password manager). Ako se izgube, upload ključ može da se resetuje
preko Play podrške, ali to traje danima.

---

## 1. Sajt sa pravnim stranicama (GitHub Pages)

Repo `ruperstilcki/adrate-android` je javan i GitHub Pages servira granu `main` (`.nojekyll` u korenu, da GitHub
fajlove servira kakvi jesu). Adrese:

- https://ruperstilcki.github.io/adrate-android/play/site/privacy-policy.html
- https://ruperstilcki.github.io/adrate-android/play/site/terms.html
- https://ruperstilcki.github.io/adrate-android/play/site/account-deletion.html

Aplikacija otvara iste stranice (`legal.baseUrl`, podrazumevano `https://ruperstilcki.github.io/adrate-android/play/site`).
Kad menjaš politiku ili uslove, promeni i datum „Effective“ / „Važi od“ (a za nove uslove i `terms_version` u
Administraciji, da korisnici ponovo prihvate).

## 2. Supabase

1. https://supabase.com → **Start your project** → prijava preko GitHub-a (najlakše).
2. Prvi put traži **organizaciju**: ime `ruperstilcki`, tip **Personal**, plan **Free** → Create organization.
3. **New project**:
   - Project name: `adrate`
   - Database password: **Generate a password**, pa ga kopiraj u password manager (treba za korak 5).
   - Region: **Europe** / Central EU (Frankfurt), najbliže Srbiji.
   - Ostalo (Security opcije) ostavi kako je ponuđeno. „Data API“ mora da ostane uključen.
   - **Create new project**, pa sačekaj 1–2 minuta.
4. URL i ključ: dugme **Connect** (gore) ili **Project Settings → API Keys**:
   - Project URL: `https://<ref>.supabase.co` (`<ref>` je 20 slova, vidi se i u adresi dashboard-a)
   - **Publishable key**: `sb_publishable_...` (javni ključ, sme u aplikaciju)
   - **Nikad** ne koristi `secret` / `service_role` ključ u aplikaciji.

   U `local.properties`:
   ```properties
   supabase.url=https://<ref>.supabase.co
   supabase.key=sb_publishable_...
   ```
5. Šema baze (migracije iz `supabase/migrations`), iz korena projekta, u običnom terminalu:
   ```bash
   cd ~/Projects/AndroidStudioProjects/AdRate
   npx supabase login                         # otvara browser, klik „Authorize“
   npx supabase link --project-ref <ref>      # ako traži lozinku baze, ona je iz koraka 3
   npx supabase db push --remote              # pita „Do you want to push these migrations?“ → Y
   ```
   Supabase CLI 3 bez `--remote` radi sa lokalnom bazom (Docker), ne sa projektom na webu.
   Provera: `npx supabase db query --remote --read-only "select count(*) from public.profiles"`, ili
   Table Editor u dashboard-u.
6. Dashboard → **Advisors → Security Advisor**: ne bi trebalo da bude grešaka za `public` šemu.
7. Lokalni testovi baze (Docker): `npx supabase db start && npx supabase test db`.

## 3. Google prijava (Google Cloud, Google Auth Platform)

Poseban Google Cloud projekat za AdRate (ne `familytreeatlas-play`):

1. https://console.cloud.google.com → birač projekta gore levo → **New project** → Project name `AdRate` → **Create**,
   pa ga izaberi u biraču.
2. Meni ☰ → **Google Auth Platform** → **Get started**:
   - App name: `AdRate` · User support email: tvoja Gmail adresa → Next
   - Audience: **External** → Next
   - Contact information: tvoja Gmail adresa → Next
   - Čekiraj saglasnost sa „Google API Services: User Data Policy“ → Continue → **Create**
3. **Audience** ostaje u statusu **Testing**; ne klikći „Publish app“ i ne popunjavaj „App domain“ u Branding-u.
   Google pravi izuzetak za aplikacije koje traže samo ime, e-mail i profil (Sign in with Google): korisnici ne
   moraju da budu na listi test korisnika, nema upozorenja i prijava ne ističe posle 7 dana
   (support.google.com/cloud/answer/15549945, odeljak Testing). „Publish app“ bi tražio početnu stranicu i politiku
   privatnosti na domenu koji je tvoj i potvrđen u Search Console-u, a `github.io` to ne može da bude.
   Ako AdRate jednom zatraži još neki Google podatak (scope), izuzetak prestaje i treba sopstveni domen.
4. **Clients → + Create client**:
   - **Web application**, Name `AdRate web` → Create (polja za origins i redirect URI ostaju prazna).
     Kopiraj **Client ID** (`....apps.googleusercontent.com`). To je ID koji aplikacija koristi:
     ```properties
     google.webClientId=....apps.googleusercontent.com
     ```
   - **Android**, Name `AdRate debug`, Package name `app.adrate`, SHA-1 debug ključa → Create.
   - **Android**, Name `AdRate upload`, Package name `app.adrate`, SHA-1 upload ključa → Create.
   - Za verziju sa Play-a: po jedan **Android** klijent za svaki ključ kojim Google potpisuje aplikaciju (postoje tek
     posle prvog AAB-a, korak 5). Play Console → **Protected with Play** → **Play Store protection** → Manage Play app
     signing → **App signing key certificate**. Nove aplikacije (od 2026) imaju „quantum-ready“ potpis sa klasičnim i
     post-kvantnim (PQC) ključem, a Google traži da se registruju svi. Za AdRate (Package name `app.adrate`):
     - `AdRate Play classical`: `86:B1:B3:0B:BD:DC:23:0D:FD:88:FC:22:DD:53:EB:F5:2F:88:50:E3`
     - `AdRate Play PQC`: `73:9A:66:DD:4F:B3:DA:4F:09:85:93:58:F3:34:32:A3:96:64:41:70`
     - `AdRate Play Android 16-`: `C5:2C:9A:65:4C:40:7D:9F:B7:01:46:B6:8B:20:66:9C:DE:C5:38:C2` (klasični ključ za
       Android 16 i starije; u Play Console-u je u listi „Previous app signing keys“)

     Bez ovoga prijava ne radi u verziji instaliranoj sa Play-a.

   SHA-1 otisci (debug je ključ ovog računara):
   ```bash
   export JAVA_HOME=/snap/android-studio/current/jbr
   $JAVA_HOME/bin/keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | grep SHA1
   $JAVA_HOME/bin/keytool -list -v -keystore upload-keystore.jks -alias upload | grep SHA1
   ```
5. Supabase → **Authentication → Sign In / Providers → Google**:
   - **Enable Sign in with Google**: uključeno
   - **Client IDs**: Web client ID iz koraka 4 (samo on; Android ID-jevi ne idu ovde)
   - Client Secret (for OAuth): aplikacija ga ne koristi, ali ga koristi web verzija (adrate.pages.dev, `web/SPEC.md` §8).
     Upisuje se secret klijenta `AdRate web`; Google ga ceo pokazuje samo kad se napravi (**Add Secret**).
   - **Skip nonce checks**: isključeno (aplikacija šalje nonce)
   - **Save**

## 4. Telefon: prvi admin i reklame

1. Telefon povezan USB-om (Developer options → USB debugging): `./gradlew installDebug`. Prijavi se i prođi onboarding.
2. Supabase → **SQL Editor** → New query:
   ```sql
   update public.profiles set role = 'admin'
   where id = (select id from auth.users where email = 'tvoja.adresa@gmail.com');
   ```
   → **Run**.
3. Ponovo otvori aplikaciju: u Podešavanjima se pojavljuje „Administracija“ (reklame, prijave, monetizacija).
4. Postavi bar 3 reklame (MP4, 720p, ~2 Mbps, 5–120 s), pregledaj ih i uključi. Samo reklame za koje imaš dozvolu
   (SPEC §15.5). Bez aktivnih reklama Google-ov recenzent vidi praznu aplikaciju.

## 5. Play Console i prvo izdanje

1. **Create app**: App name `AdRate: Rate Video Ads` (iz `listing/en-US/title.txt`), Default language English (United
   States) – en-US, **App**, **Free**, potvrde (Developer Program Policies, US export laws) → Create app.
2. **Store settings**: App category **Entertainment**, Contact details: e-mail `ruperstilcki90@gmail.com` (javni kontakt za sve aplikacije), website
   `https://ruperstilcki.github.io/adrate-android/play/site/`.
3. **Main store listing**: tekstovi iz `listing/en-US/` (srpski prevod: Add translations → Serbian, iz `listing/sr/`).
   Slike su u `listing/en-US/images/`: App icon `icon.png` (512×512), Feature graphic `featureGraphic.png`
   (1024×500), Phone screenshots `phoneScreenshots/1_en-US.png` … `4_en-US.png` (tim redom, 1080×2275, bez
   statusne trake). Ikonicu i baner pravi `java play/graphics/StoreArt.java play/listing/en-US/images`.
4. **App content**:
   - **Privacy policy**: `https://ruperstilcki.github.io/adrate-android/play/site/privacy-policy.html`
   - **App access** („Sign-in details“): All or some functionality is restricted → **+ Add new instructions**.
     Google traži nalog koji uvek radi, na engleskom, bez koraka koje recenzent ne može da prođe. Za prijavu Google
     nalogom: koristi **poseban Gmail nalog za recenzente**, `ruperstilcki.review@gmail.com` (isti za sve aplikacije; punoletan, bez 2-Step Verification),
     i upiši njegovu adresu i lozinku, uz uputstvo:
     „Tap ‘Continue with Google’ and sign in with the Google account above. Then enter any nickname, confirm you are
     18+ and accept the terms. Watch an ad to the end to rate it; comments open after the rating.“
   - **Ads**: **Yes, my app contains ads**. Glavni sadržaj aplikacije su video reklame firmi, a Google-ova definicija
     reklama nije vezana samo za AdMob i druge SDK-ove. U prodavnici piše „Contains ads“.
   - **Content rating** (upitnik): korisnici mogu da komuniciraju i dele sadržaj (javni komentari), uz moderaciju,
     prijavu i blokiranje.
   - **Target audience**: samo **18 and over**.
   - **Data safety**:
     - Personal info: Name (nadimak), Email address, User IDs; opciono: Other info (godište, pol, grad)
     - Photos: profilna slika sa Google naloga
     - App activity: App interactions (ocene, pregledi), Other user-generated content (komentari)
     - AdMob (Google-ova lista za Mobile Ads SDK): Device or other IDs, Approximate location (IP), App interactions,
       Diagnostics
     - Sve je šifrovano u prenosu, ništa se ne prodaje niti deli, a brisanje je moguće (u aplikaciji i preko
       stranice za brisanje).
   - **Data deletion**: `https://ruperstilcki.github.io/adrate-android/play/site/account-deletion.html`
   - Financial features: nema. Government apps, News, Health: ne.
5. **Prvi AAB ručno** (Google ne prima prvi build preko API-ja). Lokalni build ima `versionCode` 1, a GitHub posle
   šalje veće brojeve (broj commit-a). Supabase i Google vrednosti moraju biti u `local.properties`:
   ```bash
   export JAVA_HOME=/snap/android-studio/current/jbr
   ./gradlew bundleRelease
   # app/build/outputs/bundle/release/app-release.aab
   ```
   Test and release → Testing → **Closed testing** → Closed testing – Alpha → Manage track: Countries / regions,
   Testers (e-mail lista, 12+ testera), pa **Create new release** → otpremi AAB → Next → Save → Publishing overview
   → **Send changes for review**.
6. Posle otpremanja: App integrity → App signing → SHA-1 u Google Cloud kao klijent `AdRate Play` (korak 3.4).
7. **Lični developer nalog** (napravljen posle 13. 11. 2023): pre produkcije je obavezno **zatvoreno testiranje sa
   najmanje 12 testera, 14 dana zaredom**.

## 6. Automatsko slanje sa GitHub-a

Svaki `git push` na `main` koji menja aplikaciju (`app/`, Gradle fajlovi, `play/whatsnew/`) pokreće
`.github/workflows/play.yml`: testovi → AAB potpisan upload ključem → **Closed testing – Alpha**. Svaka verzija ide
Google-u na pregled, pa je testeri dobijaju kao običan update sa Play-a.

- `versionCode` je broj commit-a na `main`, pa raste sam. `versionName` je `appVersion` u `gradle.properties`;
  menjaš ga ručno kad hoćeš novu oznaku.
- „Šta je novo“: `play/whatsnew/whatsnew-en-US` (najviše 500 znakova).
- Dok fale Supabase tajne, workflow ništa ne gradi (žuto upozorenje). Dok fali Play ključ, napravi AAB ali ga ne šalje.
- Publishing overview → **Managed publishing** treba da bude isključen; inače odobrena verzija čeka da je ručno objaviš.

Tajne i promenljive (`gh` iz korena projekta):
```bash
base64 -w0 upload-keystore.jks | gh secret set SIGNING_KEYSTORE_BASE64
grep storePassword keystore.properties | cut -d= -f2- | tr -d '\n' | gh secret set SIGNING_STORE_PASSWORD
grep keyPassword keystore.properties | cut -d= -f2- | tr -d '\n' | gh secret set SIGNING_KEY_PASSWORD
printf upload | gh secret set SIGNING_KEY_ALIAS
gh variable set PLAY_TRACK --body alpha
gh secret set SUPABASE_URL          # isto kao supabase.url
gh secret set SUPABASE_KEY          # isto kao supabase.key
gh secret set GOOGLE_WEB_CLIENT_ID  # isto kao google.webClientId
# AdMob (korak 7):
gh secret set ADMOB_APP_ID
gh secret set ADMOB_INTERSTITIAL_ID
```

Play ključ: service account je isti kao za ostale aplikacije
(`github-play-upload@familytreeatlas-play.iam.gserviceaccount.com`):
1. Play Console → **Users and permissions** → service account → App permissions → **Add app** → AdRate → Apply →
   **Release apps to testing tracks** → Apply → **Save changes**.
2. `gh secret set PLAY_SERVICE_ACCOUNT_JSON < ~/Downloads/kljuc.json` (JSON ključ tog service account-a).
3. Dok aplikacija nije prošla prvi Google-ov pregled, Play prima samo nacrte („Only releases with status draft may be
   created on draft app“): `gh variable set PLAY_RELEASE_STATUS --body draft`, a posle odobrenja
   `gh variable delete PLAY_RELEASE_STATUS`.

## 7. AdMob (od prvog izdanja)

1. https://admob.google.com → Apps → Add app → Android, „Yes, it's listed“ (posle objave) → `app.adrate`.
2. Ad units → **Interstitial**. Kopiraj App ID (`ca-app-pub-…~…`) i Ad unit ID (`ca-app-pub-…/…`):
   ```properties
   admob.appId=ca-app-pub-XXXX~YYYY
   admob.interstitialId=ca-app-pub-XXXX/ZZZZ
   ```
   i iste vrednosti kao CI tajne. Debug build uvek koristi Google-ove test reklame.
3. **app-ads.txt** mora da bude u korenu domena developer website-a (`https://ruperstilcki.github.io/app-ads.txt`).
   To traži poseban GitHub repo `ruperstilcki.github.io` sa fajlom `app-ads.txt` (red koji daje AdMob → Apps →
   app-ads.txt). Developer website u Play listingu ostaje `https://ruperstilcki.github.io/adrate-android/play/site/`.
4. Privacy & messaging → **GDPR** poruka (UMP) za EEA/UK; aplikacija je sama prikazuje.
5. Play Console → App content: **Advertising ID** → Yes (Advertising or marketing). `AD_ID` u manifest dodaje
   Google-ov SDK, ne briši ga.
6. Novi build sa ID-jevima, pa u aplikaciji: Administracija → Monetizacija:
   - upiši eCPM iz AdMob izveštaja (posle prvih nedelja; za početak 1–3 $);
   - ostavi N = 2 i razmak 90 s (ili veće);
   - uključi „Prikazuj Google reklame“;
   - po želji uključi „Prodaji pauze reklama“, sa cenama ne nižim od onih iz kalkulatora.

**Pravila koja se ne krše** (SPEC §10.1): poeni se nikad ne daju za Google reklame, nema rewarded reklama i interstitial ide najviše posle svake druge ocene.
