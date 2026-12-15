# Beregning-migrering: historikk

Historiske steg og kildeavstemminger. Se [migreringsstatusen før opprydding](https://github.com/navikt/pensjon-etterlatte-saksbehandling/blob/24c974777/.github/domenekontekst/beregning-migrering.md) for brytere, risiko, aktivering og rollback.
Merge er ikke bevis på deployment, aktivering eller dataflytting. PostgreSQL-oppgraderinger flytter heller ikke data mellom `beregning` og `sakogbehandlinger`.

## Mergede steg

| Dato (2026)  | PR og commit                                                                                                                                                                | Endring og avgrensning                                                                                                                                                                                                                                                         |
| ------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 11. august   | [#8824](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8824), [`859072b0f`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/859072b0f) | `V354__beregning_schema.sql` kopierer tabeller/indekser til behandling. Endrer struktur, ikke data, runtime eller autoritativ lagring                                                                                                                                          |
| 21. oktober  | [#8973](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8973), [`98da15e06`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/98da15e06) | Brukerident i Unleash-kontekst i beregning og flere apper, som behandling allerede hadde. Muliggjør regelutprøving per bruker, flytter ikke kall/data                                                                                                                          |
| 11. november | [#9041](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9041), [`a82e4b26a`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/a82e4b26a) | Repositories/datamodeller kopieres til `no.nav.etterlatte.modules.beregning` med domenepakker og speilet teststruktur. V362 legger til blant annet vedtaksreferanse, innvilgede måneder og `vedtaksperioder`. Eksisterende kall beholdes                                       |
| 12. november | [#9042](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9042), [`df0355435`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/df0355435) | Kopierer tjenester, regler, validering, mappere, HTTP-klienter, tester og seks rutefamilier med uendrede metoder/stier. Ikke koblet inn i runtime                                                                                                                              |
| 12. november | [#9043](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9043), [`6eb468916`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/6eb468916) | 27 interne repository-endpoints under `/api/beregning/intern`, bare for behandling-systemtoken. Ingen regelkjøring. Jackson-tilpasninger bevarer JSON. CRUD på i dev, av i prod via `BRUK_INTERN_BEREGNING`; eksisterende kallere beholdes                                     |
| 17. november | [#9046](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9046), [`8c919ac6e`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/8c919ac6e) | `hentBeregningApiConfig` velger backend/scope i BFF uten endret frontend-kontrakt. Bryter `false` i begge miljøer; ingen ruter registreres i behandling                                                                                                                        |
| 17. november | [#9047](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9047), [`cccaadf6b`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/cccaadf6b) | Kopiert modul bruker lokale tjenester for behandling, grunnlag, trygdetid, vedtak og vilkår. Tilpasser transaksjoner, tilgang og statusfeil; sjekker samme sak i etteroppgjør. Aktiverer ikke modulen og erstatter ikke eksisterende `behandling.klienter.BeregningKlientImpl` |
| 23. november | [#9069](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9069), [`fa81b829e`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/fa81b829e) | Repository-grensesnitt, CRUD-klient og modulwiring bak to deaktiverte brytere. Standard datakilde er CRUD, ikke lokal JDBC                                                                                                                                                     |
| 23. november | [#9070](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9070), [`7fe221cbc`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/7fe221cbc) | `BeregningKlientIntern` dekker alle 16 operasjoner, valgt av `KlientModule` ved aktivering. HTTP-implementasjonen beholdes ellers. Uendrede manifestverdier                                                                                                                    |
| 30. november | [#9077](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9077), [`836821728`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/836821728) | Forbereder separate konsumentbrytere i beregning-kafka, brev-api, statistikk og testdata-behandler, alle `false`. UI/behandling beholder tidligere brytere                                                                                                                     |
| 30. november | [#9083](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9083), [`f541fc298`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/f541fc298) | Merger sikrere CRUD-skriving og V364-indekser. Tidligere omtalt som arbeidsgren; flytter ikke produksjonsdata og aktiverer ikke migreringen                                                                                                                                    |

### Delsteg i #9069

| Commit                                                                                      | Endring                                                                                     |
| ------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| [`ce92dab44`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/ce92dab44) | Grensesnitt for alle seks repositories                                                      |
| [`6cde828eb`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/6cde828eb) | `BeregningCrudKlient` med systemtoken og bevart JSON-kontrakt                               |
| [`41a806325`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/41a806325) | `BeregningRepositoryModule` med ett datakildevalg for alle seks repositories, standard CRUD |
| [`e1c28aed0`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/e1c28aed0) | `BeregningModule` kobler tjenester/ruter med tilgang og transaksjoner bak deaktivert bryter |

## Dokumenterte kildeavstemminger

### 23. november

Fra `e9408d1ca` til `fa81b829e` ble beregningsappen og berørte delte biblioteker kontrollert.
Overført til kopiert modul:

- Månedsinntekt lik null når ingen måneder er innvilget, regelversjon `1.4` og test.
- Beregningsmetode fra overstyrte perioder i brevdata, uten å gjeninnføre HTTP-klienter.

`FORLENGET_OMS` kommer fra delt modellbibliotek og trenger ingen kopi. Ingen database-/Flyway-endringer i beregningsappen siden denne avstemmingen.
Ny kontroll mot `7fe221cbc` bekreftet at kildeendringene `cae0ab2e4`, `dd0d6c693` og `bfb73088c` siden `e9408d1ca` var dekket.
Ingen nye relevante kildeendringer mellom `fa81b829e` og `7fe221cbc`.

### 24. november

Kontroll mot `668d269a0`: ingen nye endringer siden `7fe221cbc` i beregningsappen eller berørte delte beregnings-/databasebiblioteker som måtte overføres.

### 30. november

Kontroll fra `668d269a0` mot `origin/main` på `d5253ab84`:
alle 15 indekser fra beregning sine V71/V72
([#9084](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9084),
[#9086](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9086))
kopiert til behandling i `V364__indekser_avkorting.sql`, uten `CONCURRENTLY`.
Eksisterende migreringer beholdes. Ingen dataflytting eller aktivering av lokal lagring.
Oppstartsinnstillinger og delt Flyway-oppsett i [#9087](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9087) krevde ingen modulendring.

Fra `d5253ab84` til `836821728` var beregningsappen uendret.
Delt `EnvKey` fikk `BEREGNING_URL` for konsumentvalget. Kopiert modul fikk en tidligere utelatt diagnostikkendring som oppgir år ved perioder utenfor årsoppgjøret, uten endret validering/regler.
Endringene fulgte med fra `main` og trengte ingen ekstra kopi.

Søket ved #9077 fant ingen flere direkte konsumenter i sporet kode/konfigurasjon, inkludert UI-ens lokale Azure-app.
Bruk av modellbiblioteker i blant annet api og behandling-kafka betyr ikke HTTP-konsum av beregningsappen.

### 1. desember

Historikken fra `836821728` til oppdatert `origin/main` på
[`a7f7cf066`](https://github.com/navikt/pensjon-etterlatte-saksbehandling/commit/a7f7cf066) ble kontrollert under dokumentoppryddingen.
Eneste nye kildeendring i beregningsappen og delte biblioteker var #9083, allerede overført som del av samme merge.
Repository-logikken er lik i begge moduler, med bevisste forskjeller i pakker og grensesnitt.
Den nye CRUD-ruten/requesten hører til beregningsappen; behandling har klientkontrakten.
Ingen kode ble overført under dokumentoppryddingen, og ingen uavklarte avvik ble funnet i endringssettet.
