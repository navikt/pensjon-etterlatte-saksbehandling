# Sak og behandlinger

REST-appliksasjon og Kafka-produsent som holder styr på saker, behandlinger og oppgaver.

Fagmodulene for behandling, beregning, brev, grunnlag, oppgave, sak, trygdetid, vedtaksvurdering og vilkårsvurdering ligger under
`src/main/kotlin/modules/`, med tester under `src/test/kotlin/modules/`.

## Konsepter

### Sak

En sak er et overheng som representerer alt Nav vet eller gjør i forbindelse med en spesifikk ytelse til en spesifikk
person. Én person har et unikt saksnummer for en spesifikk ytelse.

### Behandling

En behandling representerer at noe skal gjøres knyttet til en sak. En behandling gjelder kun en sak, men det kan gjøres
mange behandlinger i samme sak.
Et eksempel på behandling er førstegangsbehandling av søknad om barnepensjon, eller en revurdering ved endring av
grunnlag som har innvirkning på ytelsen.

En Behandling starter når det er identifisert et behandlingsbehov. En behandling innebærer

1. Motta behandlingsbehov
2. Lagre persongalleri og gyldighetprøving
3. Lytte og sende ut melding om grunnlaget på en sak endrer seg

### Behandlingsbehov

Et behandlingsbehov representerer at det har skjedd noe som gjør at det må gjøres en behandling i en sak. Det kan for
eksempel være at Nav har mottatt en søknad.

### Oppgave

En oppgave representerer noe en saksbehandler må gjøre i forbindelse med en sak.

### Grunnlagsendringshendelse

En grunnlagsendringshendelse representerer en endring i grunnlag i en sak. Hendelsen er typisk en livshendelse som er
plukket opp av leesah-topicen i applikasjonen `etterlatte-hendelser-pdl`. En grunnlagsendringshendelse kan potensielt
føre til en revurdering dersom endringen påvirker vilkårsvurderingen for ytelsen.

## Flyt

### Opprette sak

En ny sak blir opprettet ved et `GET`-kall til `/personer/{id}/saker/{type}` hvor `id` er fødselsnummer og `type`
er `BARNEPENSJON` eller `OMSTILLINGSSTOENAD`.

### Behandlinger opprettes

Nye behandlinger opprettes ved kall på REST-endepunkter som finnes under `BehandlingRoutes.kt` - avhengig av hvilken
type behandling som skal opprettes. Eksempler er Førstegangsbehandling, revurdering og manuelt opphør. De ulike
endepunktene oppretter behandlinger av rett type som skrives til databasen. Det postes så en hendelse til Rapids &
Rivers med hendelsesnøkkel `BEHANDLING:OPPRETTET`.

### Registrer vedtakshendelser

Hendelser om vedtak påvirker statusen til en behandling. Når en vedtakshendelse mottas lagres den oppdaterte statusen
for behandlingen vedtakshendelsen gjelder. Det publiseres også vedtakshendelser for eksterne systemer.

### Sjekker om det finnes saker for grunnlagsendringshendelser

Når en grunnlagsendringshendelse er plukket opp i applikasjonen `etterlatte-behandling-kafka` kalles det på
endepunktet `/grunnlagsendringshendelse/{hendelsetype}` hvor `{hendelsetype}` er typen hendelse som er plukket opp.
Her sjekkes det om det finnes en sak tilhørende personen man har mottatt en hendelse for. På nåværende tidspunkt
lyttes det kun til hendelser om dødsfall hos søker.

### Vedtakshendelser for eksterne systemer

Kafka-topic'en **etterlatte.vedtakshendelser** benyttes til dette. Kontakt teamet for tilgang.

Oppdateringer av ACL skjer ikke automatisk ved merge. Kjør GitHub Actions-workflowen
[Deploy Kafka topics](../../../.github/workflows/kafka-topics.yaml) manuelt etter merge for å oppdatere topics i begge clustere.

| context  | manifest                                |
|:---------|:----------------------------------------|
| dev-gcp  | .nais/topic-vedtakshendelser-dev.yaml   |
| prod-gcp | .nais/topic-vedtakshendelser-prod.yaml  |

#### Meldingsinnhold

| Felt        | Datatype   | Beskrivelse                                                             |
|:------------|:-----------|-------------------------------------------------------------------------|
| ident       | String     | Fødselsnummer hendelsen gjelder                                         |
| sakstype    | String     | Sakstype: OMS, BP                                                       |
| type        | String     | Hva vedtaket gjelder: AVSLAG, INNVILGELSE, ENDRING, REGULERING, OPPHOER |
| vedtakId    | Long       | Unik identifikator for vedtaket                                         |
| vedtaksdato | yyyy-mm-dd | Dato vedtaket ble fattet                                                |
| virkningFom | yyyy-mm-dd | Dato vedtaket gjelder fra                                               |

- Se [Vedtakshendelse](./src/main/kotlin/modules/vedtaksvurdering/outbox/OutboxService.kt) for implementasjon.
- Dette er designet til å gå i tospann med denne [vedtaksinformasjonstjenesten](../etterlatte-api/README.md), dersom en trenger informasjon om utbetalt ytelse.
- **NB:** _REGULERING_ er en spesifikk variant av _ENDRING_. Spesialhåndtert da det vil komme et større volum av denne under den årlige reguleringen.


## Kom i gang

### Hvordan kjøre lokalt mot dev-gcp

Les [README](../../README.md) på rot i prosjektet.

...og legg til følgende linje nederst i `.env.dev-gcp` fila til saksbehandling-ui.

```
BEHANDLING_API_URL=http://host.docker.internal:8090
```

## Bygg og deploy

Appen bygges og deployes automatisk ved commits til `apps/etterlatte-behandling/**`.

For å trigge **manuell deploy** kan du gå til `Actions -> (velg workflow) -> Run workflow from <branch>`

### Beregning

Behandling eier beregning, beregningsgrunnlag, avkorting og sanksjoner. Konsumentene bruker `/api/beregning`, og behandling lagrer resultatene i `sakogbehandlinger`. Se [beregningsmodulen](../../.github/domenekontekst/beregning.md) og [avvikling av den gamle appen](../../.github/domenekontekst/beregning-migrering.md).

## Tester

`BeregningLokalIntegrationTest` dekker BP, OMS, avkorting og etteroppgjør med PostgreSQL. Den kontrollerer også hva som blir lagret ved databasefeil.

```sh
./gradlew :apps:etterlatte-behandling:test --tests "*BeregningLokalIntegrationTest"
```

Noen av testene bruker https://www.testcontainers.org/ for å starte en docker-container.
Testene fungerer med Colima som alternativ til docker desktop på mac, men vi har hatt problemer med at docker.sock
blir "borte" (typisk sier testen av det ikke finnes det docker-miljø, mens docker-kommandoer på cli går bra). Følgende
kommando oppretter ny symlink til colima sin docker.sock.

    sudo ln -s /Users/$(whoami)/.colima/docker.sock /var/run/docker.sock 

## Henvendelser

Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

### For Nav-ansatte

Interne henvendelser kan sendes via Slack i kanalen #team-etterlatte.
