# Saksgangen i Gjenny

Gjenny behandler barnepensjon (BP) og omstillingsstønad (OMS).
BP beregnes uten inntektsjustering. OMS har i tillegg avkorting, aktivitetsplikt, etteroppgjør og samordning mot Pesys.

## Grunnbegreper

**Sak** identifiserer én ytelse for én person. En person kan ha én BP-sak og én OMS-sak, aldri to av samme type.

**Behandling** er alltid knyttet til en sak og representerer én endring av ytelsen. All historikk, vedtak og utbetalingsendringer skjer via behandlinger. Behandlingstyper: `FØRSTEGANGSBEHANDLING` og `REVURDERING` (inkl. opphør).

**Vedtak** er behandlingens juridiske resultat: innvilgelse, avslag, opphør eller endring.
**Iverksetting** utfører vedtaket gjennom utbetaling, brev og varsling av eksterne systemer.
**Omregning** er automatisk revurdering, som G-regulering, årlig inntektsjustering eller aldersovergang.

**Grunnlag** er samlingen av opplysninger knyttet til en sak – persondata fra PDL, søknad og andre kilder. Lagres i `etterlatte-behandling` og versjoneres per sak; behandlingen tracker hvilken grunnlagsversjon den jobber mot. Saksbehandler kan oppdatere grunnlaget ved å hente på nytt fra PDL eller endre persongalleriet (`PERSONGALLERI_V1`). Grunnlag var tidligere en egen app; det er grunnen til at andre apper bruker `GrunnlagKlient` (ikke `BehandlingKlient`) for å hente grunnlag – begge peker nå mot `etterlatte-behandling`.

**Vilkårsvurdering** er en vurdering av om de lovpålagte vilkårene for å motta ytelsen er oppfylt. Den er alltid knyttet til én konkret behandling og kopieres fra forrige behandling ved revurdering. Vilkårene er ytelsestype-spesifikke (ulike sett for BP og OMS). Vilkårsvurdering var tidligere en egen tjeneste, men er slått sammen med `etterlatte-behandling`.

Vilkårene er hjemlet i **folketrygdloven kapittel 17** (OMS) og **kapittel 18** (BP). Detaljerte lovreferanser per vilkår finnes i `OmstillingstoenadVilkaar.kt` og `BarnepensjonVilkaar2024.kt`. Virkningstidspunkt reguleres av §§ 22-12 og 22-13.

Tilbakekrevings- og klagebehandlinger er egne konstrukter, men knyttet til samme sak.

## Statussekvens for en behandling

```
OPPRETTET
  → VILKAARSVURDERT          (vilkårsvurdering gjennomført)
  → TRYGDETID_OPPDATERT      (trygdetid fastsatt)
  → BEREGNET                 (ytelse beregnet)
  → AVKORTET                 (kun OMS – inntektsavkorting anvendt)
  → FATTET_VEDTAK            (saksbehandler sender til attestering)
  → ATTESTERT                (en annen saksbehandler godkjenner)
  → [TIL_SAMORDNING          (OMS – avventer samordning mot TP)]
  → [SAMORDNET               (samordning ferdig)]
  → IVERKSATT                (utbetaling og brev trigges)
```

Sidespor:

- `RETURNERT` – attestant sender tilbake til saksbehandler
- `AVSLAG` – attestert, men vedtakstype er avslag
- `ATTESTERT_INGEN_ENDRING` – revurdering der beregnet beløp ikke endret seg
- `AVBRUTT` – behandlingen kanselleres

## Flyt 1 – Ny søknad (førstegangsbehandling)

**Trigger:** Søknad innsendt digitalt → hendelse på Rapids → `etterlatte-behandling-kafka` oppretter sak og behandling.

1. Saksbehandler åpner behandlingen i Gjenny, gjennomgår vilkårsvurdering
2. Trygdetid fastsettes i `etterlatte-behandling` (evt. importert fra Pesys)
3. Ytelsen beregnes i `etterlatte-behandling`; OMS avkortes mot oppgitt inntekt
4. Saksbehandler fatter vedtak → REST-kall mot `etterlatte-behandling`
5. Attestant godkjenner → behandling settes `ATTESTERT`
6. OMS-saker med samordning: `TIL_SAMORDNING` → Pesys svarer → `SAMORDNET`
7. `IVERKSATT`: behandling publiserer hendelse på den interne Rapids-en
   - `etterlatte-utbetaling` lytter på `ATTESTERT`-hendelsen og oppretter utbetalingsoppdrag → Oppdrag via IBM MQ
   - `etterlatte-brev-kafka` lytter på Rapids-en og kaller `etterlatte-brev-api` for å generere og distribuere vedtaksbrev
   - Vedtakshendelser publiseres også til `etterlatte.vedtakshendelser`-topicet for eksterne konsumenter

## Flyt 2 – Revurdering (manuell)

**Trigger:** Saksbehandler oppretter revurdering i Gjenny, eller en grunnlagsendringshendelse oppretter en oppgave som leder til revurdering.

Statussekvensen er den samme som for førstegangsbehandling.

Vanlige revurderingsårsaker per ytelsestype:

| Årsak                      | BP  | OMS |
| -------------------------- | :-: | :-: |
| `NY_SOEKNAD`               |  ✓  |  ✓  |
| `INNTEKTSENDRING`          |     |  ✓  |
| `AARLIG_INNTEKTSJUSTERING` |     |  ✓  |
| `INSTITUSJONSOPPHOLD`      |  ✓  |  ✓  |
| `YRKESSKADE`               |  ✓  |  ✓  |
| `SOESKENJUSTERING`         |  ✓  |     |
| `FORELDRELOES`             |  ✓  |     |
| `SIVILSTAND` (opphør)      |     |  ✓  |
| `ALDERSOVERGANG` (opphør)  |  ✓  |  ✓  |
| `DOEDSFALL` (opphør)       |  ✓  |  ✓  |
| `ETTEROPPGJOER`            |     |  ✓  |

Revurderinger med `skalSendeBrev = false` (f.eks. `REGULERING`, `ALDERSOVERGANG`) genererer ikke brev automatisk.

## Flyt 3 – Automatisk omregning (G-regulering / inntektsjustering)

**Trigger:** `etterlatte-tidshendelser` publiserer en tidsbasert hendelse på Rapids-en.

- **G-regulering** (slutten av mai): Alle løpende saker får en automatisk revurdering med ny G-sats. Kjøres som masseoperasjon.
- **Årlig inntektsjustering** (november, kun OMS): Viderfører brukers inntektsopplysninger til neste år.

Hendelsen konsumeres av `etterlatte-vedtaksvurdering-kafka` (og evt. `etterlatte-beregning-kafka`), som kaller tilhørende REST-apper for å gjennomføre og iverksette revurderingen automatisk.

## Flyt 4 – Etteroppgjør (kun OMS)

Skatteoppgjørshendelser starter det årlige oppgjøret. En desemberjobb fanger opp manglende skatteoppgjør.

1. Forbehandling: Saksbehandler fastsetter faktisk inntekt med PGI og A-inntekt som referanser. Systemet beregner utfallet og sender informasjons- eller varselbrev.
2. Revurdering: Ferdigstilt forbehandling kopieres, eventuelle tilbakemeldinger håndteres, og vedtak fattes, attesteres og iverksettes.

Forbehandlingen er ikke et vedtak. `EtteroppgjoerGrense` avgjør utfallet (etterbetaling, tilbakekreving eller ingen endring), ikke om revurdering opprettes.
Se [etteroppgjør](etteroppgjoer.md) for metodekall, statuser og spesialtilfeller, og [beregning](beregning.md) for avkorting og restanse.

## Flyt 5 – Tilbakekreving

**Trigger:** En revurdering reduserer ytelsen for perioder der det allerede er utbetalt.

- `etterlatte-tilbakekreving` mottar melding fra tilbakekrevingskomponenten og oppretter en tilbakekrevingsbehandling på saken
- Saksbehandler vurderer om bruker skal betale tilbake, hvorfor, og hvor stor andel
- Vedtak fattes og attesteres; `etterlatte-tilbakekreving` sender resultat til tilbakekrevingskomponenten og kvitterer

## Flyt 6 – Klage

**Trigger:** Bruker klager på et vedtak.

1. Klagen registreres i Gjenny via `etterlatte-klage`
2. Saksbehandler vurderer om klagen oppfyller formkravene
3. **Tatt til følge:** Ny revurdering opprettes på saken → normal vedtaksflyt
4. **Stadfestet:** Opprinnelig vedtak opprettholdes → klagen sendes til Kabal (klageinstansen)
5. `etterlatte-klage` lytter på Kabal-hendelser; når klagen er ferdigbehandlet opprettes en oppgave til saksbehandler i Gjenny

## Viktige tverrgående regler

- **Ferdig behandlede vedtak er uforanderlige.** Statuser `IVERKSATT`, `ATTESTERT`, `SAMORDNET` kan ikke endres. All ny endring skjer via ny behandling.
- **Revisjonslogg.** Alle statusoverganger og hvem som utfører dem logges. Dette er et lovkrav for internkontroll og revisjon.
- **Behandling er autoriteten på tilgang.** Alle tjenester som skal gjøre noe med en sak/behandling/person _skal_ spørre `etterlatte-behandling` om tilstand og tilgang først.
- **Oppgaver** opprettes ved behandlingsstart og ferdigstilles ved iverksetting. Grunnlagsendringer (PDL-hendelser, Joark-journalføringer) kan også opprette oppgaver uten at det er en åpen behandling.
