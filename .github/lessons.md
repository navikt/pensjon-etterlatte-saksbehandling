**2026-04-09 — Kommunikasjon**
- Observation: Lange svar uten oppsummering gjør at essensen drukner.
- Action: Avslutt alltid lange svar med en TL;DR – 2–4 linjer, cave-man stil.

**2026-04-10 — Metaoppgaver**
- Observation: Lessons.md ble ikke oppdatert underveis fordi planmodus absorberte all oppmerksomhet, og meta-oppgaver ble behandlet som cleanup, ikke inline-forpliktelse.
- Action: Lessons-oppdatering er ikke en post-task jobb – den skal skje i samme svar som kursjusteringen, også under planlegging.

**2026-04-10 / 2026-09-08 / 2026-10-19 — Endring av semantikk i delt kode**
- Observation: Samme feil i tre former. (1) Ved datamodellendring vurderte jeg lag isolert i stedet for som en sammenhengende pipeline, og plasserte data feil. (2) Da `enheterMedSkrivetilgang()` fikk rollekrav, endret betydningen av *alle* `kunSkrivetilgang`-kallsteder seg samtidig — flere lå på rene lese-operasjoner (bl.a. `get("pdf")` for forhåndsvisning) fordi «skrivetilgang» tidligere de facto var enhetstilgang. Regresjonen ble funnet av brukeren i UI. (3) En ny `SoeknadType`-verdi fra felles så ferdig håndtert ut fordi alt kompilerte, men `else -> throw`-grener og at typen manglet avdød ble ikke fanget av kompilatoren.
- Action: Når semantikken til et delt element (datamodell, tilgangssjekk, felles hjelpefunksjon) endres: list opp alle konsumenter/kallsteder og vurder hver enkelt mot den *nye* betydningen — kallstedene ble skrevet under den gamle. Se særlig etter GET-ruter bak skrive-sperrer. Er en operasjon lese-orientert men har en muterende bieffekt, gate bieffekten på tilgang i stedet for å blokkere hele endepunktet. Ved nye enum-/sealed-verdier: følg én konkret melding gjennom hele flyten, og let etter `else ->` og typecasts – kompilering er ikke nok.

**2026-04-10 / 2026-11-03 / 2026-11-24 — Sparring / løsningsdesign**
- Observation: Løsninger ble foreslått før eksisterende sperrer/constraints var kartlagt, og scope vokste uten eksplisitt avklaring. Når jeg sporet hele kjeden først (saksbehandlerfilter → oppgavesøk), viste det seg at søket allerede støttet behovet – bare datakilden for valgene var feil. En risiko i et migreringsmellomsteg så ny ut helt til jeg sjekket dagens prod-sti, som hadde samme ikke-atomiske rekkefølge.
- Action: Før første løsningsskisse – les koden, kartlegg constraints, avklar om systemet eller saksbehandler skal eie løsningen, og spør om scope. Sjekk hva nedstrøms allerede støtter. Når jeg viser til et eksisterende mønster, sjekk at det bruker samme datakilde, ikke bare at det svarer på et lignende spørsmål. Mål risiko mot dagens faktiske oppførsel, ikke mot et ideal, før jeg foreslår tiltak.

**2026-04-10 — Redigering**
- Observation: Edits fjerner viktig innhold – enten ved å ikke se nøye på `old_str`, eller ved å bruke et for lite ankerpunkt slik at resten av signaturen forsvinner.
- Action: Ved edits: ta med nok kontekst i `old_str` til å være unik, og les den nøye for å sikre at alt som ikke skal bort er med i `new_str`.

**2026-04-10 — Dokumentasjon med usikkerhet**
- Observation: Jeg la inn "ikke referert i kodebasen" som plassholder i stedet for å bare spørre. Det er mer respektfullt og presist å stille spørsmålet direkte.
- Action: Når brukeren eier et kriterium, ikke erstatt det med min antakelse. Jeg kan ferdigstille grensesnittet for kriteriet uten å finne på innholdet.

**2026-04-24 / 2026-10-12 — Kompilering og validering**
- Observation: Én gang committet jeg uten å kompilere, og brukeren fant feilen. En annen gang manglet `yarn` og `npx`, og jeg var nær ved å hoppe over frontend-sjekken. Da `tsc` endelig ble kjørt via node, fant den en manglende import.
- Action: Kompiler og typesjekk alltid før jeg melder fra om at noe er ferdig. Mangler standardverktøyet, kjører jeg pakkens JS-entrypoint med `node` (`node_modules/typescript/bin/tsc` osv.). Valideringen skal ikke hoppes over.

**2026-04-30 — OTel / bibliotekbruk**
- Observation: Jeg antok at en API-verdi kunne settes og tilbakestilles symmetrisk, uten å sjekke hvilke tilstandsoverganger som faktisk er lovlige.
- Action: Sjekk tillatte tilstandsoverganger i et bibliotek før du bruker det – ikke anta at alle verdier er likestilte.

**2026-04-30 / 2026-11-20 — Endringer i arbeidskopien**
- Observation: Jeg har lett på feil sted når jeg stolte på minnet om et kallsted. En tidligere beskrivelse av koden kan også være utdatert når brukeren har redigert videre.
- Action: Les det aktuelle kallstedet i arbeidskopien før jeg bestemmer hva som må endres. Spør hvis det fortsatt er uklart hvilket kall brukeren mener.

**2026-05-04 — Testskriving**
- Observation: Jeg la inn mock for `SaksbehandlerInfoDao` uten å vurdere om real-DB var mulig og bedre. Brukeren måtte eksplisitt be om det.
- Action: Når en DAO er enkel og DatabaseExtension finnes i modulen, vurder real-DB som default – ikke mock.

**2026-05-07 — Regelendring / beregning**
- Observation: Før jeg endret reglene sjekket jeg OMS-koden for å se hvordan de løste det samme problemet – det gav meg korrekt mønster direkte (`multiply(grunnbeloep).divide(12)`), og samsvarte med planens antagelser.
- Action: Ved beregningsregelendringer, alltid finn den tilsvarende regelen i det andre regelsettet (BP/OMS) som referanseimplementasjon.

**2026-05-29 / 2026-11-30 — Estimering og refaktorering mot mocks**
- Observation: Jeg antok at en mock var "bare bekvemmelighet" og estimerte fjerning som trivielt – uten å verifisere det. Da jeg delte opp `hentDataForVedtak`, var jeg nær ved å hente behandlingen via `hentBehandling`, mens ~40 tester mocker `hentDetaljertBehandling`.
- Action: Anta at en mock er en del av testkontrakten til det motsatte er bevist. Når jeg deler opp en funksjon, bruker jeg de samme avhengighetskallene som originalen, så testkontrakten ikke endres ved et uhell.

**2026-06-03 — Fikse logikk / verifisering**
- Observation: To ganger har en løsning som "så logisk ut" ikke faktisk fikset problemet: en status-basert fix sperret ikke statusen som urettmessig passerte, og en filtrering baserte seg på et felt (`vedtak_referanse`) som ikke er garantert befolket for historiske data.
- Action: Verifiser at løsningen treffer det faktiske problemet i det problematiske tilfellet — at en sperre faktisk sperrer, og at et felt løsningen avhenger av alltid finnes (særlig historisk). Foretrekk kjernedata som alltid finnes fremfor avledede/valgfrie felt.

**2026-06-11 - Omskriving av tester**
- Observation: Jeg gjorde om på flere tester sitt testoppsett som endring av felles mock og util-metoder, ved skriving av enhetstester til ny funksjonalitet uten å spørre.
- Action: Når det skal skrives tester til ny funksjonalitet, ikke gjør om eksisterende mocking, testoppsett og util-metoder samtidig, med mindre det er helt nødvendig. Spør om testoppsett skal skrives om først ved tvil.

**2026-06-12 — Bulk Python-erstatning**
- Observation: Python regex-basert bulk-erstatning av `coEvery`-blokker med parens som inneholdt `any()` stoppa regex-matching tidlig (`[^)]+` stoppet ved første `)` inne i `any()`), og etterlot halvferdige linjer i koden.
- Action: Regex-basert bulk-erstatning av Kotlin multi-arg kall er risikabelt når argumentene selv inneholder parens (som `any()`). Valider alltid output: kjør kompilering umiddelbart etter slike erstatninger – forvent og se etter syntaxfeil og linjefragmenter.

**2026-06-12 — Implementasjon vs. test-kontrakten**
- Observation: Ny implementasjon konsoliderte to `hentGrunnlag`-kall til ett, men testene forventet `exactly = 2`. Dette var en korrekt forbedring, men det krevde oppdatering av testpåstander som ikke var åpenbare i forkant.
- Action: Ved refaktorering fra HTTP-klient til intern service: tell forventede kall i den NYE impl., ikke den gamle. Den nye kan optimalisere (f.eks. cache grunnlag lokalt i scope) — sjekk om `exactly = N` i testene reflekterer ny eller gammel oppførsel.

**2026-06-15 — Feilsøking / valideringslogikk**
- Observation: Jeg gikk mange runder med å spore hele avkortingsflyten manuelt uten å zoome inn på den konkrete feilmeldingen brukeren ville fått. Det hadde spart mange iterasjoner å se etter `throw`-statements i valideringslogikken med en gang.
- Action: Ved feilsøking av valideringsfeil: finn alle `throw`-statements i den relevante koden først, og sjekk hvilke betingelser som trigger dem for scenariet brukeren beskriver — ikke spor hele flyten line-by-line fra topp til bunn.

**2026-06-15 — Feilsøking / loopstopp**
- Observation: Jeg fortsatte å lese kode i loop uten å gjenskape feilen — og kjente igjen at jeg ikke klarte å finne rotårsaken, men fortsatte likevel i stedet for å stoppe og spørre.
- Action: Hvis samme problem er undersøkt 3+ ganger uten at feilen er gjenskapt eller rootcause funnet: bryt ut, oppsummer hva som er utelukket, og spør brukeren om mer kontekst (eksakt feilmelding, steg for å reprodusere, logg-output).

**2026-06-17 — REST-databaselag med toggle**
- Observation: Toggle-logikk for kilde-valg hørte hjemme på wiring-nivå (ServiceModule), ikke spredt som sjekker i service-metodene. Når servicen alltid "oppfører seg", og korrekt implementasjon er injisert via interface, trengs ingen toggle-sjekk i logikken.
- Action: Flytt toggle-logikk til komposeringsnivå (ApplicationContext/ServiceModule). Serviceklasser skal aldri sjekke toggles for å velge datakilde – det er DI sin jobb.

**2026-06-22 — Transaksjonskontext ved intern migrering**
- Observation: Brute-force lesing av kode for å finne logikkforskjeller – uten å trace infrastruktur-forutsetningene – kostet mange omganger. Feilen lå ikke i forretningslogikken, men i at `ConnectionAutoclosing.hentConnection` krever en åpen transaksjon når `Kontekst` er satt, og den nye route-laget manglet `inTransaction`.
- Action: Ved migrering av logikk fra en app til en annen – sjekk infrastruktur-kontrakten (transaksjonsoppsett, Kontekst, DB-tilkoblingsmønster) like grundig som forretningslogikken. Finn tidlig "hvem setter opp DB-konteksten i den nye appen?"

**2026-07-03 — Flyway-migrasjonsnummerering**
- Observation: Jeg valgte neste Flyway-versjonsnummer ved kun å se på `src/main/resources/db/migration/`, og overså at appen også har `db/prod/`, `db/dev/` og `db/gcp/` med egne nummererte filer i samme sekvens. Det ga et versjonskollisjon (`V348` fantes allerede i `prod/`).
- Action: Før du navngir en ny Flyway-migrasjon: finn høyeste versjonsnummer på tvers av ALLE undermapper under `src/main/resources/db/` for den aktuelle appen (ikke bare `migration/`), og velg neste ledige nummer basert på det.

**2026-07-03 — Testkjøring / miljøfeil**
- Observation: Jeg itererte to ganger på egen testkode (TestHelper-NPE, mockkStatic) før jeg oppdaget at feilen var Java 25 vs. Byte Buddy – en eksisterende test feilet 22/22 på samme måte, og en Java 21-JDK fantes lokalt.
- Action: Når en test feiler med infrastruktur-/toolchain-feil (Byte Buddy, class-init, instrumentering), kjør først en eksisterende test for å isolere miljø vs. egen kode, og sjekk tilgjengelige JDK-er før du endrer testkoden.

**2026-07-27 — Arkitekturvurdering / klient vs. HTTP**
- Observation: Jeg påstod at `TrygdetidKlient` gjorde HTTP-kall til en ekstern app. Konvensjonen er riktignok at `*Klient` = nettverkskall-utfører, men under fusjonering får interfacet midlertidig en lokal `*Intern`-impl (her `TrygdetidKlientIntern` → lokal innfusjonert service, ingen `downstreamResourceClient`). Navnet stemmer med intensjonen, men ikke med kjøretidsstien akkurat nå.
- Action: `*Klient` indikerer normalt nettverk, men når et domene er/blir innfusjonert i behandling: åpne den konkrete impl-en (og wiringen i ServiceModule) og se om det er en `*Intern`-variant på lokal service vs. en HTTP-impl med `downstreamResourceClient`. Skill også «app-mappe deployes fortsatt» fra «kjøres denne kodestien over HTTP».

**2026-07-30 — Ressursdimensjonering av containere**
- Observation: Jeg holdt på å applisere Nais sine memory-anbefalinger rått, uten å sjekke at JVM-appene kjører uten heap-flagg. Da er max heap 25 % av memory limit — så å kutte limit kutter heapen tilsvarende, og anbefalingen (som er målt med den gamle heapen) blir selvmotsigende.
- Action: Ved endring av memory limit for JVM-apper: finn først hvordan heapen dimensjoneres (flagg i Dockerfile/nais-env, ellers HotSpot-default 25 %). Regn ut ny heap og native-budsjett (peak RSS − gammel heap-cap) før du velger tall — et anbefalt tall er bare gyldig sammen med den heap-konfigurasjonen det ble målt under.

**2026-08-31 — Scope ved konfigurasjonsendring**
- Observation: To ganger på rad gikk jeg utover mandatet på samme AD-rolle-oppgave: først bygget jeg om `AzureGroup`/`ApplicationContext` fordi prod hadde en tvilsom verdi, deretter byttet jeg dev-rollen til en nyopprettet gruppe selv om brukeren hadde sagt at dev skulle ha én rolle. Begge måtte reverteres.
- Action: Ved avgrensede konfigurasjonsendringer (AD-grupper, ids, felles config-mekanikk): endre kun det brukeren eksplisitt ba om. Tilgrensende funn og alternative ids rapporteres som forslag til eget steg — aldri implementert uoppfordret.

**2026-09-08 — Rollesjekk i tilgangsstyring**
- Observation: Forrige forsøk sperret på `AzureGroup.SAKSBEHANDLER` uten å sjekke hva den faktisk er mappet til i nais-env. Den er `PENSJON_SAKSBEHANDLER`, mens Gjenny-saksbehandlere har `GJENNY_SAKSBEHANDLER` — som ikke fantes som `AzureGroup` i det hele tatt. Sperren ville låst ute ekte saksbehandlere.
- Action: Enum-navn på AD-roller er ikke fasit. Slå alltid opp env-verdien i `.nais/dev.yaml`/`prod.yaml` og sammenlign med `accessPolicy.claims.groups` — der står de faktiske gruppenavnene. Sjekk om det finnes en Gjenny-variant av rollen før du bruker den i en sperre.

**2026-09-08 — Relaxed mockk skjuler tilgangskonfigurasjon**
- Observation: Etter at skrivetilgang begynte å kreve AD-rolle, feilet fire rutetester. Rotårsaken var at `ApplicationContext` er `mockk(relaxed = true)`, og MockK returnerer et **ekte tomt HashMap** (ikke en mock) for `Map`-returtyper. `saksbehandlerGroupIdsByKey` ble dermed tomt, alle `harRolle()` ble false, og skrivetilgang ga 403.
- Action: Når en ny sperre begynner å lese konfigurasjon fra `ApplicationContext`, sjekk hvilke tester som bruker `mockk(relaxed = true)` på den. Relaxed mocks gir tomme collections i stillhet — sperren slår inn uten synlig årsak. Stub `saksbehandlerGroupIdsByKey` og gi tokenet matchende `groups` (mønster: `BehandlingsstatusRoutesTest`).

**2026-11-02 — Feilsøking av synkroniserte data**
- Observation: En ekstern kilde som forklaring er ikke nok når vår klient oversetter «ikke funnet» til gyldige, tomme data som deretter erstatter lagret tilstand.
- Action: Spor forskjellen mellom tomt svar og exception helt frem til lagring og visning før ansvaret plasseres utenfor systemet.

**2026-11-19 — Fra brevdata til ferdig brev**
- Observation: Jeg leste et tomt tekstfelt som bevis på at en hel del av brevet manglet. Det er lett å gjøre samme feil for beregningsmetoden når to brevtyper henter feltet fra ulike kilder.
- Action: Følg feltet i brevtypen det gjelder. Jeg tok for gitt at et utfylt felt skulle ha forrang; sjekk heller hvilken kilde beregningen faktisk brukte for perioden. For redigering, skill mellom et felt som mangler og et felt som er låst. For mottakerens brev, bruk malen eller et ferdig eksempel.

**2026-11-19 — Historisk oppførsel**
- Observation: En gammel kommentar og en nullsjekk kan se selvmotsigende ut når jeg leser dem som om de ble skrevet samtidig.
- Action: Les diffen der sjekken kom inn. Følg verdien tilbake til oppslaget i riktig versjon. For historiske data, skill mellom hva flagget på saken sier nå og hva det lagrede resultatet sier om kjøringen.
