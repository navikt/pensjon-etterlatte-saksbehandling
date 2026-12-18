# Etteroppgjør (OMS)

Årlig kontroll av om bruker fikk riktig omstillingsstønad i foregående inntektsår, ikke BP.
Prosessen har to steg: forbehandling med brev, deretter revurdering med vedtak.
Se [saksgangen](saksgangen.md#flyt-4--etteroppgjør-kun-oms) for plasseringen i saksløpet og [beregning](beregning.md) for beregningsmodellene.

## Begreper og inntektskilder

| Begrep                       | Betydning                                                                                                                      |
| ---------------------------- | ------------------------------------------------------------------------------------------------------------------------------ |
| `inntektsaar`                | Året som gjøres opp, f.eks. 2024. Behandles påfølgende år                                                                      |
| `Etteroppgjoer`              | Statussporing per sak og inntektsår, ikke beregningsmodellens variant av `Aarsoppgjoer`                                        |
| `EtteroppgjoerForbehandling` | Arbeidsobjektet for behandling og lagring av etteroppgjørsdata                                                                 |
| PGI fra Sigrun               | Aggregerte årsbeløp per inntektstype etter skatteloven, juridisk grunnlag for beregningen                                      |
| A-inntekt fra A-ordningen    | Enkeltutbetalinger med dato, arbeidsgiver og metadata. Bredere enn PGI, også ikke-pensjonsgivende poster. Kun referansevisning |

Begge inntektskildene er referanser, ikke fasit. Saksbehandler fastsetter faktisk inntekt.
PGI er det juridisk korrekte inntektsgrunnlaget; A-inntekt brukes ikke i beregningen, og kildene er ikke direkte sammenlignbare.

Tekniske Sigrun-feil stopper opprettelse av forbehandling.
PGI-404 godtas bare for `BOSATT_UTLAND` når PGI ikke er hentet tidligere. Da kan forbehandlingen kopieres til revurdering uten PGI-rad; ingen anslått verdi settes inn.

## Trigger og forbehandling

Skatteoppgjørhendelser fra Skatteetaten hentes via feature-togglet, cursor-basert Sigrun-polling (`LesSkatteoppgjoerHendelserJobService`).
Gjenny registrerer hendelsen på etteroppgjøret per sak og inntektsår, uavhengig av om PGI er hentet. Forbehandlingen viser derfor om skatteoppgjøret er bekreftet også når PGI mangler. Feltet `mottattSkatteoppgjoer` på forbehandlingen brukes fortsatt i PGI- og brevflyten.
En desemberjobb setter `MANGLER_SKATTEOPPGJOER` og oppretter en oppgave for saker som fortsatt venter. En sen hendelse setter status til `MOTTATT_SKATTEOPPGJOER` og bruker den vanlige oppgaveflyten, som ikke oppretter en ny oppgave hvis saken allerede har en åpen oppgave for å opprette forbehandling.

1. Forbehandlingen henter PGI og A-inntekt.
2. Saksbehandler fastsetter inntekt via `EtteroppgjoerForbehandlingService.lagreOgBeregnFaktiskInntekt`, som kaller `beregningKlient.beregnAvkortingFaktiskInntekt`.
3. Beregningen returnerer `BeregnetEtteroppgjoerResultat`, som lagres på forbehandlingen.
4. Bruker får informasjonsbrev uten avvik, ellers forhåndsvarsel med avvik og faktisk inntekt. Ferdigstilling setter `VENTER_PAA_SVAR`.

Forbehandlingen viser forventet vedtaksutfall til saksbehandler og bruker, men er ikke selv et vedtak.
Svarfristen i prod er én måned (`EN_MND`): tre lovfestede uker og postgang. Test bruker `ETT_MINUTT`/`FEM_MINUTT`.
Avbrutt forbehandling setter etteroppgjøret tilbake til `MOTTATT_SKATTEOPPGJOER` og kan ikke gjenopptas; ny må opprettes.

## Revurdering og tilbakemelding

`EtteroppgjoerRevurderingService.opprettEtteroppgjoerRevurdering` kopierer ferdigstilt forbehandling med `kopierOgLagreNyForbehandling`.
Revurderingens `relatertBehandlingId` peker på kopien. `kopierFaktiskInntekt` kopierer inntekten og utløser beregning.
Kopien (`kopiertFra != null`) er datakontainer uten egen oppgave og ferdigstilles automatisk ved iverksetting.

Saksbehandler korrigerer inntekt etter brukers svar via `lagreOgBeregnFaktiskInntekt` på den tilknyttede forbehandlingen, ikke direkte på revurderingen.
Ved `endringErTilUgunstForBruker = JA` avsluttes revurderingen, og en ny forbehandling opprettes fra bunnen. Nytt forhåndsvarsel med oppdaterte tall er et lovkrav.

Vedtaket fastsetter etterbetaling, tilbakekreving eller ingen endring og følger vanlig flyt: fatte, attestere, iverksette.
`EtteroppgjoerGrense` bestemmer utfallet, ikke om revurdering opprettes.

## Dødsfall

| Tidspunkt          | Håndtering                                                                                                                     |
| ------------------ | ------------------------------------------------------------------------------------------------------------------------------ |
| I inntektsåret     | Ingen etteroppgjør; ferdigstilles uten brev                                                                                    |
| Etter inntektsåret | Normalt oppgjør, men tilbakekreving overstyres til `INGEN_ENDRING` etter Navs policy om dødsbo. Etterbetaling går til dødsboet |

## Innganger i koden

| Klasse i `etterlatte-behandling`    | Ansvar                                             |
| ----------------------------------- | -------------------------------------------------- |
| `EtteroppgjoerService`              | Opprettelse, oppdatering og statusoverganger       |
| `EtteroppgjoerForbehandlingService` | Opprette, beregne og ferdigstille forbehandling    |
| `EtteroppgjoerRevurderingService`   | Opprette revurdering fra ferdigstilt forbehandling |
| `PensjonsgivendeInntektService`     | PGI fra Sigrun                                     |
| `InntektskomponentService`          | A-inntekt fra Inntektskomponenten                  |

`EtteroppgjoerService` i beregningsdomenet beregner avvik mellom faktisk og utbetalt stønad via `beregnAvkortingForbehandling`.
Beregningen og lagringen skjer i `etterlatte-behandling`.
