# Migrering av beregning til behandling

Dette er midlertidig migreringsstatus og historikk, ikke en beskrivelse av ferdig arkitektur.
For domenelogikken, se [beregning](beregning.md).
Oppdater dokumentet når et migreringssteg merges, aktiveres eller rulles tilbake.
Ikke likestill kopiert kode, merget kode, deployet kode og aktivert funksjonalitet.

## Obligatorisk kontroll av endringer i den frittstående appen

Før hver endring eller gjennomgang av migreringen, og før merge eller aktivering, skal agenten
alltid kontrollere om `apps/etterlatte-beregning` har fått endringer som også må inn i
behandling sin kopierte beregningsmodul. Dette gjelder så lenge begge implementasjonene finnes.
Statusdatoen i dette dokumentet er ikke bevis på at implementasjonene er avstemt.

1. Hent oppdatert `main` og gjennomgå kildehistorikken siden siste dokumenterte avstemming,
   også for berørte delte biblioteker. Hvis siste avstemte kildecommit er ukjent, finn
   kopieringsgrunnlaget og sammenlign derfra. Ikke anta at arbeidsgrenen er oppdatert.
2. Kontroller databaseendringer, inkludert Flyway-skript, tabeller, kolonner, indekser og
   repository-spørringer. Kontroller også beregningsregler, tjenester, validering,
   modeller/DTO-er, JSON-kontrakter, toggles, konfigurasjon og tilhørende tester.
3. Vurder hver relevant kildeendring mot `apps/etterlatte-behandling/src/main/kotlin/modules/beregning`,
   behandling sine databasemigreringer og oppkoblingen rundt modulen. Overfør nødvendige
   endringer og tester uten å gjeninnføre HTTP-klienter eller andre avhengigheter som bevisst
   er erstattet. Bruk nye Flyway-migreringer ved behov, aldri endre allerede kjørte skript.
4. Dokumenter hvilken kildecommit som er kontrollert, hvilke endringer som er overført,
   og hvorfor eventuelle endringer ikke gjelder den kopierte modulen. Oppgi uavklarte avvik
   eksplisitt. Ikke erklær migreringen klar for merge eller aktivering før disse er avklart.

## Nåværende tilstand

Kildehistorikken er sist kontrollert 2. desember 2026 mot `origin/main` på commit
[`e9478b230`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/e9478b230).
Miljøverdiene nedenfor kommer fra manifestene,
ikke fra en live-avlesning av prod eller Unleash.

Med produksjonsoppsettet i `main` kjører beregningslogikken fortsatt i
`etterlatte-beregning`. UI-ens BFF og behandling sine eksisterende `BeregningKlient`-brukere
kaller denne appen over HTTP. Andre konsumenter, blant annet beregning-kafka, brev-api
og statistikk, bruker også fortsatt beregningsappen.

Databasen `beregning`, eid av `etterlatte-beregning`, er fortsatt autoritativ for
beregningsmodulens data. `sakogbehandlinger`, eid av `etterlatte-behandling`, har fått
kopiert og oppdatert tabellstruktur, men det er ikke det samme som å flytte data eller
bytte autoritativ database. Ingen av migreringsstegene nedenfor kopierer produksjonsdata.

### Brytere som er merget til main

| App | Miljøvariabel | Dev | Prod | Hva den styrer |
| --- | --- | --- | --- | --- |
| `etterlatte-beregning` | `BRUK_INTERN_BEREGNING` | `true` | `false` | Registrering av CRUD-rutene under `/api/beregning/intern`. De ordinære beregningsrutene påvirkes ikke. |
| UI-ens BFF | `BRUK_INTERN_BEREGNING` | `false` | `false` | Backend og token-scope for `/api/beregning`: `false` velger beregning, `true` velger behandling. |
| Beregning-kafka | `BRUK_INTERN_BEREGNING` | `false` | `false` | Backend og token-scope for alle tre rivers: `false` velger beregning, `true` velger behandling. |
| Brev-api | `BRUK_INTERN_BEREGNING` | `false` | `false` | Backend og token-scope for alle operasjonene i `BeregningKlient`. |
| Statistikk | `BRUK_INTERN_BEREGNING` | `false` | `false` | Backend og token-scope for beregning og ferdig avkorting. |
| Testdata-behandler | `BRUK_INTERN_BEREGNING` | `false` | Ikke deployet | Backend og token-scope for beregning, beregningsgrunnlag og avkorting. |
| `etterlatte-behandling` | `BRUK_INTERN_BEREGNING` | `false` | `false` | Aktivering av den flyttede beregningsmodulen og rutene under `/api/beregning`. |
| `etterlatte-behandling` | `BRUK_EGEN_DATABASE_FOR_BEREGNING` | `false` | `false` | Datakilde for alle seks repositories: `false` velger CRUD i beregning, `true` velger lokal JDBC. |

Bryterne er miljøvariabler som leses ved oppstart, ikke Unleash-toggles.
Samme navn betyr ikke en felles bryter på tvers av apper. Endring krever deployment/omstart.
CRUD-rutene i prod er altså fortsatt deaktivert, og UI er ikke flyttet i noen av miljøene.

Behandling sine migreringsbrytere ble merget i
[#9069](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9069) 23. november.
Begge er fortsatt deaktivert i manifestene, som beskrevet under «Forberedt, men ikke aktivert».

Unleash-bryterne for selve beregningsreglene er separate fra ruting og databasevalg.
Unleash bruker appnavnet fra `NAIS_APP_NAME` og eventuell brukerident.
Når regelkjøringen flyttes fra beregning til behandling, må appnavnbegrensninger og
brukerbaserte strategier fortsatt gi tilsiktet resultat. Verdiene i Unleash er ikke
dokumentert som kontrollert her.

## Mergede steg

Historikken gjelder flyttingen av beregningsmodulen og relevant toggle-støtte.
PostgreSQL-versjonsoppgraderinger er ikke flytting av data fra `beregning` til `sakogbehandlinger`.

### 11. august 2026: opprett tabellstrukturen i behandling

[#8824](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8824),
commit [`859072b0f`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/859072b0f).

La til `V354__beregning_schema.sql` i behandling med tabeller og indekser fra beregningsdatabasen.
Dette forberedte lagring i `sakogbehandlinger`. Flyway endret databasestrukturen ved kjøring,
men migreringen flyttet ingen data og endret ikke hvilken app som beregner eller lagrer aktive beregninger.

### 21. oktober 2026: brukerfiltrerte beregningsbrytere

[#8973](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8973),
commit [`98da15e06`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/98da15e06).

La til brukerident i Unleash-konteksten i beregning og flere andre apper, slik behandling allerede hadde.
Formålet var å kunne prøve nye beregningsregler per Gjenny-bruker.
Dette påvirket runtime-evalueringen av brukerbaserte toggles, men flyttet ingen beregningskall eller data til behandling.

### 11. november 2026: kopier repositories og dataklasser

[#9041](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9041),
commit [`a82e4b26a`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/a82e4b26a).

Kopierte repository-laget og dataklasser til `no.nav.etterlatte.modules.beregning`, med
domenepakker og tilsvarende teststruktur. `V362__oppdatere_beregning_schema.sql` oppdaterte
tabeller med blant annet vedtaksreferanse, innvilgede måneder og `vedtaksperioder`.
Dette gjorde behandling klar til å eie persisteringen senere. Databasestrukturen ble endret,
men eksisterende kall og beregningslogikken i beregningsappen ble beholdt.

### 12. november 2026: kopier tjenester, regler og API-ruter

[#9042](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9042),
commit [`df0355435`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/df0355435).

Kopierte tjenester, regler, validering, mappere, HTTP-klienter og tester til beregningsmodulen
i behandling. De seks rutefamiliene beholdt HTTP-metoder og URL-stier.
Formålet var å flytte koden før avhengigheter og kallere ble lagt om.
Rutene og tjenestene ble ikke koblet inn i applikasjonen, så dette flyttet ingen runtime-trafikk.

### 12. november 2026: tilby CRUD fra beregningsappen

[#9043](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9043),
commit [`6eb468916`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/6eb468916).

La til 27 interne endpoints under `/api/beregning/intern`. De kaller eksisterende repositories
uten regelkjøring, og slipper bare inn systemtoken fra behandling. Jackson-tilpasninger
bevarer modellene og JSON-kontrakten over HTTP.
Dette lar behandling kjøre logikken før databasen flyttes.
CRUD-rutene ble aktivert i dev og deaktivert i prod med miljøvariabelen
`BRUK_INTERN_BEREGNING`. Eksisterende endpoints og kallere ble beholdt; ingen data ble flyttet.

### 17. november 2026: forbered UI-ruting til behandling

[#9046](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9046),
commit [`8c919ac6e`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/8c919ac6e).

La til valg av backend og token-scope i BFF-en via `hentBeregningApiConfig`.
Formålet var å kunne flytte UI-trafikken uten å endre frontendens API-kontrakt.
`BRUK_INTERN_BEREGNING` ble satt til `false` i både dev og prod.
UI-trafikken fortsatte derfor til beregning; dette registrerte ikke beregningsruter i behandling.

### 17. november 2026: erstatt HTTP-avhengigheter inne i den kopierte modulen

[#9047](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9047),
commit [`cccaadf6b`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/cccaadf6b).

Fjernet den kopierte modulens klienter for behandling, grunnlag, trygdetid, vedtaksvurdering
og vilkårsvurdering. De kopierte tjenestene bruker i stedet behandling sine egne tjenester.
Tilpasset transaksjonsgrenser, tilgangssjekker og statusfeil, og validerte at behandlinger
i etteroppgjør tilhører samme sak.
Dette forberedte intern kjøring, men aktiverte ikke modulen.

PR-en erstattet **ikke** behandling sin eksisterende `behandling.klienter.BeregningKlientImpl`.
Etteroppgjør, vedtaksbehandling og øvrige brukere av dette grensesnittet fortsatte å kalle
beregningsappen. Tittelen på PR-en betyr derfor ikke at alle beregningskall allerede er interne.

## Forberedt, men ikke aktivert

### Merget til main

Tabellstruktur, repositories, tjenester, regler, API-ruter, CRUD-endpoints og BFF-ruting
finnes i `main`. Den kopierte beregningsmodulen er koblet inn i behandling sin
runtime, men aktiveringsbryteren er av. UI-bryteren er også av, og CRUD er bare aktivert i dev.
En klasse eller rute i `modules/beregning` er ikke bevis på at produksjon bruker den.

### Merget PR #9069

[#9069](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9069) ble merget
23. november 2026 med commit
[`fa81b829e`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/fa81b829e).
Den inneholder følgende forberedende commits:

| Commit | Endring og hensikt |
| --- | --- |
| [`ce92dab44`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/ce92dab44) | Innfører grensesnitt for de seks repositories, slik at tjenestene ikke trenger å kjenne datakilden. |
| [`6cde828eb`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/6cde828eb) | Implementerer grensesnittene i `BeregningCrudKlient`, med systemtoken mot beregningsappen og bevart JSON-kontrakt. |
| [`41a806325`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/41a806325) | Innfører `BeregningRepositoryModule` og ett felles databasevalg for alle seks repositories. Standardvalget er CRUD, ikke behandling sin database. |
| [`e1c28aed0`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/e1c28aed0) | Kobler sammen tjenester og ruter i `BeregningModule` bak en deaktivert aktiveringsbryter, med tilgangssjekker og nødvendige transaksjoner. |

PR-en setter følgende verdier i behandling, både i dev og prod:

| Miljøvariabel | Verdi | Virkning |
| --- | --- | --- |
| `BRUK_INTERN_BEREGNING` | `false` | De flyttede API-rutene registreres ikke, og beregningstjenestene aktiveres ikke. Med `true` registreres rutene i behandling. |
| `BRUK_EGEN_DATABASE_FOR_BEREGNING` | `false` | Ved aktivering bruker alle seks repositories CRUD-API-et i beregning. Med `true` bruker de lokal JDBC mot `sakogbehandlinger`. |

Begge har standardverdi `false` og leses ved oppstart. Å aktivere modulen betyr derfor
ikke at databasen også flyttes. Mellomsteget er:

```text
behandling/modules.beregning -> BeregningCrudKlient -> beregning/intern -> databasen beregning
```

Ingen app skal koble seg direkte til den andre appens database.
Det finnes ingen automatisk synkronisering, dobbeltskriving eller fallback mellom databasene.

### Merget PR #9070: behandling sine kallere

[#9070](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9070) ble merget
23. november 2026 med commit
[`7fe221cbc`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/7fe221cbc).
Den legger til `BeregningKlientIntern` for alle de 16 operasjonene i `BeregningKlient`.
`KlientModule` velger den interne adapteren når behandling sin
`BRUK_INTERN_BEREGNING=true`; ellers beholdes `BeregningKlientImpl` over HTTP.
Avhengighetene initialiseres ved behov for å unngå sirkler mellom behandlingstjenestene og beregningsmodulen.

Dette omfatter blant annet etteroppgjør, vedtaksbehandling, brevdata, inntektsjustering,
automatisk revurdering og sanksjonsoppslag. `VedtakOgBeregningSammenligner` har ikke selv
en klient; den får beregning og avkorting fra `VedtakBehandlingService`, som bruker det samme grensesnittet.
Tilgangssjekker beholdes. Feil fra interne tjenester sendes videre, uten automatisk HTTP-retry.
Manifestverdiene endres ikke, så endringen aktiverer ikke den nye stien.

### Avstemming ved merge av main 23. november

Endringene i beregningsappen og berørte delte biblioteker siden `e9408d1ca` er kontrollert
mot `fa81b829e`. Den kopierte modulen har fått regelen som gir månedsinntekt lik null når
ingen måneder er innvilget, med regelversjon `1.4` og tilhørende test. Den har også fått
valg av beregningsmetode fra overstyrte beregningsperioder i brevdata, uten å gjeninnføre
HTTP-klienter. `FORLENGET_OMS` kommer fra det delte modellbiblioteket og trenger ingen kopi.
Det er ingen database- eller Flyway-endringer i beregningsappen siden denne avstemmingen.

Kildehistorikken er kontrollert på nytt mot `7fe221cbc`. Endringene siden `e9408d1ca`
(`cae0ab2e4`, `dd0d6c693` og `bfb73088c`) er dekket av avstemmingen ovenfor.
Fra `fa81b829e` til `7fe221cbc` er det ingen nye endringer i beregningsappen eller de
berørte delte bibliotekene som må overføres.

Ved kontroll mot `668d269a0` 24. november er det ingen nye kildeendringer i
beregningsappen eller de berørte delte beregnings- og databasebibliotekene siden
`7fe221cbc` som må overføres.

### Merget PR #9077: øvrige konsumenter

[#9077](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9077) ble merget
30. november 2026 med commit
[`836821728`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/836821728).
Den forbereder `BRUK_INTERN_BEREGNING` i beregning-kafka, brev-api,
statistikk og testdata-behandler. Alle verdier er `false`, både i dev og prod
der appen er deployet. Merge betyr ikke deployment eller aktivering.
UI og behandling beholder bryterne fra de tidligere stegene.

| Konsument | Når bryteren er `true` | Konfigurasjon |
| --- | --- | --- |
| UI-ens BFF | `/api/beregning` går til behandling med behandling-scope | Eksisterende `BEHANDLING_API_URL` og `BEHANDLING_API_SCOPE`; beregning-verdiene beholdes for rollback. |
| Brev-api | Alle operasjonene i `BeregningKlient` bruker behandling | Eksisterende `behandling.resource.url` og `behandling.client.id`. Brevflyten endres ikke. |
| Statistikk | Beregning og ferdig avkorting hentes fra behandling | `BEHANDLING_URL` og eksisterende `BEHANDLING_AZURE_SCOPE`; gammel backend bruker `BEREGNING_URL` og `BEREGNING_AZURE_SCOPE`. |
| Beregning-kafka | Alle tre rivers bruker behandling gjennom samme `BeregningService` | `BEHANDLING_URL` og `BEHANDLING_AZURE_SCOPE`; gammel backend bruker `BEREGNING_URL` og `BEREGNING_AZURE_SCOPE`. |
| Testdata-behandler | Beregning, beregningsgrunnlag og avkorting bruker behandling | `behandling.azure.scope`, `behandling.client.id` og `behandling.resource.url`, sistnevnte fra `ETTERLATTE_BEHANDLING_URL`. Bare dev. |

Beregning-kafka får outbound-tilgang til behandling og tilsvarende inbound-regel i
behandling i begge miljøer. De øvrige konsumentene har allerede nødvendige tilganger.
Tilgangene til beregning beholdes så lenge gammel ruting og CRUD fortsatt brukes.
Ingen konsument prøver gammel backend automatisk hvis den valgte backend feiler.
Kotlin-appene avviser ugyldige bryterverdier ved oppstart.

Søk i sporet kildekode og konfigurasjon ved arbeidet med #9077 fant ingen flere direkte konsumenter.
Det omfatter også UI-ens lokale Azure-app. Beregning-modellbiblioteker i blant annet
api og behandling-kafka er ikke HTTP-konsumenter av beregningsappen.
De seks rutefamiliene beholder metoder og stier under `/api/beregning`, inkludert
sletting av avkorting, overstyring og sanksjoner.

Fra `d5253ab84` til `836821728` er den frittstående beregningsappen uendret.
Det delte `EnvKey` får `BEREGNING_URL` for konsumentvalget. Den kopierte modulen får
også en tidligere utelatt diagnostikkendring: feilen for perioder utenfor årsoppgjøret
oppgir året. Dette endrer ikke valideringen eller beregningsreglene.
Endringene følger med fra `main` og trenger ingen ekstra kopi.

### Avstemming av indekser 30. november

Kildehistorikken siden `668d269a0` er kontrollert mot `origin/main` på `d5253ab84`.
Arbeidsgrenen kopierer alle 15 indeksene fra beregning sine migreringer V71 og V72
([#9084](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9084) og
[#9086](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9086)) til behandling
i `V364__indekser_avkorting.sql`, uten `CONCURRENTLY`. Eksisterende migreringer endres ikke.
Dette flytter ingen data og aktiverer ikke lokal lagring. Endringene i oppstartsinnstillinger
og delt Flyway-oppsett i [#9087](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9087)
krever ingen endring i den kopierte beregningsmodulen.

### Merget PR #9083: sikrere skriving via CRUD

[#9083](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9083) ble merget
30. november 2026 med commit
[`f541fc298`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/f541fc298).
Endringen aktiverer ikke beregningsmodulen. Mellomsteget bruker fortsatt CRUD mot
databasen `beregning`; ingen URL-konfigurasjon, brytere eller produksjonsdata flyttes.
Endringene i repository-laget er gjort i både beregningsappen og den kopierte modulen.

I de flyttede tjenestene forberedes beregning, validering, oppslag og returdata før
skriving så langt avhengighetene tillater. Lokal status oppdateres før det siste
CRUD-kallet i samme lokale transaksjon. Ved feil i kallet rulles status tilbake.
Anvendt trygdetid for BP lagres først etter vellykket regelkjøring.

Ved ordinær lagring av beregningsgrunnlag holdes eksisterende `vedtaksperioder`
utenfor skriveobjektet. De tas bare med i returdataene, slik at lagringen ikke
sletter og setter inn periodene på nytt. Eksplisitt lagring av perioder, som ved
kopiering av grunnlag, er fortsatt ikke atomisk i repository-et og må sikres separat.

`AvkortingRepositoryTest` sammenligner DTO-ene før og etter lagring for begge regelsett,
med flere år, restanse, sanksjoner og faktisk inntekt. Interne objekter er ikke identiske:
gjenlesing utelater `maanederInnvilgetRegelResultat`, og JSON-tall kan få en annen
representasjon i databasen. Testene kontrollerer API-dataene og innvilgede måneder.

`EtteroppgjoerService` beregner avkorting og resultat i minnet før én ny
`PUT /api/beregning/intern/etteroppgjoer/{forbehandlingId}` lagrer begge med samme
`TransactionalSession`. Kontrollen krever nøyaktig ett etteroppgjør, riktig år og en
resultatreferanse til dette årsoppgjøret. Ulikheter avvises før eksisterende data slettes.
En lagringsfeil ruller tilbake både avkorting og resultat. Ved reberegning oppdateres
referansene til avkorting og vedtak, slik at resultatet ikke peker på slettede data.
En ekstra gjenlesing etter commit er ikke nødvendig for denne atomisiteten.

#### Risiko som også finnes i dagens produksjonssti

Den frittstående beregningsappen lagrer allerede beregning og avkorting før den ber
behandling oppdatere status over HTTP. Se
[`BeregningService`](../../apps/etterlatte-beregning/src/main/kotlin/beregning/BeregningService.kt)
og [`AvkortingService`](../../apps/etterlatte-beregning/src/main/kotlin/avkorting/AvkortingService.kt).
Hvis statuskallet feiler etter commit, blir dataene lagret selv om behandling beholder
gammel status. CRUD-mellomsteget har samme type risiko, men en ny plassering av
nettverksgrensen. Det gir ikke garanti for at feil oppstår like ofte i de to stiene.

I den flyttede stien rulles lokal status tilbake hvis CRUD-kallet feiler. En timeout
eller et ugyldig svar kan likevel komme etter at beregning har committet.
`BeregningCrudKlient` logger da en advarsel med operasjon og behandlings-ID når den er
tilgjengelig, ellers ressursens ID eller sti. Skrivefeil med HTTP 5xx og uventede
vellykkede statuskoder logges også som uavklart utfall. Payload og feilmelding fra
transport eller deserialisering tas ikke med i denne advarselen. Feilen sendes videre.
Lesinger logges ikke som uavklart skriving, heller ikke lesinger som bruker POST.
Ved rollback logger `DatabaseContext` bare unntakstypen i vanlig logg. Hele unntaket,
inkludert årsakskjeden som kan inneholde svarverdier fra deserialisering, går til sikker logg.

#### Gjenoppretting ved nytt beregningsforsøk

Ved uavklart utfall gjentar saksbehandler beregnings- eller avkortingssteget på samme
behandling før arbeidet fortsetter. Disse lagringene erstatter tidligere rader.
Et nytt vellykket forsøk lagrer resultatet og oppdaterer lokal status.
Testen `BeregningCrudRecoveryTest` dekker commit etterfulgt av tapt svar, lokal rollback
og et nytt forsøk uten dupliserte beregningsperioder.

Dette er ikke en generell retry-regel for opprettelse av revurderinger, sanksjoner,
Kafka-publisering eller andre flertrinnsflyter. Avklar hvilke delsteg som er fullført
før slike flyter gjentas. Ved gjentatte feil eller mistanke om inkonsistente data
må saken avklares før vedtak fattes. Ikke slett tidligere lagrede data eller endre
status manuelt for å komme videre.

En gammel status er heller ingen garanti for at neste steg er sperret, særlig når
behandlingen allerede var avkortet. En egen kontroll av samsvar mellom grunnlag,
beregning og avkorting før vedtak fattes er et separat tiltak. Denne endringen
innfører ikke en slik kontroll, kompensasjon eller en vedvarende migreringssperre.

Integrasjonstestene viser dette også når avkortingen starter fra `AVKORTET`:
statusen blir stående selv om inntektsendringen feiler, og dataene kan være committet
før et CRUD-svar går tapt. Statusen alene avklarer ikke skriveutfallet.

Ved feil under kopiering av sanksjoner kan grunnlag og vedtaksperioder allerede være
kopiert. Et nytt forsøk på hele kopieringen avvises fordi målgrunnlaget finnes.
Erstatning av vedtaksperioder kan slette gamle perioder før innsettingen feiler.
Deaktivering av overstyring kan lagre flagget før sletting av overstyrt grunnlag feiler.
Avklar slike delvise utfall før arbeidet fortsetter. Anvendt trygdetid lagres som
historikk, så et nytt beregningsforsøk legger til rader i stedet for å erstatte dem.

Følgende flyter har fortsatt flere transaksjoner:

- Lokal status og CRUD har ikke distribuert rollback. Ved timeout etter commit i
  beregning kan bare behandling sin lokale transaksjon rulles tilbake. Også ved lokal
  JDBC har den samlede repository-operasjonen en egen transaksjon.
- `lagreOgBeregnFaktiskInntekt` gjør nå utlandsoppslag og oppdaterer relatert revurderingsstatus
  før beregningskallet. Lagring av forbehandlingen og hendelser trenger resultatet og må
  fortsatt skje etterpå; de inngår ikke i beregningsdatabasens transaksjon.
- Årlig og mottatt inntektsjustering oppretter avkorting før nye grunnlag beregnes, og
  gjenleser deretter avkortingen. Hver lagring er atomisk, men hele flyten er ikke det.
- Opprettelse av etteroppgjørsrevurdering committer behandlingen før kopiering og
  beregning. Feil senere i flyten kan fortsatt etterlate en delvis opprettet revurdering.
- Beregning med anvendt trygdetid, kopiering av grunnlag og sanksjoner samt deaktivering
  av overstyring bruker fortsatt flere CRUD-kall. Disse har ikke felles rollback.

Full atomisitet krever at hele flyten bruker én transaksjon. Avbrutte flertrinnsflyter
må inntil videre avklares før de eventuelt gjenopptas. Det er ikke nok å flytte et metodekall.
Beregning må deployes med det nye samlede endepunktet før behandling tar det i bruk.

### Arbeidsgren: integrasjonstester for databasevalget

`BeregningDatakildeIntegrationTest` sammenligner en full OMS-beregning og avkorting
med lokal JDBC og med `BeregningCrudKlient` mot beregningsappens faktiske CRUD-ruter.
Begge datakilder bruker PostgreSQL, med separate skjemaer og appenes egne migreringer.
To inntektsår og sanksjon prøves med både gamle og nye beregningsregler.
Genererte beregnings- og periode-ID-er og kjøretidspunkter holdes utenfor sammenligningen.

Testene oppretter nye repository- og tjenesteinstanser for hvert databasevalg og
prøver bytte frem og tilbake etter at testdataene er avstemt. De viser også at
databasevalget verken kopierer data eller gir fallback. Feilscenariene dekker
validering, databasefeil under reberegning, HTTP-feil, timeout før og etter commit,
ugyldig JSON og uventet HTTP-status etter commit. Lokal status, lagrede data og
et nytt forsøk uten duplikater kontrolleres.

De offentlige API-ene prøves med `BRUK_INTERN_BEREGNING` av og på, med den opprinnelige
beregningsappens ruter som sammenligningsgrunnlag. Når modulen er aktivert, prøves begge
databasevalg. BP-beregning og anvendt trygdetid, full OMS-beregning og avkorting samt
etteroppgjør med faktisk inntekt og utbetalingsperioder sammenlignes. Lagrede API-svar
og referanser til avkorting og vedtak kontrolleres. Oppslag i andre fagområder og
tilgangssjekker er mocket; testene erstatter ikke kontroll av deployet oppsett.

Paritetstestene med taggen `beregning-produksjonsregler` kjører i en egen JVM gjennom
`beregningProduksjonsreglerTest`, som er en avhengighet til den vanlige `test`-tasken.
De bruker uendrede produksjonsregler og grunnbeløpsoppslag i begge implementasjoner.
Database- og feiltestene beholder eksplisitte grunnbeløpsoppslag i sin separate JVM.
Grunnbeløpsfilen på classpath kontrolleres mot beregningsappens fil.

Hver paritetsflyt får nye behandlings-, forbehandlings- og inntekts-ID-er.
Bare tilsvarende inngangsdata lagres før kjøring, og begge datakilder kontrolleres
for fravær av tidligere resultater. Dette er separat fra testene som gjenbruker data
for å prøve bytte frem og tilbake.
I tillegg til begge offentlige API-er prøves `KlientModule` → `BeregningKlientIntern`
med ekte beregningstjenester og repositories og begge databasevalg. Dette dekker
beregning, avkorting til vedtak, beregning og gjenlesing av etteroppgjør og samlede
brevdata. Det er ikke en test av hele vedtaks- eller brevflyten.

Feiltestene dekker delvis kopiering av grunnlag og sanksjoner, erstatning av
vedtaksperioder, deaktivering av overstyring og reberegning fra `AVKORTET`.
Samlet etteroppgjørslagring prøves med både databasefeil og HTTP-feil eller timeout
før og etter commit. Testene kontrollerer at referansene stemmer etter et nytt forsøk.
De dokumenterer også flytene som fortsatt krever særskilt avklaring, uten å innføre
en vedvarende sperre.

Kildeendringene fra `836821728` til `f541fc298` er kontrollert: repository-endringene
for avkorting og samlet etteroppgjørslagring finnes også i den kopierte modulen.
CRUD-endepunktet har tilhørende støtte i `BeregningCrudKlient`. Det er ingen nye
beregningsregler, delte bibliotekendringer eller Flyway-skript i beregningsappen
i dette intervallet som må overføres. Testarbeidet endrer ingen brytere eller produksjonsdata.

En ny kontroll 3. desember 2026 av `f541fc298..a2258281c` fant ingen endringer i `apps/etterlatte-beregning`
eller `libs/`. Det er derfor ingen nye kildeendringer å overføre fra dette intervallet.

## Gjenstående steg

1. **Aktivering.** Sikrere CRUD-skriving er merget, men ikke aktivert av merge.
   Prøv flytene i dev først, også med begge datakilder og relevante testdata.
   Når CRUD brukes, må beregningsappen ha CRUD-rutene aktivert før behandling aktiveres.
   Aktiver behandling før noen konsument sendes dit. Kontroller faktisk deployet versjon, tilgangskontroll,
   Unleash-kontekst og flytene for BP, OMS, etteroppgjør og vedtak.
2. **Øvrige konsumenter.** Aktiver én konsument om gangen med appens egen
   `BRUK_INTERN_BEREGNING=true`, først i dev. Prøv også vedlikehold og sletting.
   Kontroller URL, token-scope og Nais-tilganger i det deployede miljøet.
   Behandling sin bryter endrer ikke konfigurasjonen i andre apper.
3. **Dataflytting.** Planlegg og gjennomfør flytting fra `beregning` til `sakogbehandlinger`,
   med avklart skrivepunkt, eventuell skrivepause/siste synk og kontroll av data og referanser.
   Avstem historikk, regeltrær, avkorting og etteroppgjør før databasevalget endres.
   Ikke slå på lokal lagring mens andre skrivere fortsatt bruker gammel database uten en
   koordinert overgang. Eksisterende Flyway-skript skal ikke endres for å gjøre dette.
4. **Opprydding.** Når alle konsumenter og data er flyttet og rollback-behovet er avklart,
   fjern HTTP-fallbacken, midlertidige adaptere, CRUD-endpoints og migreringsbrytere.
   Avvikle den gamle REST-appen og databaseinfrastrukturen først når ingen lenger bruker dem.
   Fjern utdaterte URL-er, scopes og tilganger. Oppdater permanent domenedokumentasjon og
   arkiver eller fjern denne migreringsstatusen.

### Rollback av rutingen mens CRUD brukes

Hold `BRUK_EGEN_DATABASE_FOR_BEREGNING=false` i prod gjennom CRUD-mellomsteget.
Så lenge begge stier bruker databasen `beregning` og kode og datakontrakter er
bakoverkompatible, krever rollback av rutingen ingen dataflytting eller synkronisering.
Rollback av rutingen angrer ikke allerede lagrede endringer eller uavklarte kall.

1. Flytt UI og andre konsumenter tilbake til beregningsappen først. For UI betyr det
   `BRUK_INTERN_BEREGNING=false` i BFF-en og ny deployment. For andre konsumenter setter
   du samme verdi i appens eget manifest og deployer. URL og token-scope byttes samlet.
2. Når ingen eksterne konsumenter bruker beregningsrutene i behandling, sett
   `BRUK_INTERN_BEREGNING=false` i behandling og deploy på nytt. Da går også behandling
   sine interne beregningskall tilbake til den frittstående appen.
3. Behold CRUD-rutene aktivert i beregningsappen til ingen instanser av behandling
   lenger bruker dem, inkludert pågående kall fra gammel deployment. Først da kan
   beregningsappen eventuelt deployes med `BRUK_INTERN_BEREGNING=false`.

Før lokal database tas i bruk må både dataflytting og de lokale transaksjonsgrensene
avklares. Et databasebytte kan ikke rulles tilbake bare ved å endre en bryter dersom
databasene har fått ulike data.

## Kilder i koden

- [Beregning sine manifester](../../apps/etterlatte-beregning/.nais) og
  [CRUD-beskrivelsen](../../apps/etterlatte-beregning/README.md).
- [UI sine manifester](../../apps/etterlatte-saksbehandling-ui/.nais) og
  [BFF-ens rutingsvalg](../../apps/etterlatte-saksbehandling-ui/server/src/config/beregning.ts).
- [Behandling sine manifester](../../apps/etterlatte-behandling/.nais) og
  [aktivering og databasevalg](../../apps/etterlatte-behandling/README.md).
- [Opprinnelig tabellstruktur](../../apps/etterlatte-behandling/src/main/resources/db/migration/V354__beregning_schema.sql)
  og [schemaoppdateringen](../../apps/etterlatte-behandling/src/main/resources/db/migration/V362__oppdatere_beregning_schema.sql).

Relative kildelenker viser filene i grenen du leser. Bruk commit- og PR-lenkene i historikken
for å skille endringer i arbeidsgrenen fra det som faktisk er merget til `main`.
