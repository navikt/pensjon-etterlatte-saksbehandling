import { Radio, RadioGroup, TextField, VStack } from '@navikt/ds-react'
import { ForlengetOmsPeriode } from './ForlengetOmsPeriode'
import { useForlengetOms } from './ForlengetOmsContext'
import { Tiltaksomfang } from '~shared/api/forlengetOms'
import { JaNei } from '~shared/types/ISvar'

export const ForlengetOmsArbeidsrettetTiltak = () => {
  const {
    kanRedigereAktivitet,
    arbeidsrettetTiltak,
    oppdaterArbeidsrettetTiltak,
    aktivitetsperiode,
    settAktivitetsperiode,
  } = useForlengetOms()
  const { tiltak, omfang, aktivitetsplan } = arbeidsrettetTiltak

  return (
    <>
      <VStack gap="space-24">
        <VStack gap="space-16" maxWidth="30rem">
          <TextField
            label="Hvilket tiltak deltar bruker i?"
            value={tiltak}
            onChange={(event) => oppdaterArbeidsrettetTiltak({ tiltak: event.target.value })}
            readOnly={!kanRedigereAktivitet}
          />
        </VStack>
        <VStack gap="space-16">
          <RadioGroup
            legend="Deltar bruker i tiltaket på heltid eller deltid?"
            value={omfang}
            onChange={(verdi: Tiltaksomfang) => oppdaterArbeidsrettetTiltak({ omfang: verdi })}
            disabled={!kanRedigereAktivitet}
          >
            <Radio value="HELTID">Heltid</Radio>
            <Radio value="DELTID">Deltid</Radio>
          </RadioGroup>
        </VStack>
        <VStack gap="space-16">
          <RadioGroup
            legend="Finnes det en aktivitetsplan?"
            value={aktivitetsplan}
            onChange={(verdi: JaNei) => oppdaterArbeidsrettetTiltak({ aktivitetsplan: verdi })}
            disabled={!kanRedigereAktivitet}
          >
            <Radio value="JA">Ja, bruker har en aktivitetsplan</Radio>
            <Radio value="NEI">Nei, bruker har ikke en aktivitetsplan</Radio>
          </RadioGroup>
        </VStack>
      </VStack>
      <ForlengetOmsPeriode
        id="aktivitet"
        periode={aktivitetsperiode}
        settPeriode={settAktivitetsperiode}
        kanRedigere={kanRedigereAktivitet}
      />
    </>
  )
}
