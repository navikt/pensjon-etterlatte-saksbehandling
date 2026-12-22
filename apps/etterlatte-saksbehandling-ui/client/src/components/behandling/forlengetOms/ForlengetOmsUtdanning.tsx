import { Alert, BodyShort, Heading, Label, Radio, RadioGroup, TextField, VStack } from '@navikt/ds-react'
import { useForlengetOms } from './ForlengetOmsContext'
import { ForlengetOmsAktivitetsperiode, ForlengetOmsPeriode } from './ForlengetOmsPeriode'
import { JaNei } from '~shared/types/ISvar'

export const ForlengetOmsUtdanning = () => {
  const { kanRedigereAktivitet, aktivitetUtdanning, oppdaterUtdanning, aktivitetsperiode, settAktivitetsperiode } =
    useForlengetOms()
  const { skole, studium, studererMinst50Prosent } = aktivitetUtdanning

  return (
    <>
      <VStack gap="space-24">
        <VStack gap="space-16" maxWidth="30rem">
          {kanRedigereAktivitet ? (
            <TextField
              label="Hvilken skole skal bruker studere ved?"
              value={skole}
              onChange={(event) => oppdaterUtdanning({ skole: event.target.value })}
            />
          ) : (
            <div>
              <Label as="p">Hvilken skole skal bruker studere ved?</Label>
              <BodyShort>{skole}</BodyShort>
            </div>
          )}
        </VStack>
        <VStack gap="space-16" maxWidth="30rem">
          {kanRedigereAktivitet ? (
            <TextField
              label="Hva skal bruker studere?"
              value={studium}
              onChange={(event) => oppdaterUtdanning({ studium: event.target.value })}
            />
          ) : (
            <div>
              <Label as="p">Hva skal bruker studere?</Label>
              <BodyShort>{studium}</BodyShort>
            </div>
          )}
        </VStack>
      </VStack>
      {kanRedigereAktivitet ? (
        <ForlengetOmsPeriode
          id="aktivitet"
          periode={aktivitetsperiode}
          settPeriode={settAktivitetsperiode}
          kanRedigere
        />
      ) : (
        <ForlengetOmsAktivitetsperiode periode={aktivitetsperiode} />
      )}
      <VStack gap="space-16">
        {kanRedigereAktivitet ? (
          <RadioGroup
            legend="Studerer bruker minst 50 %?"
            value={studererMinst50Prosent}
            onChange={(verdi: JaNei) => oppdaterUtdanning({ studererMinst50Prosent: verdi })}
          >
            <Radio value="JA">Ja, bruker studerer minst 50 %</Radio>
            <Radio value="NEI">Nei, prosenten er lavere</Radio>
          </RadioGroup>
        ) : (
          <div>
            <Label as="p">Studerer bruker minst 50 %?</Label>
            <BodyShort>
              {studererMinst50Prosent &&
                (studererMinst50Prosent === 'JA' ? 'Ja, bruker studerer minst 50 %' : 'Nei, prosenten er lavere')}
            </BodyShort>
          </div>
        )}
        {kanRedigereAktivitet && studererMinst50Prosent === 'NEI' && (
          <Alert variant="error">
            <Heading size="small" level="3" spacing>
              Ikke rett til forlenget omstillingstønad
            </Heading>
            <BodyShort>Personen må studere minst 50% for å få stønad</BodyShort>
          </Alert>
        )}
      </VStack>
    </>
  )
}
