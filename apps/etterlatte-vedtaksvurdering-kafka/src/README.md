# Vedtaksvurdering-Kafka

Vedtaksvurdering-Kafka er en [Rapid app](https://github.com/navikt/rapids-and-rivers).

Appen har ansvar for å lytte etter:

1. Vedtak som er blitt oversendt _Oppdrag/Utbetaling_ og skal iverksettes i Gjenny
2. Omregningsvedtak som er attestert, og skal vurderes for samordning
3. Saker som skal reguleres. Den sjekker opp mot vedtaksappen om en sak har en løpende
ytelse. Dersom den har det, og saken ikke har en åpen behandling med overstyrt beregning, sendes meldingen
videre til omregning som «klar for omregning». Har den åpne behandlingen overstyrt beregning, feiler kjøringen for saken.

## Konsepter

### Løpende ytelse

En sak er løpende dersom den har 1 eller flere perioder med utbetalinger etter en gitt dato. En opphørt sak kan fortsatt
være løpende dersom opphøret har virkningstidspunkt etter den gitte datoen
