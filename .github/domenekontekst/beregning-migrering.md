# Migrering av beregning til behandling

Dataflyttingen er meldt gjennomført i dev og prod. Behandling bruker PostgreSQL-databasen `sakogbehandlinger` for beregning. UI-BFF, brev-api, statistikk, testdata-behandler og beregning-kafka bruker `/api/beregning` i behandling. Se [beregning](beregning.md) for fagreglene.

Siste kildeavstemming var mot `origin/main` på [`24c974777`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/24c974777). Siden `b11fac312` har #9158 fjernet migreringsrollens tilganger (V367 i behandling, V74 i beregning) og oppdatert manifestene. Ingen endringer i beregningsregler, API-kontrakter eller tabellstruktur måtte overføres. Se [migreringshistorikken](beregning-migrering-historikk.md) og [migreringsstatusen før opprydding](https://github.com/navikt/pensjon-etterlatte-saksbehandling/blob/24c974777/.github/domenekontekst/beregning-migrering.md).

## Avvikling i dev og prod

1. Rull ut behandling og konsumentene. Kontroller at `/api/beregning` går til behandling og at BP, OMS med avkorting, etteroppgjør og brevdata bruker lokal lagring som forventet. Bekreft at ingen kaller den gamle appen.
2. Kontroller at Nais-applikasjonen `etterlatte-beregning` står på null replikaer i `dev-gcp` og `prod-gcp`. Kontroller at den gamle Cloud SQL-instansen og nødvendige backups beholdes før du sletter Nais-applikasjonen. Slett Nais-applikasjonen, ikke bare den underliggende deploymenten. Ikke slett `etterlatte-beregning-kafka`.
3. Rydd opp secrets som bare tilhørte den gamle appen hvis de ikke fjernes automatisk. Behold `my-application-unleash-api-token`, som behandling og andre apper bruker. Avklar databasebevaring og eventuell sletting separat.
4. Kontroller om `BRUK_EGEN_DATABASE_FOR_BEREGNING` finnes i Unleash, og arkiver i så fall flagget etter utrulling. I repoet var dette en miljøvariabel. Det samme gjaldt `BRUK_INTERN_BEREGNING`.

Etter databasebyttet kan du ikke rulle tilbake ved å starte den gamle appen. Den gamle databasen inneholder ikke nye endringer fra behandling.

## Fagbrytere som fortsatt er i bruk

| Unleash-nøkkel | Bruk i behandling |
| --- | --- |
| `beregning_bruk_nye_beregningsregler` | OMS-beregning, sanksjon, avkorting og beregning av etteroppgjør |
| `beregn_over_flere_perioder` | BP- og OMS-beregning over flere perioder |
| `legge-inn-flere-inntekter` | Avkorting med inntekt for flere år |
| `revurdere-behandling-i-et-ar-som-allerede-har-et-etteroppgjor` | Inntektsendring i et år som allerede har etteroppgjør |

Bekreft strategiene for `etterlatte-behandling` i dev og prod før en fagbryter fjernes. Sjekk både systemkall og kall fra saksbehandlere. En bryter kan bare erstattes med én fast gren hvis det gir tilsiktet faglig oppførsel.
