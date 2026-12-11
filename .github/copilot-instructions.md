# Copilot-instruksjoner

Gjenny er Navs saksbehandlingssystem for barnepensjon (BP) og omstillingsstønad (OMS).
Monorepoet har Kotlin/Ktor-apper i `apps/`, delte Kotlin-biblioteker i `libs/` og en React/TypeScript-frontend med Node/Express-BFF.
`etterlatte-behandling` eier kjernelogikken, inkludert grunnlag, vilkårsvurdering, vedtaksvurdering og trygdetid.

## Ufravikelige regler

1. Endre aldri Flyway-migrasjoner som er kjørt i produksjon. Opprett nye.
2. Ingen app skal skrive direkte til en annen apps database. Bruk REST eller Kafka.
3. Endre aldri iverksatte eller attesterte behandlinger. Opprett ny revurdering.
4. `etterlatte-behandling` er autoriteten for tilgangskontroll. Andre apper sjekker sakstilgang ved å kalle behandling, ikke ved å tolke tokens lokalt.
5. Hent grunnlagsdata fra `etterlatte-behandling` via `GrunnlagKlient`, ikke direkte fra PDL eller andre kilder.
6. Ved kjente inkonsistenser som gir feil vedtak, informer saksbehandler og blokker videre arbeid til feilen er løst. Dette er et lovkrav.

Saksbehandler skal eksplisitt korrigere sentrale vedtaksdata som inntekt, perioder og beregningsgrunnlag. Ikke autokorriger eller avled slike data. Automatiske beregninger er bare tillatt når logikken er dokumentert i regelbiblioteket.
Plasser sperrer på det tidligste steget der all nødvendig informasjon finnes og saksbehandler kan handle.

## Finn relevant kontekst

- [Domenekontekst](domenekontekst/README.md): saksgang, fagområder og integrasjoner.
- [Arkitektur og utvikling](domenekontekst/arkitektur.md): appansvar, kodekonvensjoner, bygg og lokal kjøring.
- [Gjenny-agenten](agents/gjenny-ekspert.md) og [lærdommer](lessons.md): arbeidsmåte og erfaringer.

Før endring eller gjennomgang av beregning-migreringen: les [status og kontrollkrav](domenekontekst/beregning-migrering.md).
Avstem endringer i den frittstående beregningsappen mot den kopierte modulen. Skill mellom kopiert, merget, deployet og aktivert kode.

## Daglig arbeid

Bruk norske domenenavn og følg eksisterende mønstre. `ApplicationContext` kobler avhengigheter manuelt; vi bruker ikke DI-rammeverk.
REST bruker Ktor-klienter, asynkron kommunikasjon bruker Rapids & Rivers. Intern Rapid og det eksterne topicet `etterlatte.vedtakshendelser` har ulike formål.

Backend:

```sh
./gradlew :apps:etterlatte-behandling:test
./gradlew :apps:etterlatte-behandling:test --tests "no.nav.etterlatte.modules.behandling.BehandlingServiceImplTest"
```

Docker må kjøre for Testcontainers. Interne pakker krever `GITHUB_TOKEN` med `read:packages`.
Backend-lint bruker ktlint via Husky, ikke en Gradle-task.

Frontend, fra `apps/etterlatte-saksbehandling-ui/client/`:

```sh
yarn test src/path/to/file.test.ts
yarn build
yarn lint
```

`client` og `server` har hvert sitt Yarn-oppsett. Bruk `apiClient`, `useApiCall` og stialiaset `~` som i eksisterende kode.

## Områder som krever varsomhet

- Nye brevtyper skal bruke [strukturert brevflyt](domenekontekst/brev-api.md#gammel-vs-ny-brevflyt). Unngå endringer i gammel flyt.
- Avkorting med restanse er reelt komplekst. Ikke forenkle uten å forstå [domenereglene](domenekontekst/beregning.md).
