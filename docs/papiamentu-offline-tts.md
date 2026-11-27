# Papiamentu offline TTS — validatie en beperkingen

## Echte runtime/modelcontrole

De app gebruikt sherpa-onnx **2.0.3**, officiële Android AAR (arm64-v8a,
armeabi-v7a, x86, x86_64). De Kotlin API is met `javap` gecontroleerd;
`OfflineTts`, VITS-configuratie en `GeneratedAudio.save` bestaan daadwerkelijk.

Modelbron: [willwade/mms-tts-multilingual-models-onnx](https://huggingface.co/willwade/mms-tts-multilingual-models-onnx/tree/4f49fc254f11ddb0e35fbf25b6e48b04463a6779/pap),
vaste revisie `4f49fc254f11ddb0e35fbf25b6e48b04463a6779`.
Dit is een conversie van Meta MMS, niet het PyTorch/Transformers-bestand.
De modelmetadata meldt VITS, MMS, character frontend, add_blank=1, 16000 Hz.
Het metadata-veld `language` is upstream `unknown`; de identiteit komt van
het vaste `pap/`-pad en de modelbron, niet van dit veld.

| Bestand | Bytes | SHA-256 |
|---|---:|---|
| model.onnx | 114027012 | aacf3f58d56070cfd309a263b654c36139dd5a2af2d007b651ec1ed5e7cb4c79 |
| tokens.txt | 442 | ea75dcdcc879da008a458e366d881398ea56032430730e056e42addc04e5ac69 |
| sherpa-onnx-2.0.3.aar | 52411426 | 4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50 |

Echte CPU-inferentie met Python sherpa-onnx 2.0.3 en exact deze modelbytes:
`Bon dia. Kon ta bai?` → **30761 samples, 16000 Hz, alle samples eindig,
piek 0.68264693**. Het lokale WAV-bewijsbestand is niet opgenomen in deze bronexport.
Dit bewijst synthese met de runtimefamilie, **niet** hoorbare kwaliteit of
telefoonlatentie. Punt/vraagteken ontbreken in het vocabulaire en worden
upstream overgeslagen. Geen claim van 150 ms.

## Appgedrag

Papiamentu selecteren toont een optionele downloadkaart in Spraak en afspelen.
Expliciet `Download stem` start de eenmalige download (108,7 MiB).
De donkere native kaart toont een geanimeerde determinate voortgangsbalk,
werkelijk ontvangen bytes/percentage, aparte controlefase, annuleren en opnieuw
proberen. Test stem wordt pas beschikbaar na checksumcontrole en runtime-initialisatie;
deze state wordt ook zonder Android TTS-initcallback gesynchroniseerd.

De process-owned downloadworker bewaart geen Activity, overleeft Activity-hercreatie
en publiceert opnieuw naar de actuele observer. Process kill kan de download
onderbreken; opnieuw starten begint opnieuw, zonder onvolledige installatie.
HTTPS-only redirects, geen appcredentials, netwerk-timeouts, exact begrensde
bestandsgrootte, SHA-256, private no-backup opslag en atomische directory-rename.
Geen automatische download bij de build en geen stille remote TTS-fallback.
Stop/taalwisseling fence't vertraagde synthese-resultaten; afspelen blijft in
de bestaande speaking/audiofocus/Voice Match-loop. NL/EN behouden Android offline TTS.
**Alleen PAP voorlezen is offline; PAP dicteren blijft serverafhankelijk.**

### Verwijderknop en opslagbeheer

Zodra het model geïnstalleerd is (`ready`), toont de kaart de knop **"Stem verwijderen"**
met prullenbak-icoon (`ic_clear`) in plaats van de downloadknop. Tikken op de knop opent
een native bevestigingsdialoog (*"Weet je zeker dat je het offline Papiamentu-stemmodel
(108,7 MiB) wilt verwijderen van dit apparaat?"*). Na bevestiging stopt eventuele spraak,
wordt de sherpa-onnx runtime vrijgegeven en worden de modelbestanden en staging-mappen
volledig uit de app-opslag gewist. De kaart blijft ook zichtbaar wanneer de gebruiker
terugschakelt naar Nederlands of Engels zolang het offline Papiamentu-model nog op het
toestel staat, zodat opslagruimte direct kan worden vrijgemaakt zonder eerst van taal te
wisselen. Na het verwijderen verdwijnt de kaart direct.

## Licenties

- Model: Meta AI, *Massively Multilingual Speech*,
  [facebook/mms-tts-pap](https://huggingface.co/facebook/mms-tts-pap).
  [CC-BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/):
  naamsvermelding vereist, **uitsluitend niet-commercieel**.
- ONNX-conversie: Will Wade; modelcard vermeldt dezelfde CC-BY-NC 4.0.
- Runtime: [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), Apache-2.0.
  ONNX Runtime: MIT. De modellicentie blijft afzonderlijk gelden.

Voor een schone checkout: `python3 scripts/prepare-pap-runtime.py` voor de
checksum-gepinde AAR. Gradle verifieert die AAR vóór elke build. De AAR zelf is
lokaal/ignored en wordt niet als 52 MB binary gecommit.

## Bewijs en telefoonacceptatie

- Lokale JDK/SDK: `testDebugUnitTest assembleDebug lintDebug` (98 tests geslaagd, 0 errors) en `apksigner verify`.
- Live installatie uitgevoerd op Samsung Galaxy S24 Ultra.
- APK debug: `app/build/outputs/apk/debug/app-debug.apk`.
- Getest:
  - Selectie Papiamentu toont geanimeerde downloadkaart.
  - Download en SHA-256 verificatie van `model.onnx` en `tokens.txt` (108,7 MiB).
  - Offline VITS TTS-synthese en audio preview knop.
  - Verwijderknop met dialoog en vrijmaken van app-opslag.
  - Kaartweergave bij wisselen tussen talen (blijft getoond zolang opslag in gebruik is).
