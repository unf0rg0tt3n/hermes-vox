# Hermes Vox Whisper Retraining Runbook

## Architectuur & Beveiliging

- **Intake Service (`retraining.service`)**: Ontvangt cryptografisch gevalideerde PCM16 mono 16kHz WAV-fragmenten gekoppeld aan transcriptcorrecties. Vereist Bearer-authenticatie per gebruiker.
- **Worker (`retraining.worker`)**: Claimt jobs met atomische leases (`SELECT ... FOR UPDATE SKIP LOCKED` op PostgreSQL) en fenced updates.
- **Privacy & Retentie**:
  - Niet-ingediende spraak (drafts) wordt na maximaal 7 dagen automatisch lokaal verwijderd.
  - Ingediende spraak blijft gepind zolang er nog een taak wacht of gefaald is. Na succesvolle training wordt ruwe audio na 7 dagen gepoetst (`audio = NULL`).
  - Voice Match is strikt gescheiden van ASR: Voice Match is een lokaal Vosk-sprekerprofiel (weert andermans stemmen af), terwijl Whisper ASR de transcriptie verzorgt. Voice Match verbetert zelf geen woordherkenning.
- **Evaluatie & Model Registry**:
  - Training gebruikt HuggingFace `transformers` Whisper gradient updates.
  - Held-out evaluatie groepeert op unieke audio-digest (geen data leakage tussen train en test).
  - Geen automatische activatie: getrainde modellen worden niet automatisch live gezet. Promotie en rollback gebeuren expliciet via de admin API in de model registry (`/registry/promote`, `/registry/rollback`).

## Draaien met Docker Compose

```bash
cp .env.example .env
# Pas POSTGRES_PASSWORD en tokens.json aan
docker compose -f docker-compose.retrain.yml up -d
```

## Nachtvenster (worker)

- Standaard uitsluitend **04:00 inclusief tot 06:00 exclusief, Europe/Amsterdam**. De worker blijft draaien, maar claimt buiten dit venster geen nieuwe of verlopen jobs. Intake blijft beschikbaar.
- Configureer `TRAIN_TIMEZONE` (IANA-zone), `TRAIN_WINDOW_START` en `TRAIN_WINDOW_END` (`HH:MM`) in `.env`. Alleen vensters binnen dezelfde kalenderdag met start < einde zijn toegestaan. Lege/ongeldige waarden stoppen de worker vóór database-initialisatie; geen fallback naar onbeperkt trainen.
- Nederlandse zomer-/wintertijd wordt automatisch toegepast: standaard 02:00–04:00 UTC in de zomer, 03:00–05:00 UTC in de winter. De host hoeft niet op Nederlandse tijd te staan.
- Training draait in een afzonderlijk spawned proces. De parent bewaakt de eindtijd onafhankelijk van gradientstappen/heartbeat, stuurt SIGTERM en na maximaal 1 seconde SIGKILL als het proces niet stopt. Dit is **geen real-time CPU-garantie op exact 06:00**: polling (maximaal 0,1 seconde), OS-planning en de afsluitgratie kunnen enige overschrijding veroorzaken; een ononderbreekbare kerneloperatie kan stoppen vertragen. Een achterwaartse klokcorrectie verlengt het monotone tijdsbudget niet.
- Na stoppen gaat uitsluitend de nog geldige eigen claim fenced terug naar `queued`, met hetzelfde dataset-snapshot en behoud van audio. Verlopen/overgenomen claims worden niet gewijzigd. Een volgende nacht begint een nieuwe poging, geen checkpoint-resume. Gedeeltelijke artifacts blijven in de claim-specifieke map staan, worden nooit als kandidaat geregistreerd en vereisen eventueel handmatig opruimen. Een resultaat dat na de deadline aankomt wordt niet succesvol gemarkeerd.
- Normale trainerfouten blijven `failed` en vereisen expliciete retry; uitstel wegens einde venster vereist geen handmatige retry. Alleen volledige resultaten binnen het venster kunnen `succeeded` worden. Promotie blijft handmatig.
- `python -m retraining.worker` gebruikt deze gate. `run_once` blijft een onbegrensde low-level test/helper-interface en is niet het productie-entrypoint. Geen Hermes-cron of host-schedule nodig.
- Deze configuratie in de repository wijzigt op zichzelf geen draaiende host: deployment/herstart moet afzonderlijk worden uitgevoerd.

## Migraties & Backups

- **Database-schema**: Tabellen (`samples`, `jobs`, `schema_versions`, `registry`) worden beheerd met versioning en PostgreSQL advisory locks (`SELECT pg_advisory_xact_lock(...)`).
- **Backup**:
  ```bash
  docker compose -f docker-compose.retrain.yml exec -T postgres pg_dump -U hermes hermes_vox > backup_$(date +%F).sql
  tar -czf artifacts_$(date +%F).tar.gz /data/artifacts
  ```

## Beperkingen van Evaluatie

- Kleine aantallen correcties kunnen overfitten op specifieke eigennamen (bijv. "de bakker").
- Een lagere held-out WER bewijst niet dat algemene Nederlandse spraak niet degradeert.
- Handmatige controle van audio en verificatie vóór productiepromotie blijft noodzakelijk.
