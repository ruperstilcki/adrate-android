# AdRate: podešavanje servisa i objava na Google Play

Sve za objavu je u ovom folderu. Tekstovi za prodavnicu su na engleskom (`listing/en-US`) i srpskom (`listing/sr`), a uputstvo je na srpskom.

| Šta | Gde |
|---|---|
| Naziv, kratak i pun opis | `listing/<jezik>/title.txt`, `short_description.txt`, `full_description.txt` |
| Ikonica 512×512, baner 1024×500, snimci ekrana | `listing/en-US/images/` (napraviti) |
| „Šta je novo“ za sledeće izdanje | `whatsnew/whatsnew-en-US` (najviše 500 znakova) |
| Sajt sa pravnim stranicama | `site/` (politika privatnosti, uslovi, brisanje naloga) |

Redosled: **1** sajt → **2** Supabase → **3** Google prijava → **4** prvi admin → **5** Play Console → **6** GitHub CI → **7** AdMob (kad odlučiš).

---

## 1. Sajt sa pravnim stranicama (Cloudflare Pages, besplatno)

1. U `site/*.html` zameni `{{OWNER}}` (ime i prezime ili naziv radnje) i `{{CONTACT_EMAIL}}` (e-mail za podršku):
   ```bash
   sed -i 's/{{OWNER}}/Ime Prezime/g; s/{{CONTACT_EMAIL}}/podrska@primer.com/g' play/site/*.html
   ```
2. Objavi folder (prvi put traži prijavu na Cloudflare):
   ```bash
   npx wrangler pages deploy play/site --project-name adrate
   ```
   Adresa je `https://adrate.pages.dev`. Ako dobiješ drugu adresu, upiši je u `local.properties` kao `legal.baseUrl=https://...`.
3. Proveri da se otvaraju `/privacy-policy.html`, `/terms.html` i `/account-deletion.html`.

## 2. Supabase

1. https://supabase.com → New project. Ime: `adrate`, region: **Central EU (Frankfurt)**, jaka lozinka baze (sačuvaj je u password manager).
2. Project Settings → API: kopiraj **Project URL** i **publishable (anon) key** u `local.properties`:
   ```properties
   supabase.url=https://xxxx.supabase.co
   supabase.key=sb_publishable_...
   ```
3. Iz korena projekta pošalji šemu (migracije):
   ```bash
   npx supabase login
   npx supabase link --project-ref xxxx
   npx supabase db push
   ```
4. Dashboard → **Advisors → Security**: ne bi trebalo da bude upozorenja za `public` šemu.
5. Authentication → Sign In / Providers → **Google**: uključi. U „Client IDs“ upiši **Web client ID** iz koraka 3. „Skip nonce checks“ ostaje isključeno.
6. Lokalni testovi baze (Docker): `npx supabase db start && npx supabase test db`.

## 3. Google prijava (Google Cloud OAuth)

1. https://console.cloud.google.com → novi projekat „AdRate“.
2. **Google Auth Platform → Branding**: ime AdRate, e-mail za podršku, početna stranica `https://adrate.pages.dev`, politika privatnosti `https://adrate.pages.dev/privacy-policy.html`, uslovi `.../terms.html`. Audience: **External**, pa **Publish app** (inače prijava radi samo za test korisnike).
3. **Clients → Create client → Web application** (ime „AdRate web“). Client ID upiši:
   - u `local.properties`: `google.webClientId=....apps.googleusercontent.com`
   - u Supabase (korak 2.5).
4. **Clients → Create client → Android**, paket `app.adrate`, jedan za svaki SHA-1:
   - debug: `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | grep SHA1`
   - upload ključ: `keytool -list -v -keystore upload-keystore.jks -alias upload | grep SHA1`
   - **Play App Signing**: Play Console → Test and release → App integrity → App signing key certificate → SHA-1.
     Bez ovog prijava ne radi u verziji instaliranoj sa Play-a.

Upload ključ (ako još ne postoji, u korenu projekta; ne ide u git):
```bash
keytool -genkeypair -v -keystore upload-keystore.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
cat > keystore.properties <<'EOF'
storeFile=upload-keystore.jks
storePassword=...
keyAlias=upload
keyPassword=...
EOF
```
**Napravi rezervnu kopiju oba fajla.**

## 4. Prvi admin

1. Instaliraj debug verziju (`./gradlew installDebug`), prijavi se i prođi onboarding.
2. Supabase → SQL Editor:
   ```sql
   update public.profiles set role = 'admin'
   where id = (select id from auth.users where email = 'tvoja.adresa@gmail.com');
   ```
3. Ponovo otvori aplikaciju: u Podešavanjima se pojavljuje „Administracija“ (reklame, prijave, monetizacija).
4. Postavi bar 3 reklame (MP4, 720p, ~2 Mbps, 5–120 s), pregledaj ih i uključi.

## 5. Play Console

1. Create app: ime iz `listing/en-US/title.txt`, jezik en-US, **App**, **Free**. Kategorija: **Entertainment**.
2. Prvi AAB se šalje ručno:
   ```bash
   export JAVA_HOME=/snap/android-studio/current/jbr
   ./gradlew bundleRelease -PappVersion=0.1.0
   # app/build/outputs/bundle/release/app-release.aab
   ```
   Test and release → Internal testing → Create new release → otpremi → Start rollout.
3. **App content** (deklaracije):
   - Privacy policy: `https://adrate.pages.dev/privacy-policy.html`
   - App access: prijava Google nalogom. Za recenzente navedi da je potreban Google nalog i da ocena traži gledanje reklame do kraja.
   - **Ads**: „No“ dok je AdMob isključen. **Promeni u „Yes“ pre nego što uključiš AdMob.**
   - Content rating: upitnik. Označi da korisnici mogu da komuniciraju i dele sadržaj (UGC), uz moderaciju, prijavu i blokiranje.
   - **Target audience: 18+.**
   - Data safety:
     - prikupljaju se ime, e-mail adresa, korisnički ID (nalog) i fotografija profila;
     - opciono: uzrast, pol i grad;
     - poruke u aplikaciji (komentari), aktivnost u aplikaciji (ocene, pregledi);
     - kad se uključi AdMob: Device or other IDs.
     - Sve je šifrovano u prenosu, ništa se ne prodaje i brisanje je moguće.
   - **Data deletion URL**: `https://adrate.pages.dev/account-deletion.html`
   - Financial features: nema.
   - Government apps, News, Health: ne.
4. **Lični developer nalog** (napravljen posle 13. 11. 2023): pre produkcije je obavezno **zatvoreno testiranje sa najmanje 12 testera, 14 dana zaredom**. Pokreni ga čim faze 1–4 rade na telefonu.

## 6. GitHub CI (automatsko slanje na Internal testing)

Tag `v1.2.3` pokreće `.github/workflows/release.yml`: testovi, potpisan AAB, slanje na Internal testing.

1. Service account: Google Cloud → APIs → uključi **Google Play Android Developer API** → IAM → Service account → Keys → JSON (čuvaj van projekta). Play Console → Users and permissions → pozovi e-mail service account-a sa „Release apps to testing tracks“.
2. Tajne (iz korena projekta):
   ```bash
   base64 -w0 upload-keystore.jks | gh secret set SIGNING_KEYSTORE_BASE64
   grep storePassword keystore.properties | cut -d= -f2- | tr -d '\n' | gh secret set SIGNING_STORE_PASSWORD
   grep keyPassword keystore.properties | cut -d= -f2- | tr -d '\n' | gh secret set SIGNING_KEY_PASSWORD
   printf upload | gh secret set SIGNING_KEY_ALIAS
   gh secret set PLAY_SERVICE_ACCOUNT_JSON < ~/Documents/play-service-account.json
   gh secret set SUPABASE_URL          # isto kao supabase.url
   gh secret set SUPABASE_KEY          # isto kao supabase.key
   gh secret set GOOGLE_WEB_CLIENT_ID  # isto kao google.webClientId
   # kad postoji AdMob (korak 7):
   gh secret set ADMOB_APP_ID
   gh secret set ADMOB_INTERSTITIAL_ID
   ```
3. Svako izdanje: upiši novosti u `whatsnew/whatsnew-en-US`, commit, pa
   ```bash
   git tag v0.1.1 && git push origin v0.1.1
   ```

## 7. AdMob (kad odlučiš da kreneš sa zaradom)

1. https://admob.google.com → Apps → Add app → Android, „Yes, it's listed“ (posle objave) → `app.adrate`.
2. Ad units → **Interstitial**. Kopiraj App ID (`ca-app-pub-…~…`) i Ad unit ID (`ca-app-pub-…/…`):
   ```properties
   admob.appId=ca-app-pub-XXXX~YYYY
   admob.interstitialId=ca-app-pub-XXXX/ZZZZ
   ```
   i iste vrednosti kao CI tajne. Debug build uvek koristi Google-ove test reklame.
3. **app-ads.txt**: AdMob → Apps → app-ads.txt daje jedan red; sačuvaj ga u `play/site/app-ads.txt` i ponovo objavi sajt (korak 1). Developer website u Play listingu mora biti `https://adrate.pages.dev`.
4. Privacy & messaging → **GDPR** poruka (UMP) za EEA/UK; aplikacija je sama prikazuje.
5. Play Console → App content → Ads: **Yes**.
6. Novi build sa ID-jevima, pa u aplikaciji: Administracija → Monetizacija:
   - upiši eCPM iz AdMob izveštaja (posle prvih nedelja; za početak 1–3 $);
   - ostavi N = 2 i razmak 90 s (ili veće);
   - uključi „Prikazuj Google reklame“;
   - po želji uključi „Prodaji pauze reklama“, sa cenama ne nižim od onih iz kalkulatora.

**Pravila koja se ne krše** (SPEC §10.1): poeni se nikad ne daju za Google reklame, nema rewarded reklama i interstitial ide najviše posle svake druge ocene.
