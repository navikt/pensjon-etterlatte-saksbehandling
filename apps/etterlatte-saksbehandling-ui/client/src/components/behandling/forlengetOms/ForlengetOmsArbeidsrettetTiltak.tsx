import { BodyShort, Label, Radio, RadioGroup, TextField, VStack } from '@navikt/ds-react'
import { ForlengetOmsAktivitetsperiode, ForlengetOmsPeriode } from './ForlengetOmsPeriode'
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
          {kanRedigereAktivitet ? (
            <TextField
              label="Hvilket tiltak deltar bruker i?"
              value={tiltak}
              onChange={(event) => oppdaterArbeidsrettetTiltak({ tiltak: event.target.value })}
            />
          ) : (
            <div>
              <Label as="p">Hvilket tiltak deltar bruker i?</Label>
              <BodyShort>{tiltak}</BodyShort>
            </div>
          )}
        </VStack>
        <VStack gap="space-16">
          {kanRedigereAktivitet ? (
            <RadioGroup
              legend="Deltar bruker i tiltaket på heltid eller deltid?"
              value={omfang}
              onChange={(verdi: Tiltaksomfang) => oppdaterArbeidsrettetTiltak({ omfang: verdi })}
            >
              <Radio value="HELTID">Heltid</Radio>
              <Radio value="DELTID">Deltid</Radio>
            </RadioGroup>
          ) : (
            <div>
              <Label as="p">Deltar bruker i tiltaket på heltid eller deltid?</Label>
              <BodyShort>{omfang && (omfang === 'HELTID' ? 'Heltid' : 'Deltid')}</BodyShort>
            </div>
          )}
        </VStack>
        <VStack gap="space-16">
          {kanRedigereAktivitet ? (
            <RadioGroup
              legend="Finnes det en aktivitetsplan?"
              value={aktivitetsplan}
              onChange={(verdi: JaNei) => oppdaterArbeidsrettetTiltak({ aktivitetsplan: verdi })}
            >
              <Radio value="JA">Ja, bruker har en aktivitetsplan</Radio>
              <Radio value="NEI">Nei, bruker har ikke en aktivitetsplan</Radio>
            </RadioGroup>
          ) : (
            <div>
              <Label as="p">Finnes det en aktivitetsplan?</Label>
              <BodyShort>
                {aktivitetsplan &&
                  (aktivitetsplan === 'JA'
                    ? 'Ja, bruker har en aktivitetsplan'
                    : 'Nei, bruker har ikke en aktivitetsplan')}
              </BodyShort>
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
    </>
  )
}
