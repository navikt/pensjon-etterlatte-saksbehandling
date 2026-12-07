# pensjon-etterlatte-saksbehandling

### Ny saksbehandlingsløsning for ytelser til etterlatte

Se [domenekonteksten](.github/domenekontekst/README.md) for saksgang, arkitektur og fagområder i Gjenny.

Monorepoet bruker `husky` for pre-commit-hooks. Denne kjører `Prettier` for frontend og `ktlint` for backend.
Før man starter å kode er det derfor viktig å kjøre `bash get-started.sh` fra Root. Da vil alle de tre overnevnte bli
installert.

## Gradle

Vi bruker personal access token (PAT) til autentisering for å hente intern pakker til prosjektet. Se [opprett nytt personlig token](https://github.com/settings/tokens/new).   
Legg til token i `$HOME/.zshrc` t.d `export GITHUB_TOKEN=<TOKEN>` for å opprette miljøvariabel. NB! Husk å autorisere tokenet mot navikt i Github

## Lokal bygg/test - docker

Docker må være installert og kjørende for at lokal bygg/test skal fungere. Hvis man bruker docker desktop så klarer
testene å finne docker socket automatisk. Hvis man har colima kjørende så må man sette opp noen miljøvariabler.

```
DOCKER_HOST=unix://${HOME}/.colima/default/docker.sock
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

* DOCKER_HOST peker docker app osv mot sock filen fra colima
* TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE setter sock adressen på innsiden av kontainere

# Lokal utvikling

## Kjør apper lokalt mot dev-gcp (`gjenny-lokal`)

`./gjenny-lokal` starter valgte backend-apper og saksbehandling-ui på egen maskin. Backend-appene kaller de samme
tjenestene som i dev-gcp, for eksempel PDL, oppgave og Dolly-data. Skriptet henter konfigurasjon og secrets fra
dev-gcp uten å opprette lokale `.env`-filer.

**Forutsetninger:** naisdevice er tilkoblet, `nais auth login` er kjørt, kube-konteksten `dev-gcp` finnes (`nais kubeconfig`), Docker kjører,
og `java` på PATH er JDK 25.

```shell
./gjenny-lokal                                   # velg apper med fzf
./gjenny-lokal etterlatte-behandling             # behandling + ui, ui går mot lokal behandling
./gjenny-lokal --klon-db etterlatte-behandling   # som over, med fersk kopi av dev-databasen
./gjenny-lokal --kun-ui                          # bare ui, mot appene i dev-gcp
./gjenny-lokal --hjelp
```

Skriptet gjør dette:

1. Sjekker verktøy og tilgang til secrets i `dev-gcp/etterlatte`.
2. Bygger appene med Gradle (`:apps:<app>:installDist`) før secrets er hentet. Appen startes som i IntelliJ, med
   `build/classes` og `build/resources` og avhengigheter fra `build/install/<app>/lib`, uten `app.jar`.
   `build/libs` brukes ikke, fordi endrede interne libs kan ligge igjen der i gammel versjon.
3. Leser `envFrom` og deretter `env` i rekkefølgen fra deploymenten, inkludert prefiks og referanser til secrets og
   configmaps. Klusterspesifikke verdier som `NAIS_CLUSTER_NAME`, `ELECTOR_*`, Kafka-tilkobling, `DB_*` og `OTEL_*`
   fjernes. Kafka-topicnavn beholdes. Interne adresser som `http://etterlatte-pdltjenester` byttes til ingress i dev
   eller til den lokale appen. Backend og UI-containere arver ikke appkonfigurasjon eller JVM-flagg fra shellet ditt.
4. Starter lokal Postgres fra appens `docker-compose.yml`. Med `--klon-db` kopieres dev-databasen inn via
   `nais cloudsql proxy`, uten at dumpen lagres på disk. Kopien gjenopprettes i en egen lokal database før den
   erstatter den eksisterende. Feiler dump eller gjenoppretting, beholdes den eksisterende databasen og oppstarten stopper.
5. Starter appen med debug-port og venter til `/health/isready` svarer. Koble til med run-configen `<app>.lokal-debug` i IntelliJ.
6. Starter frackend og Wonderwall i Compose-prosjektet `gjenny-lokal-ui` og vite med `yarn dev`.
   Skriptet stopper hvis en nødvendig port er opptatt. Åpne http://localhost:3000.

Ctrl+C stopper alt og fjerner ui-containerne. Stopper en av prosessene, stopper skriptet resten og sier fra.
Lokal Postgres fortsetter å kjøre.

Backend-secrets sendes gjennom pipes og eksporteres bare til JVM-prosessen. Docker lagrer derimot UI-secrets i
containerkonfigurasjonen mens containerne finnes. Dette oppsettet garanterer derfor ikke at alle secrets holdes
bare i minnet. Ved normal avslutning fjerner skriptet UI-containerne. Etter for eksempel `kill -9` kan du fjerne dem med:

```shell
docker rm -f gjenny-lokal-ui-frackend-dev-gcp gjenny-lokal-ui-wonderwall-dev-gcp
```

**Sperre mot prod:** Skriptet bruker alltid `--context dev-gcp`. Det stopper hvis deploymenten ikke har
`NAIS_CLUSTER_NAME=dev-gcp`, hvis en verdi inneholder `prod-gcp` eller `prod-fss`, hvis Azure-tenanten ikke er
trygdeetaten.no, eller hvis databasen ikke ligger på localhost.

**Dette må du vite:**

- Lokalt sendes ingenting på Kafka (`TestProdusent`), så flyter som går via Kafka stopper der. Ikke kjør `*-kafka`-apper
  mot dev, siden de deler consumer group med podene i dev.
- Lokalt regnes appen alltid som leder, så jobber kjører og kan opprette for eksempel oppgaver i dev.
- Første gang du bruker `--klon-db`, må du gi deg selv tilgang. Nais CLI bruker `dev-gcp` som miljønavn for Cloud SQL,
  ikke `dev`. For behandling:

  ```shell
  nais cloudsql grant etterlatte-behandling -e dev-gcp -t etterlatte --reason "Lokal utvikling"
  nais cloudsql prepare etterlatte-behandling -e dev-gcp -t etterlatte --reason "Lokal utvikling"
  nais cloudsql prepare etterlatte-behandling -e dev-gcp -t etterlatte --schema vilkaarsvurdering --reason "Lokal utvikling"
  ```
- Én app støttes når den har `apps/<app>/lokal.properties`. Der står porter og eventuelle overstyringer, men aldri
  secrets. Skriptet advarer om adresser som bare finnes inne i klusteret.

Regresjonstestene for skriptet bruker syntetiske data og krever bare Bash og `jq`, ikke tilgang til dev eller Docker:

```shell
/bin/bash tests/gjenny-lokal-test.sh
```

### Debug i IntelliJ

`gjenny-lokal` åpner debug-porten automatisk. Du trenger ikke et eget debug-valg eller EnvFile-pluginen.
Skriptet starter backend, mens IntelliJ kobler debuggeren til den kjørende prosessen.

1. Start backend i terminalen:

   ```shell
   ./gjenny-lokal etterlatte-behandling
   ```

2. Se etter `Listening for transport dt_socket at address: 5005` i loggen.
3. Velg `etterlatte-behandling.lokal-debug` i IntelliJs liste over run-configs og trykk **Debug** (insektikonet).
   Den delte [run-configen](apps/etterlatte-behandling/.run/etterlatte-behandling.lokal-debug.run.xml) ligger i repoet.
   Ikke start en ny backend fra IntelliJ.
4. Sett et breakpoint og utfør handlingen i UI-et som treffer koden.

Du trenger normalt bare å trykke **Debug** i IntelliJ etter at du har startet skriptet. Skriptet kobler ikke
IntelliJ til prosessen automatisk. Etter at backend er stoppet og startet på nytt, starter du debug-konfigurasjonen igjen.

Hvis den delte run-configen ikke vises, opprett den én gang under **Run → Edit Configurations → + → Remote JVM Debug**:

| Innstilling | Verdi |
| --- | --- |
| Name | `etterlatte-behandling.lokal-debug` |
| Debugger mode | Attach to remote JVM |
| Transport | Socket |
| Host | `127.0.0.1` |
| Port | `5005` |

Bruk `127.0.0.1`, ikke `localhost`, siden JVM-en lytter på IPv4. Porten må samsvare med `LOKAL_DEBUG_PORT` i
appens `lokal.properties`.

Hvis tilkoblingen feiler eller breakpointet ikke treffes:

- `Connection refused` betyr vanligvis at backend ikke kjører eller ikke har åpnet debug-porten ennå.
  Sjekk loggen og eventuelt `lsof -nP -iTCP:5005 -sTCP:LISTEN`.
- `--kun-ui` starter ingen lokal backend. Da går kallene til dev-gcp og treffer ikke lokale breakpoints.
- Appen starter med `suspend=n` og venter ikke på debuggeren. Oppstartskode kan derfor være kjørt før du kobler til.
- Et breakpoint som stopper alle tråder, stopper også appens health-endepunkt. Koble til etter at appen er klar hvis du
  ikke skal debugge selve oppstarten, ellers kan skriptets oppstartssjekk få timeout mens du undersøker koden.

## Hvordan kjøre en eller flere apper (manuelt)

Forutsetning: Man må installere pluginen [EnvFile](https://plugins.jetbrains.com/plugin/7861-envfile) i IntelliJ.

Det enkleste er å kjøre opp frontend og valgfri backend med docker compose som starter alt man trenger for at APIet skal
fungere.

1. **Hent secrets**

   Kjør scriptet `get-secret.sh` og velg applikasjon fra listen

2. **Kjør docker compose**

    Kjør kommando fra mappen til appen som skal startes:
    ```shell
    docker compose up -d
    ```
   Legg til `--build` hvis du trenger å bygge imaget på nytt. Mer info
   her: [docker compose up](https://docs.docker.com/engine/reference/commandline/compose_up/) \
   NB: Hvis du vil kjøre frontend mot lokal backend kan du lese mer her: [#frontend-mot-lokal-backend](#frontend-mot-lokal-backend)

3. **Kjør run config** \
   Config for å kjøre appen (i IntelliJ) ligger i `.run`. Denne skal dukke opp automatisk under `Run configurations` i
   IntelliJ. Link til app: http://localhost:3000

### Feilsøking

- `Not logged in or lacking rights. Ensure you're connected to naisdevice and gcp.`
    - Hvis du er sikker på du er tilkoblet både naisdevice og gcp, kan det være at du må sette default namespace på
      context:\
      `kubectl config set-context --current --namespace=etterlatte`
- `Error occurred while proxying request 0.0.0.0:8080/api/... to host.docker.internal:8090 [ECONNREFUSED]`
    - Kan oppstå hvis protokoll (`http://`) ikke er satt.
- Run config for backend bruker [EnvFile](https://plugins.jetbrains.com/plugin/7861-envfile) i IntelliJ, så pass på at
  denne pluginen er installert før kjøring.

### Frontend mot lokal backend

Frontend kommuniserer med backend via `host.docker.internal`. \
Du må derfor legge til legge til `127.0.0.1 host.docker.internal` i `/etc/hosts`

Om du skal kjøre med frontend og wonderwall mot lokal backend må du overskrive backend-appen sin 
`*_API_URL` i `./apps/etterlatte-saksbehandling-ui/.env.dev-gcp`. 

Se i filen `config.ts` for å se hvilke `_API_URL` verdier som kan overskrives. 

Eksempel på overskrevet verdi: \
`BEHANDLING_API_URL=http://host.docker.internal:8090`

### Postgres (DB)

Apper som har en database vil få dette opprettet ved å kjøre `docker-compose up -d`. Alternativt er det mulig å
kjøre en proxy mot gcp-dev ved å kjøre `nais postgres proxy <appnavn>`. Merk at for at dette skal fungere
kan det ikke sendes passord ved opprettelse av database-kobling.

**OBS:** Ved bruk av proxy til lokal kjøring må du passe på å ikke endre på Flyway-scripts i prosjektet.


#### Kopiere database fra dev-gcp til lokal database

Vi har et skript `clone-dev-db.sh` som lar deg klone en database i dev-gcp til din lokale postgresnholdet i lokal database med innhold fra dev-gcp.
Du trenger psql først, og en mulighet er `brew install postgresql`. 
For å klone behandling-databasen (hvor 5439 er porten hvor lokal DB for behandling kan nås):
```
sh clone-dev-db.sh -d sakogbehandlinger -p 5439 -u trond.valen@nav.no
```

### Tilgang for saksbehandler i dev

For tilgang til Gjenny i dev må saksbehandler være medlem av følgende AD-grupper:
```
0000-GA-GJENNY_SAKSBEHANDLER
0000-GA-GJENNY_ATTESTERING
```

I tillegg må det legges inn følgende enheter i Axsys med tema `PEN`, `EYO` og `EYB`:
```
4411
4483
4808
4405
4803
4815
0001
4862
4817
```
Administrering av saksbehandlere i dev gjøres i [IDA](https://ida.intern.nav.no/). Logg inn med din NAV-ident.

# Bygg og deploy

En app bygges og deployes automatisk når en endring legges til i `main`.

For å trigge **manuell deploy** kan du gå til `Actions -> (velg workflow) -> Run workflow from <branch>`

## Arbeidsflyter og bygging
Foruten lokal Gradle-bruk skjer bygging via Github Actions. Vi har definert flere arbeidsflyter (workflows) som spiller sammen.
Hver app har sin app-etterlatte-[appnavn].yaml i .github/workflows. Denne fila må ha samme navn som appen har under apps/

Denne spesifiserer noen parametre og kaller igjen videre. I en pull request blir test-bygget kjørt, ved merge til main blir bygg- og deploy-bygga kjørt
Vi har én .test.yaml og én .build-and-deploy.yaml som alle apps bruker. build tagger imaget med sha samt hvilken git-grein det blir bygga fra (oftest main).

Fra GitHub er det også mulig å kjøre et bygg for en enkelt app på valgfri git-grein. Denne bruker samme byggejobb som nevnt over.

For å sette alle applikasjonene i dev tilbake til main, har vi en egen byggejobb _etterlatte-tilbakestill-alle.yaml_. Denne deployer for kvar applikasjon nyaste image som er tagga med _main_.

For frontend-appen _saksbehandling-ui_ gjør vi det litt annerledes, så den har sine egne byggejobber deklarert i si yaml-fil.

## Sjekker
Vi bruker gradle.pluginen `Gradle License Report` for å sjekke lisensene til avhengighetene våre. Denne kjøres per nå manuelt, med kommandoen `gradle generateLicenseReport`.

I frontend bruker vi `license-checker-rseidelsohn`, som kjøres automatisk i GitHub-actions-byggejobben, og som kan køyrast manuelt med `yarn lisenssjekk`

# Varsling
Det legges ut varsler om feilmeldinger i appene på Slack i kanalen `#team-etterlatte-alerts-dev` og `#team-etterlatte-alerts-prod`

# Henvendelser

Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

## For Nav-ansatte

Interne henvendelser kan sendes via Slack i kanalen #team-etterlatte.

# Feature toggling

For å kunne bruke [unleash](https://etterlatte-unleash-web.nav.cloud.nais.io/) så må apiToken ressurs være deployet til
GCP miljøene med kubectl apply:

`kubectl apply -f unleash-apitoken-(development|production).yaml`

Dette oppretter en envFile som lastes i app/*/.nais/(dev|prod).yaml filene og som gir to miljøvariabler:

* UNLEASH_SERVER_API_URL (husk å legge til /api)
* UNLEASH_SERVER_API_TOKEN (API token for miljøet)


# Kode generert av GitHub Copilot

Dette repoet inneholder forekomster av kode generert av GitHub Copilot.
