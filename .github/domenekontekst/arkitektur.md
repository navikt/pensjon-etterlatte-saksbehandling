# Arkitektur og utvikling

Gjenny har rundt 25 Kotlin/Ktor-backend-apper og én React/TypeScript-frontend.
Se [fellesinstruksjonene](../copilot-instructions.md) for ufravikelige regler og [saksgangen](saksgangen.md) for domenebegreper.

## Appansvar

| App                                                                    | Ansvar                                                                                            |
| ---------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| `etterlatte-behandling`                                                | Kjernelogikk, grunnlag, vilkårsvurdering, vedtaksvurdering og trygdetid                           |
| `etterlatte-*-kafka`                                                   | Konsumerer Rapid og kaller REST-appene, så en hengende melding ikke låser REST-tjenesten          |
| `etterlatte-saksbehandling-ui`                                         | React-frontend med Node/Express-BFF                                                               |
| `etterlatte-api`                                                       | Eksternt API for TP-ordninger og andre Nav-team, ikke frontendens BFF                             |
| `etterlatte-pdltjenester`                                              | PDL-proxy. Vedtaksrelevante persondata lagres i behandling sin grunnlagshendelse-tabell           |
| `etterlatte-tidshendelser`                                             | Publiserer aldersoverganger, G-regulering og årlig inntektsjustering på Rapid                     |
| `etterlatte-klage`                                                     | Kabal-proxy uten egen database                                                                    |
| `etterlatte-tilbakekreving`                                            | Proxy mot tilbakekrevingskomponenten, med database for kvittering av sendte og mottatte meldinger |
| `etterlatte-statistikk`                                                | Henter BigQuery-data og deler saksbehandlings- og stønadsstatistikk via Metabase/BigQuery         |
| `etterlatte-egne-ansatte-lytter`                                       | Ruter saker for ansatte og familiemedlemmer til saksbehandlere med særskilt tilgang               |
| `etterlatte-institusjonsopphold`                                       | Lytter på institusjonsoppholdshendelser                                                           |
| `etterlatte-hendelser-pdl/joark/samordning/ufoere`                     | Oversetter eksterne Kafka-hendelser til intern Rapid                                              |
| `etterlatte-beregning`, `etterlatte-brev-api`, `etterlatte-utbetaling` | Se egne [domenebeskrivelser](README.md)                                                           |

Grunnlag, vilkårsvurdering, vedtaksvurdering og trygdetid er flyttet fra egne tjenester inn i behandling.
`GrunnlagKlient` peker derfor på behandling. `etterlatte-vilkaarsvurdering-model` består som domenebibliotek, og `etterlatte-vilkaarsvurdering-kafka` og `etterlatte-vedtaksvurdering-kafka` er fortsatt egne apper.
`Kontekst` er behandling sitt tråd-lokale brukerobjekt og finnes ikke i de andre appene.

## Biblioteker og kommunikasjon

`libs/*-model` inneholder bare delte dataklasser/DTO-er. Øvrige biblioteker gir infrastruktur for blant annet database, Ktor, Kafka og logging.

- REST bruker Ktor med Azure AD / on-behalf-of. Maskinkall bruker `httpClientClientCredentials`, brukerflyt bruker `DownstreamResourceClient`, begge fra `libs/etterlatte-ktor`.
- Rapids & Rivers håndterer asynkrone meldinger. Rapid er intern; `etterlatte.vedtakshendelser` deler vedtak med andre systemer i Nav.
- Rivers arver `ListenerMedLogging`, kaller `initialiserRiver(...)` i `init` og håndterer `JsonMessage` i `haandterPakke(packet, context)`.

## Kotlin-konvensjoner

`config/ApplicationContext` kobler tjenester, DAO-er og klienter manuelt, uten DI-rammeverk. Tester injiserer mocks/stubber gjennom konstruktørparametere.
Bruk norske navn og etablerte domenetermer i kode, kommentarer og testbeskrivelser.

Database bruker rå JDBC via Kotliquery, ikke ORM. DAO-er tar `DataSource` eller `ConnectionAutoclosing`.
Flyway-skript ligger under `src/main/resources/db/migration/`; sjekk også miljømapper under `db/` før du velger versjonsnummer.
DB-tester bruker `@ExtendWith(DatabaseExtension::class)`. Hver app har sin egen extension med delt Testcontainers-Postgres og `@ResetDatabaseStatement` for trunkering mellom testklasser.

Gradle-pluginene i `buildSrc/src/main/kotlin/`:

| Plugin                | Innhold                                                                |
| --------------------- | ---------------------------------------------------------------------- |
| `etterlatte.common`   | Ktor-oppsett, stdlib, logging, metrikker, testavhengigheter og fat jar |
| `etterlatte.postgres` | PostgreSQL, Flyway, HikariCP og Testcontainers                         |

Versjoner styres i `gradle/libs.versions.toml`.

## Frontend-konvensjoner

Stier under gjelder `apps/etterlatte-saksbehandling-ui/client/`.

- `src/shared/api/apiClient.ts` wrapper `fetch` og returnerer `ApiResponse<T>` (`ApiSuccess<T>` eller `ApiError`).
- `Result<T>` i `src/shared/api/apiUtils.ts` har tilstandene `initial | pending | success | error` og brukes med `useApiCall`.
- Feature toggles deklareres i `FeatureToggle` i `src/useUnleash.ts`.
- `~` peker på `src/` i `tsconfig.json`. Bruk aliaser som `~shared/...` og `~components/...`.

## Bygg og lokal kjøring

Docker må kjøre for Postgres-testene. Sett `GITHUB_TOKEN` med `read:packages` for interne pakker.

```sh
./gradlew build
./gradlew test
./gradlew :apps:etterlatte-behandling:test
./gradlew :apps:etterlatte-behandling:test --tests "no.nav.etterlatte.modules.behandling.BehandlingServiceImplTest"
```

Backend-lint kjøres med ktlint via Husky, ikke Gradle. Installer med `brew install ktlint`.

Frontend har separate Yarn-oppsett i `client/` og `server/`. Installer med `yarn` i riktig mappe. Fra `client/`:

```sh
yarn dev
yarn test
yarn test src/path/to/file.test.ts
yarn build
yarn lint
```

Lokal oppstart:

1. Kjør `bash get-started.sh` én gang for Husky, Prettier og ktlint-hooks.
2. Hent appens secrets med `get-secret.sh`.
3. Kjør `docker compose up -d` fra app-mappen.
4. Bruk IntelliJ-konfigurasjonene i `.run` med [EnvFile-pluginen](https://plugins.jetbrains.com/plugin/7861-envfile).

For Colima:

```sh
export DOCKER_HOST=unix://${HOME}/.colima/default/docker.sock
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

Se [repoets README](../../README.md) for proxy, database, dev-tilganger og deployment.
