# Migrering av beregning til behandling

Midlertidig migreringsstatus, ikke ferdig arkitektur. Se [beregning](beregning.md) for fagregler og [migreringshistorikken](beregning-migrering-historikk.md) for PR-er, commits og tidligere avstemminger.
Oppdater ved merge, aktivering eller rollback. Skill mellom kopiert, merget, deployet og aktivert kode.

## Obligatorisk kildeavstemming

Så lenge begge implementasjoner finnes, skal hver migreringsendring og -gjennomgang, merge og aktivering kontrollere endringer i `apps/etterlatte-beregning` mot den kopierte modulen. En statusdato beviser ikke at de er avstemt.

1. Hent oppdatert `main`. Gjennomgå kildehistorikk og berørte delte biblioteker siden siste dokumenterte avstemming. Er kildecommit ukjent, finn kopieringsgrunnlaget og sammenlign derfra; ikke anta at arbeidsgrenen er oppdatert.
2. Sjekk database/Flyway, tabeller, kolonner, indekser og spørringer, samt regler, tjenester, validering, modeller/DTO-er, JSON-kontrakter, toggles, konfigurasjon og tester.
3. Vurder endringene mot `apps/etterlatte-behandling/src/main/kotlin/modules/beregning`, migreringene og wiringen i behandling. Overfør nødvendige endringer og tester uten å gjeninnføre bevisst erstattede HTTP-avhengigheter. Bruk nye Flyway-skript.
4. Dokumenter kontrollert kildecommit, overførte endringer og begrunnede unntak. Oppgi uavklarte avvik; ikke erklær migreringen klar før de er avklart.

## Dokumentert status

Kildehistorikken ble sist kontrollert 9. desember 2026 mot `origin/main` på
[`9eeb2b500`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/9eeb2b500).
Manifestendringen i beregningsappen fra
[`471663fda`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/471663fda74b26b4bd8f44c16d690f6fb3b72c47)
er også med i denne arbeidsgrenen.
Siden forrige kontroll på `489904107` har #9115 rettet kopiering av inntektsperioder ved opphør i begge implementasjoner.
Regresjonstesten er nå også overført til behandling sin `AvkortingTest`.
Endringene i `OppgaveIntern` og `VilkaarType` kommer fra delte modellbiblioteker og krever ingen kopi.
Ingen nye database-/Flyway-endringer i beregningsappen.
Sikrere CRUD-skriving er merget i [#9083](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9083), ikke lenger en arbeidsgren.
Se [avstemmingshistorikken](beregning-migrering-historikk.md#1-desember) for kontrollert endringssett og bevisste forskjeller.
Kildehistorikken ble kontrollert på nytt 10. desember mot `origin/main` på `e7afabd52`.
[#9150](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9150) gir
migreringsrollen lesetilgang i beregning (V73) og skrivetilgang i behandling (V366).
Ingen endringer i beregningstabellene, spørringene, reglene eller CRUD-kontrakten krever overføring.
De øvrige kildeendringene gjelder manifestene og delte biblioteker. Unleash er ikke kontrollert.

I `dev-gcp` var behandling og alle fem konsumenter deployet med `BRUK_INTERN_BEREGNING=true`
før databasebyttet. Dataflyttingen i preprod er meldt ferdig. Dev-manifestene bytter til
lokal lagring og skalerer den frittstående beregningsappen til null. De to deploy-jobbene
kan gå parallelt. Hold beregningsflytene i preprod på pause under byttet, og kontroller
lokal lesing og skriving etter utrulling. Manifestene dokumenterer ikke at dette er gjort.
Prod-manifestene konfigurerer CRUD-rutene i beregning og intern beregning i behandling med `BRUK_INTERN_BEREGNING=true`.
Prod-manifestene for UI-BFF, beregning-kafka, brev-api og statistikk konfigurerer også `BRUK_INTERN_BEREGNING=true`.
Egen database beholder `false` i prod. CRUD-aktiveringen i beregning er merget i #9138 og behandling sin
aktivering i #9139. Begge må være ferdig deployet før konsumentendringen merges.
Testdata-behandler har ingen prod-deployment og beholder eksisterende dev-konfigurasjon.
Endringene får virkning ved deployment; manifestverdiene dokumenterer ikke aktivering i et kjørende miljø.
I prod er databasen `beregning` fortsatt autoritativ. Produksjonsdataene er ikke flyttet.

### Oppstartsbrytere

Alle verdier under kommer fra manifestene, ikke fra et kjørende miljø.

| App                | Miljøvariabel                      | Dev     | Prod          | Virkning ved `true`                                                           |
| ------------------ | ---------------------------------- | ------- | ------------- | ----------------------------------------------------------------------------- |
| Beregning          | `BRUK_INTERN_BEREGNING`            | `true`  | `true`        | Registrerer CRUD under `/api/beregning/intern`; ordinære ruter er uendret     |
| UI-BFF             | `BRUK_INTERN_BEREGNING`            | `true`  | `true`        | Sender `/api/beregning` til behandling med behandling-scope                   |
| Beregning-kafka    | `BRUK_INTERN_BEREGNING`            | `true`  | `true`        | Sender alle tre rivers til behandling                                         |
| Brev-api           | `BRUK_INTERN_BEREGNING`            | `true`  | `true`        | Bruker behandling for alle `BeregningKlient`-operasjoner                      |
| Statistikk         | `BRUK_INTERN_BEREGNING`            | `true`  | `true`        | Henter beregning og ferdig avkorting fra behandling                           |
| Testdata-behandler | `BRUK_INTERN_BEREGNING`            | `true`  | Ikke deployet | Bruker behandling for beregning, grunnlag og avkorting                        |
| Behandling         | `BRUK_INTERN_BEREGNING`            | `true`  | `true`        | Aktiverer modulen, rutene under `/api/beregning` og intern `BeregningKlient`  |
| Behandling         | `BRUK_EGEN_DATABASE_FOR_BEREGNING` | `true`  | `false`       | Velger lokal JDBC for alle seks repositories; `false` velger CRUD i beregning |

Dette er miljøvariabler, ikke Unleash-toggles. De leses ved oppstart og krever deployment/omstart. Samme navn i ulike apper er separate brytere.
Begge behandling-bryterne har standardverdi `false`. Prod-manifestet for behandling aktiverer intern beregning via CRUD,
ikke lokal lagring. Beregning må ha aktive CRUD-ruter før behandling deployes, og begge backend-aktiveringene
må være ferdig deployet før konsumentene.

Unleash styrer beregningsreglene separat. Konteksten bruker `NAIS_APP_NAME` og eventuell brukerident.
Ved flytting må appnavnbegrensninger og brukerbaserte strategier fortsatt gi riktig resultat; Unleash-verdiene er ikke kontrollert her.

### Mellomsteget og konsumentene

```text
behandling/modules.beregning -> BeregningCrudKlient -> beregning/intern -> databasen beregning
```

Ingen app kobler seg direkte til den andres database. Det finnes ingen automatisk synkronisering, dobbeltskriving eller fallback.
Intern adapter dekker alle 16 `BeregningKlient`-operasjoner, inkludert etteroppgjør, vedtak, brevdata, inntektsjustering, automatisk revurdering og sanksjoner.
Avhengigheter initialiseres ved behov for å unngå sirkler. Tilgangssjekker beholdes, og interne feil sendes videre uten HTTP-retry.
`VedtakOgBeregningSammenligner` får data fra `VedtakBehandlingService`, ikke fra en egen klient.

| Konsument                     | Konfigurasjon for behandling                                                                                              |
| ----------------------------- | ------------------------------------------------------------------------------------------------------------------------- |
| UI-BFF                        | `BEHANDLING_API_URL` og `BEHANDLING_API_SCOPE`                                                                            |
| Brev-api                      | `behandling.resource.url` og `behandling.client.id`; brevflyten endres ikke                                               |
| Statistikk og beregning-kafka | `BEHANDLING_URL` og `BEHANDLING_AZURE_SCOPE`; gammel backend bruker `BEREGNING_URL` og `BEREGNING_AZURE_SCOPE`            |
| Testdata-behandler (bare dev) | `behandling.azure.scope`, `behandling.client.id` og `behandling.resource.url`, sistnevnte fra `ETTERLATTE_BEHANDLING_URL` |

Beregning-kafka har fått outbound til behandling og tilsvarende inbound i begge miljøer. Øvrige konsumenter hadde tilgang fra før.
Gamle URL-er, scopes og tilganger beholdes for gammel ruting og CRUD. Ingen konsument prøver gammel backend automatisk ved feil; Kotlin-appene avviser ugyldige bryterverdier ved oppstart.
De seks rutefamiliene beholder metoder og stier, inkludert sletting av avkorting, overstyring og sanksjoner.

## Sikrere skriving via CRUD

Merget i #9083, men merge dokumenterer ikke deployment eller aktivering. Endringen beholder datakilde, URL-konfigurasjon og brytere.
Repository-endringene er gjort både i beregningsappen og den kopierte modulen.

Tjenestene forbereder beregning, validering, oppslag og returdata før skriving der avhengighetene tillater det.
Lokal status oppdateres før siste CRUD-kall i samme lokale transaksjon og rulles tilbake hvis kallet feiler.
Anvendt trygdetid for BP lagres først etter vellykket regelkjøring.

Ordinær lagring av beregningsgrunnlag holder eksisterende `vedtaksperioder` utenfor skriveobjektet, men tar dem med i returdataene.
Dermed slettes og gjenopprettes ikke periodene. Eksplisitt periodelagring, som ved kopiering, er fortsatt ikke atomisk i repository-et.

`EtteroppgjoerService` beregner avkorting og resultat i minnet. Én
`PUT /api/beregning/intern/etteroppgjoer/{forbehandlingId}` lagrer begge med samme `TransactionalSession`.
Kontrollen krever nøyaktig ett etteroppgjør, riktig år og en resultatreferanse til årsoppgjøret. Avvik avvises før gamle data slettes.
Lagringsfeil ruller tilbake begge deler. Reberegning oppdaterer avkortings- og vedtaksreferanser, så resultatet ikke peker på slettede data.
En ekstra gjenlesing etter commit er ikke nødvendig for atomisiteten.

`AvkortingRepositoryTest` sammenligner DTO-er før/etter lagring for begge regelsett med flere år, restanse, sanksjoner og faktisk inntekt.
Interne objekter er ikke identiske: gjenlesing utelater `maanederInnvilgetRegelResultat`, og JSON-tall kan få annen representasjon.
Testene kontrollerer API-data og innvilgede måneder.

### Uavklart utfall og gjenoppretting

Også dagens frittstående app lagrer beregning/avkorting før behandling oppdaterer status over HTTP:
se [`BeregningService`](../../apps/etterlatte-beregning/src/main/kotlin/beregning/BeregningService.kt) og
[`AvkortingService`](../../apps/etterlatte-beregning/src/main/kotlin/avkorting/AvkortingService.kt).
Feiler statuskallet etter commit, er data lagret med gammel behandlingsstatus.
CRUD flytter nettverksgrensen, men fjerner ikke denne risikotypen. Det sier ikke at feil oppstår like ofte.

En timeout eller et ugyldig svar kan komme etter commit i beregning selv om lokal status rulles tilbake.
`BeregningCrudKlient` logger uavklart skriving ved slike feil, HTTP 5xx og uventede vellykkede statuskoder.
Advarselen har operasjon og behandlings-ID når tilgjengelig, ellers ressurs-ID eller sti, men ikke payload eller transport-/deserialiseringsfeilmelding. Feilen sendes videre.
Lesinger omfattes ikke, heller ikke POST-lesinger.
Ved rollback logger `DatabaseContext` bare unntakstype i vanlig logg; hele årsakskjeden går til sikker logg fordi den kan inneholde svarverdier.

Ved uavklart beregnings- eller avkortingslagring gjentar saksbehandler samme steg på samme behandling før arbeidet fortsetter.
Lagringen erstatter tidligere rader; et vellykket forsøk oppdaterer også lokal status.
`BeregningCrudRecoveryTest` dekker commit med tapt svar, lokal rollback og nytt forsøk uten dupliserte perioder.

Dette er ikke en generell retry-regel for revurderingsopprettelse, sanksjoner, Kafka eller andre flertrinnsflyter.
Avklar fullførte delsteg før gjentakelse. Ved vedvarende feil eller mulig inkonsistens må saken avklares før vedtak.
Ikke slett data eller endre status manuelt for å komme videre.

Gammel status garanterer ikke sperre, særlig hvis behandlingen allerede var avkortet.
Endringen innfører ingen kontroll av samsvar mellom grunnlag, beregning og avkorting før vedtak, ingen kompensasjon og ingen vedvarende migreringssperre. Slik kontroll er et separat tiltak.

Integrasjonstestene viser dette også når avkortingen starter fra `AVKORTET`:
statusen blir stående selv om inntektsendringen feiler, og dataene kan være committet
før et CRUD-svar går tapt. Statusen alene avklarer ikke skriveutfallet.

Ved feil under kopiering av sanksjoner kan grunnlag og vedtaksperioder allerede være
kopiert. Et nytt forsøk på hele kopieringen avvises fordi målgrunnlaget finnes.
Erstatning av vedtaksperioder kan slette gamle perioder før innsettingen feiler.
Deaktivering av overstyring kan lagre flagget før sletting av overstyrt grunnlag feiler.
Avklar slike delvise utfall før arbeidet fortsetter. Anvendt trygdetid lagres som
historikk, så et nytt beregningsforsøk legger til rader i stedet for å erstatte dem.

### Flyter uten felles rollback

| Flyt                                                                            | Gjenstående transaksjonsgrense                                                                                                                                                         |
| ------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Lokal status og CRUD                                                            | Ingen distribuert rollback ved timeout etter fjerncommit. Også lokal JDBC har egen repository-transaksjon utenfor behandling sin `DatabaseContext`                                     |
| `lagreOgBeregnFaktiskInntekt`                                                   | Utlandsoppslag og relatert revurderingsstatus kommer før beregning. Resultatavhengig forbehandlingslagring og hendelser kommer etter og inngår ikke i beregningsdatabasens transaksjon |
| Årlig og mottatt inntektsjustering                                              | Oppretter avkorting, beregner nye grunnlag og gjenleser avkorting. Hver lagring er atomisk, ikke hele flyten                                                                           |
| Etteroppgjørsrevurdering                                                        | Behandlingen committes før kopiering og beregning; senere feil kan etterlate delvis opprettet revurdering                                                                              |
| Anvendt trygdetid, grunnlags-/sanksjonskopiering og deaktivering av overstyring | Flere CRUD-kall uten felles rollback                                                                                                                                                   |

Full atomisitet krever én transaksjon for hele flyten, ikke bare flytting av et metodekall.
Avbrutte flertrinnsflyter må avklares før gjenopptakelse.
Beregning må deployes med det samlede etteroppgjørsendepunktet før behandling bruker det.

## Integrasjonstester for databasevalget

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

## Gjenstående steg

1. Aktiver først i dev og prøv begge datakilder med relevante testdata. Ved CRUD må beregning sine CRUD-ruter være aktive før behandling. Aktiver behandling før konsumentene. Kontroller deployet versjon, tilgang, Unleash-kontekst og flytene for BP, OMS, etteroppgjør og vedtak.
2. Flytt én konsument om gangen med appens egen `BRUK_INTERN_BEREGNING=true`, først i dev. Prøv også vedlikehold og sletting. Kontroller URL, scope og Nais-tilganger; behandling-bryteren endrer ikke andre apper.
3. Planlegg dataflytting fra `beregning` til `sakogbehandlinger`: skrivepunkt, eventuell skrivepause/siste synk og kontroll av data/referanser. Avstem historikk, regeltrær, avkorting og etteroppgjør. Ikke aktiver lokal lagring mens andre skrivere bruker gammel database uten koordinert overgang. Ikke endre kjørte Flyway-skript.
4. Når alle konsumenter/data er flyttet og rollback-behovet er avklart, fjern gammel HTTP-sti, midlertidige adaptere, CRUD-endpoints og brytere. Avvikle gammel REST-app/database først når ingen bruker dem. Fjern utdaterte URL-er, scopes og tilganger, oppdater permanent domenedokumentasjon og arkiver eller fjern migreringsstatusen.

### Rollback mens CRUD brukes

Hold `BRUK_EGEN_DATABASE_FOR_BEREGNING=false` i prod gjennom mellomsteget.
Når begge stier bruker `beregning` og kode/datakontrakter er bakoverkompatible, krever ruting-rollback ingen dataflytting.
Den angrer ikke lagrede endringer eller uavklarte kall.

1. Flytt først UI og andre konsumenter tilbake med `BRUK_INTERN_BEREGNING=false` i hver app og ny deployment. URL og scope byttes samlet.
2. Når ingen eksterne konsumenter bruker behandling sine beregningsruter, sett behandling sin bryter til `false` og deploy. Interne beregningskall går da også tilbake til beregningsappen.
3. Behold CRUD aktivert til ingen behandling-instanser eller pågående kall fra gammel deployment bruker det. Først da kan beregning deployes med sin bryter `false`.

Før lokal database tas i bruk må både dataflytting og lokale transaksjonsgrenser avklares.
Hvis databasene har ulike data, kan byttet ikke rulles tilbake bare med en bryter.

## Kilder

- Beregning: [manifester](../../apps/etterlatte-beregning/.nais) og [CRUD-kontrakt](../../apps/etterlatte-beregning/README.md).
- UI: [manifester](../../apps/etterlatte-saksbehandling-ui/.nais) og [BFF-ruting](../../apps/etterlatte-saksbehandling-ui/server/src/config/beregning.ts).
- Behandling: [manifester](../../apps/etterlatte-behandling/.nais) og [aktivering/databasevalg](../../apps/etterlatte-behandling/README.md).
- Schema: [V354](../../apps/etterlatte-behandling/src/main/resources/db/migration/V354__beregning_schema.sql) og [V362](../../apps/etterlatte-behandling/src/main/resources/db/migration/V362__oppdatere_beregning_schema.sql).

Relative kildelenker viser arbeidsgrenen. Bruk [historikkens](beregning-migrering-historikk.md) commit- og PR-lenker for å skille den fra merget kode.
