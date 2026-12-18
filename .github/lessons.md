# Lærdommer

Refleksjoner om egen tenkning, samlet etter tema. Prosjektfakta hører hjemme i [domenekonteksten](domenekontekst/README.md).
Datoene viser erfaringene som er samlet i hvert punkt, ikke når koden sist ble kontrollert.

**2026-04-09 / 2026-04-10 / 2026-12-01 — Kommunikasjon og kunnskapsvedlikehold**

- Observation: Lange svar og kronologiske notater skjulte poenget. Under planlegging skjøv jeg også lærdommer til oppryddingen etterpå.
- Action: Gi konklusjonen først. Skriv lærdommen samtidig med kursjusteringen, og flett den inn i et eksisterende tema når årsaken er den samme. Behold faginnhold og kilder i oppslagsdokumentene fremfor å gjenta dem i inngangsfilene.

**2026-04-10 / 2026-10-19 — Delt semantikk**

- Observation: Jeg vurderte lag isolert og stolte på kompilering. Rollekrav i `enheterMedSkrivetilgang()` påvirket også leseruter med `kunSkrivetilgang`, blant annet `get("pdf")`. En ny søknadstype traff `else -> throw` og manglet avdød.
- Action: List alle konsumenter når en modell, tilgangssjekk eller hjelpefunksjon endrer betydning. Følg en konkret melding gjennom hele kjeden, inkludert `else` og typecasts. For leseruter med muterende bieffekter, sperr bieffekten fremfor hele lesingen.

**2026-04-10 / 2026-08-31 / 2026-11-03 / 2026-11-24 — Løsning og omfang**

- Observation: Jeg foreslo løsninger før jeg hadde undersøkt eksisterende støtte og utvidet avgrensede konfigurasjonsoppgaver. Et lignende mønster brukte feil datakilde, og en antatt ny migreringsrisiko fantes allerede i prod.
- Action: Kartlegg begrensninger, datakilde og nedstrøms støtte før løsningsskissen. Avklar hva systemet og saksbehandler skal eie. Sammenlign risiko med faktisk prod-sti, og hold tilgrensende forbedringer utenfor endringen.

**2026-04-10 / 2026-04-30 / 2026-11-20 — Kilder og usikkerhet**

- Observation: Jeg fylte hull med antakelser og stolte på gamle beskrivelser av kallsteder.
- Action: Les aktuell arbeidskopi før konklusjonen. Når brukeren eier et uavklart kriterium, spør fremfor å dikte innhold; grensesnittet kan ferdigstilles uten en oppfunnet verdi.

**2026-04-10 / 2026-06-12 — Redigering**

- Observation: For små ankre fjernet deler av signaturer. Regex-erstatning stoppet ved parenteser i `any()` og etterlot halve Kotlin-kall.
- Action: Bruk entydig kontekst og kontroller hva som faktisk forsvinner. Ikke bruk enkel regex til nestede kall. Les diffen og kompiler etter strukturelle masseendringer.

**2026-05-29 / 2026-11-30 — Estimering og refaktorering mot mocks**

- Observation: Jeg antok at en mock var "bare bekvemmelighet" og estimerte fjerning som trivielt – uten å verifisere det. Da jeg delte opp `hentDataForVedtak`, var jeg nær ved å hente behandlingen via `hentBehandling`, mens ~40 tester mocker `hentDetaljertBehandling`.
- Action: Anta at en mock er en del av testkontrakten til det motsatte er bevist. Når jeg deler opp en funksjon, bruker jeg de samme avhengighetskallene som originalen, så testkontrakten ikke endres ved et uhell.

**2026-04-24 / 2026-07-03 / 2026-10-12 — Validering og miljø**

- Observation: Jeg meldte arbeid ferdig uten kompilering og endret testkode før jeg oppdaget en JDK/Byte Buddy-feil. Manglende Yarn/npx var nær ved å bli en unnskyldning for å hoppe over typesjekk.
- Action: Kompiler og typesjekk kodeendringer før ferdigmelding. Mangler CLI-en, bruk installert JS-entrypoint, som `node node_modules/typescript/bin/tsc`. Ved instrumenterings- eller class-init-feil, prøv en eksisterende test og sjekk JDK-krav før testkoden endres.

**2026-04-30 / 2026-06-03 / 2026-12-01 — Bekreft premisset**

- Observation: Jeg antok symmetriske tilstandsoverganger i et bibliotek, at historiske felt var utfylt og at en feilinjeksjon traff riktig CLI-argument.
- Action: Sjekk tillatte overganger og datatilgang. Bekreft at testen faktisk utløser feilen og at sperren blokkerer riktig situasjon. Foretrekk kjernedata som alltid finnes fremfor valgfrie, avledede felt.

**2026-05-04 / 2026-05-29 / 2026-06-11 / 2026-06-12 — Testkontrakter**

- Observation: Jeg valgte mock uten å vurdere ekte database, estimerte mock-fjerning uten å sjekke kontrakten og skrev om felles testoppsett unødvendig. Kallantall fra gammel implementasjon overlevde også en korrekt konsolidering.
- Action: Vurder ekte DB når DAO-en er enkel og `DatabaseExtension` finnes. Undersøk mockens rolle før estimat. Behold eksisterende testoppsett med mindre endringen krever annet; avklar ved tvil. Vurder `exactly = N` mot ny oppførsel, ikke gammel kallstruktur.

**2026-05-07 — Beregningsregler**

- Observation: Tilsvarende BP-/OMS-regel ga riktig mønster direkte, mens min egen antakelse alene ikke var tilstrekkelig.
- Action: Finn parallellen i det andre regelsettet før en regel endres, for eksempel månedsberegning med `multiply(grunnbeloep).divide(12)`.

**2026-06-15 — Feilsøking uten loop**

- Observation: Jeg leste avkortingsflyten om igjen uten å gjenskape feilen eller begynne med valideringsfeilen brukeren ville fått.
- Action: Finn relevante `throw` og betingelsene deres først. Etter tre undersøkelser uten reproduksjon eller rotårsak, stopp, oppsummer det som er utelukket og be om eksakt feil, steg eller logger.

**2026-06-17 / 2026-06-22 / 2026-07-27 — Wiring og intern migrering**

- Observation: Jeg lette etter logikkfeil mens transaksjonskonteksten manglet, og tolket `*Klient` som HTTP selv om en intern implementasjon var injisert.
- Action: Les konkret implementasjon og `ApplicationContext`/`ServiceModule`, som `TrygdetidKlientIntern` fremfor bare `TrygdetidKlient`. Legg datakildevalget i wiringen, ikke i tjenestemetodene. Sjekk hvem som oppretter `Kontekst` og `inTransaction`; `ConnectionAutoclosing` krever åpen transaksjon når kontekst er satt. En deployet app-mappe beviser ikke at et kall går over HTTP.

**2026-07-03 — Flyway-nummerering**

- Observation: Jeg lette bare i `db/migration/` og overså samme versjonssekvens i `prod/`, `dev/` og `gcp/`.
- Action: Finn høyeste versjon under hele appens `src/main/resources/db/` før et nytt migrasjonsnummer velges.

**2026-07-30 — JVM-minne**

- Observation: Jeg behandlet en minneanbefaling som uavhengig av heap-konfigurasjonen den var målt med. Lavere container-limit kunne dermed også kutte heapen.
- Action: Sjekk heap-flagg i Dockerfile og Nais-miljø før dimensjonering; uten overstyring var HotSpot-defaulten 25 % av limit. Beregn ny heap og native-budsjett (peak RSS minus gammel heap-cap) før limit endres.

**2026-09-08 — Tilgangskonfigurasjon i kode og tester**

- Observation: `AzureGroup.SAKSBEHANDLER` skjulte en mapping til `PENSJON_SAKSBEHANDLER` i stedet for `GJENNY_SAKSBEHANDLER`. `mockk(relaxed = true)` returnerte dessuten et ekte tomt map, slik at alle rolletester ble false.
- Action: Sjekk faktiske gruppeverdier i dev-/prod-manifestene og `accessPolicy.claims.groups`. Ved ny sperre må relaxed kontekst-mocks stubbe `saksbehandlerGroupIdsByKey`, og tokenet få matchende `groups`; se `BehandlingsstatusRoutesTest`.

**2026-11-02 / 2026-11-19 — Tomme data, historikk og brev**

- Observation: Jeg leste tomme data som bevis på feil i ekstern kilde eller manglende brevdel. Jeg antok også at et utfylt felt skulle ha forrang, og leste kommentarer og nullsjekker som samtidige.
- Action: Spor tomt svar og exception separat frem til lagring og visning. Følg feltet i riktig brevtype og perioden beregningen gjelder; skill mellom manglende og låst felt, og sjekk mal eller ferdig brev. Bruk innføringsdiffen for historisk oppførsel, og skill dagens saksflagg fra det lagrede kjøringsresultatet.

**2026-12-10 — Autorisasjon som hopper over**

- Observation: En autorisasjonsplugin som «hopper over» når tokenet kommer fra en annen utsteder enn
  den konfigurerte, blir en åpen dør når alle utstederne deler samme authenticate-blokk. Kommentaren
  «authorization should be handled elsewhere» pekte på et sted som ikke fantes.
- Action: Les authenticate-oppsettet i felles ktor-bibliotek før en rutes autorisasjon vurderes. En
  rute som ikke kjenner utstederen skal avvise, ikke delegere. Skriv tester som sender token fra
  hver konfigurert utsteder mot hver rutegruppe.
