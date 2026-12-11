import { Alert, BodyShort, Heading, Radio, RadioGroup, TextField, VStack } from '@navikt/ds-react'
import { useForlengetOms } from './ForlengetOmsContext'
import { ForlengetOmsPeriode } from './ForlengetOmsPeriode'
import { JaNei } from '~shared/types/ISvar'

export const ForlengetOmsUtdanning = () => {
  const { kanRedigereAktivitet, aktivitetUtdanning, oppdaterUtdanning, aktivitetsperiode, settAktivitetsperiode } =
    useForlengetOms()
  const { skole, studium, studererMinst50Prosent } = aktivitetUtdanning

  return (
    <>
      <VStack gap="space-24">
        <VStack gap="space-16" maxWidth="30rem">
          <TextField
            label="Hvilken skole skal bruker studere ved?"
            value={skole}
            onChange={(event) => oppdaterUtdanning({ skole: event.target.value })}
            readOnly={!kanRedigereAktivitet}
          />
        </VStack>
        <VStack gap="space-16" maxWidth="30rem">
          <TextField
            label="Hva skal bruker studere?"
            value={studium}
            onChange={(event) => oppdaterUtdanning({ studium: event.target.value })}
            readOnly={!kanRedigereAktivitet}
          />
        </VStack>
      </VStack>
      <ForlengetOmsPeriode
        id="aktivitet"
        periode={aktivitetsperiode}
        settPeriode={settAktivitetsperiode}
        kanRedigere={kanRedigereAktivitet}
      />
      <VStack gap="space-16">
        <RadioGroup
          legend="Studerer bruker minst 50 %?"
          value={studererMinst50Prosent}
          onChange={(verdi: JaNei) => oppdaterUtdanning({ studererMinst50Prosent: verdi })}
          disabled={!kanRedigereAktivitet}
        >
          <Radio value="JA">Ja, bruker studerer minst 50 %</Radio>
          <Radio value="NEI">Nei, prosenten er lavere</Radio>
        </RadioGroup>
        {studererMinst50Prosent === 'NEI' && (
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
