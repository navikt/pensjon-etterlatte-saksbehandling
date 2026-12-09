# Trygdetid

Domenet ligger i [`etterlatte-behandling/modules/trygdetid`](../../apps/etterlatte-behandling/src/main/kotlin/modules/trygdetid) etter at den egne trygdetidstjenesten ble avviklet.
Håndterer og beregner trygdetid for avdøde, altså opptjening i Norge og utlandet som avgjør størrelsen på ytelsen.

## Ansvarsområder

- Registrere og validere trygdetidsperioder (manuelt eller importert fra Pesys)
- Beregne faktisk og fremtidig trygdetid
- Håndtere utenlandsavtaler som teller med i trygdetiden

## Sentrale begreper

| Begrep                       | Forklaring                                                |
| ---------------------------- | --------------------------------------------------------- |
| `Trygdetid`                  | Aggregert resultat med alle perioder for én behandling    |
| `TrygdetidGrunnlag`          | Én enkelt periode (fra/til-dato, land, kilde)             |
| `DetaljertBeregnetTrygdetid` | Ferdig beregnet trygdetid som sendes videre til beregning |
| `Avtale`                     | Utenlandsavtale som gir opptjening utenfor Norge          |

## Nøkkelklasser

- `TrygdetidService` – hoved-API for opprettelse, henting og oppdatering
- `TrygdetidBeregningService` – beregner total trygdetid fra grunnlag
- `AvtaleService` – håndterer utenlandsavtaler

## Avhengigheter

Bruker behandling sine tjenester for behandlingskontekst, vedtak, tilgangskontroll og grunnlag, inkludert persondata for avdøde.
Kaller Pesys for å lese trygdetid for avdøde med uføretrygd eller alderspensjon.
