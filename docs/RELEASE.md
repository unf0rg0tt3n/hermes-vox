# Android-builds en ondertekende releases

De repository `unf0rg0tt3n/hermes-vox` is **privé**. CI draait bij iedere push en pull request; productie-ondertekening gebeurt uitsluitend handmatig op de standaardbranch via **Actions → Signed Android release → Run workflow**. Er is geen automatische Play Store-upload en er wordt ook geen GitHub Release of tag aangemaakt.

## Wat wordt gebouwd?

- JDK 17 (Temurin), Android SDK 35 / build-tools 35.0.0 en de Gradle **8.9-wrapper**, inclusief gecontroleerde distributiechecksum.
- `python3 scripts/prepare-model.py` en `python3 scripts/prepare-pap-runtime.py` halen de vastgepinde assets op en controleren SHA-256. Geen download vanuit de app.
- CI: bronregressietest, `testDebugUnitTest assembleDebug lintDebug`. Bij pushes naar `main` wordt de debug-APK automatisch gepubliceerd naar **GitHub Packages** (`com.dkict.hermesvox:hermes-vox-debug`), zodat Actions-artifacts schoon blijven.
- Release: dezelfde tests en lint, plus `assembleRelease bundleRelease`; verificatie met `apksigner` en `jarsigner`. Maakt automatisch een officiële **GitHub Release** (`v<version_name>`) aan met de ondertekende APK, AAB en `SHA256SUMS`.
- De huidige `applicationId` is **`com.dkict.hermesvox`**. De app vereist Android 12 (API 31) of hoger; target/compile SDK is 35. Controleer vóór Play-publicatie ook de dan geldende target-SDK- en beleidsvereisten.

## Eenmalige inrichting op GitHub

1. Houd **Settings → General → Visibility** op private. Een privé-repository betekent niet dat iedereen met repo-toegang ook productiesleutels hoort te beheren.
2. Sta GitHub Actions toe bij **Settings → Actions → General**. De workflows hebben alleen `contents: read` nodig. De gebruikte externe actions zijn op volledige commit-SHA vastgezet; controleer updates voordat je die pins wijzigt.
3. Maak onder **Settings → Environments** exact de environment **`android-release`** aan. Beperk deployment branches tot de standaardbranch (meestal `main`). Stel waar je GitHub-abonnement dit ondersteunt verplichte reviewers en bescherming tegen eigen goedkeuring in. Bescherm daarnaast de standaardbranch en laat wijzigingen aan workflows/buildscripts reviewen. De workflow weigert andere branches zelf ook, maar een workflowwijziging kan die controle veranderen: environment-/branchbescherming blijft belangrijk.
4. Voeg in die environment vier **environment secrets** toe (niet als gewone variabelen):

   | Secret | Waarde |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | Base64 van je bestaande productie-/upload-keystore, bij voorkeur één regel |
   | `ANDROID_KEYSTORE_PASSWORD` | Wachtwoord van de keystore |
   | `ANDROID_KEY_ALIAS` | Alias van de bedoelde signing key |
   | `ANDROID_KEY_PASSWORD` | Wachtwoord van die private key |

   Maak/beheer de echte sleutel zelf in een veilige omgeving. Deze repository genereert geen productiesleutel. Bewaar een versleutelde offline back-up van keystore, alias en wachtwoorden. Zet niets hiervan in Git, issues, chat, workflow-inputs of artifacts.

   Base64 maken op Linux (voer dit alleen lokaal uit; de uitvoer is een geheim):

   ```sh
   base64 -w 0 /veilig/pad/productie.jks > /veilig/pad/productie.jks.base64
   ```

   Plak de inhoud via de GitHub-secretinterface en verwijder daarna het tijdelijke base64-bestand veilig uit je werkomgeving. Base64 is **geen encryptie**. Een bestaande `.jks`- of `.p12`-keystore moet door Java 17 kunnen worden geopend.
5. Optioneel: stel **Android CI / debug** als verplichte PR-check in nadat de eerste CI-run geslaagd is. Private Actions-minuten en artifactopslag kunnen onder quota/facturering vallen.

## Een release maken

1. Laat de gewenste commit via review en groene CI op de standaardbranch landen. Dispatch de workflow met die branch geselecteerd.
2. Vul beide verplichte inputs in:
   - `version_code`: decimaal geheel getal `1..2100000000`, zonder voorloopnullen. Gebruik een **nog niet gebruikt en hoger** nummer dan alle eerder uitgebrachte versies. De workflow valideert het bereik, niet je publicatiegeschiedenis.
   - `version_name`: `X.Y.Z`, bijvoorbeeld `0.1.0` of `0.2.0-beta.1`; maximaal 64 tekens. De optionele suffix bevat alleen letters, cijfers, punten en koppeltekens en begint met een letter/cijfer.
3. Keur zo nodig de environment-deployment goed. Ontbrekende/lege secrets, ongeldige input, ongeldige keystore of mislukte tests stoppen de build. Er is geen fallback naar een debug- of unsigned release.
4. Download na succes het artifact `hermes-vox-<version_name>-<version_code>`. Pak het uit en controleer `sha256sum -c SHA256SUMS`.
5. Test `hermes-vox.apk` op een echt ondersteund toestel, inclusief offline spraak en updates. De AAB is voor distributie via een store en kan niet rechtstreeks als APK worden geïnstalleerd.
6. Publiceer pas na die controle zelf. Voor Google Play: configureer appvermelding, privacybeleid, dataveiligheid, microfoontoegang, testtracks en Play App Signing en upload de AAB handmatig. Een geslaagde build is geen goedgekeurde store-publicatie.

## Sleutelcontinuïteit en updates

Voor updates moeten **applicationId én signing identity gelijk blijven** en moet `versionCode` stijgen. Een debug-installatie gebruikt een andere sleutel dan een productie-installatie; die kun je doorgaans niet in-place bijwerken. Verwijderen van de bestaande app kan gegevens wissen: exporteer/back-up eerst wat nodig is.

Bij rechtstreekse APK-distributie moet je de oorspronkelijke app-signing key behouden. Bij **Play App Signing** tekent Google de distributie met de app-signing key; deze workflow gebruikt dan doorgaans je **upload key**. Een rechtstreeks verspreide APK die alleen met die andere upload key is getekend, is niet automatisch update-compatibel met de door Play verspreide app. Plan distributiekanalen en sleutelbeheer vóór de eerste publicatie. Sleutelrotatie/-reset volgt de procedures van Android/Google Play; vervang niet zomaar de secrets door een nieuwe sleutel.

## Lokaal bouwen en veiligheidsgrenzen

Debug blijft zonder release-omgeving werken:

```sh
python3 scripts/prepare-model.py
python3 scripts/prepare-pap-runtime.py
bash ./gradlew --no-daemon --no-configuration-cache testDebugUnitTest assembleDebug lintDebug
```

Voor een lokale release zijn **alle vier** signing-omgevingsvariabelen `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` én `RELEASE_VERSION_CODE` / `RELEASE_VERSION_NAME` verplicht. Gebruik een veilige lokale secretmanager; geef wachtwoorden niet mee als `-P`-argumenten of via shellgeschiedenis. `ANDROID_KEYSTORE_PATH` wijst naar de bestaande keystore buiten de repository. Gebruik dezelfde Gradle-opdrachtopties als in CI. Release-taken (ook via een aggregaat zoals `build`) weigeren zonder volledige signingconfiguratie; gebruik debug-specifieke taken voor ongetekende ontwikkeling. Configuration cache is bewust uitgeschakeld om signingconfiguratie niet daarin te bewaren.

De release-job decodeert de keystore uitsluitend onder `$RUNNER_TEMP`, met beperkte bestandsrechten. Een shell-trap en een `always()`-cleanup verwijderen die weer, ook na een buildfout. Alleen de drie expliciete distributiebestanden worden geüpload, nooit een volledige werkmap, Gradle-cache, keystore of secretbestand. Bij een harde runnerstoring is cleanup niet gegarandeerd; daarom worden uitsluitend kortlevende GitHub-hosted runners gebruikt. Debug-APK's en rapporten zijn ontwikkelartifacts, geen productiereleases.

De release-workflow maakt direct de officiële GitHub Release aan op basis van de geteste commit en voegt de drie distributiebestanden toe. Ook in een privé-repository blijven downloadrechten en eventuele verdere verspreiding jouw verantwoordelijkheid.
