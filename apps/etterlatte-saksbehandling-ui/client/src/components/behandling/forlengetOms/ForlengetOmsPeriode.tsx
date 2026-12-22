import { BodyShort, HGrid, Label, MonthPicker, TextField, useMonthpicker } from '@navikt/ds-react'
import { format } from 'date-fns'
import { Dispatch, SetStateAction } from 'react'
import { formaterMaanedAar } from '~utils/formatering/dato'

export interface Periode {
  fom: string
  tom: string
}

export const ForlengetOmsPeriode = ({
  id,
  periode,
  settPeriode,
  kanRedigere,
  visTilDato = true,
}: {
  id: string
  periode: Periode
  settPeriode: Dispatch<SetStateAction<Periode>>
  kanRedigere: boolean
  visTilDato?: boolean
}) => {
  const { fom, tom } = periode
  const { monthpickerProps: fomMonthpickerProps, inputProps: fomInputProps } = useMonthpicker({
    defaultSelected: fom ? new Date(`${fom}-01`) : undefined,
    locale: 'nb',
    inputFormat: 'MMMM yyyy',
    onMonthChange: (dato) => settPeriode((forrige) => ({ ...forrige, fom: dato ? format(dato, 'yyyy-MM') : '' })),
    onValidate: (validering) => {
      if (validering.isEmpty) settPeriode((forrige) => ({ ...forrige, fom: '' }))
    },
  })
  const { monthpickerProps: tomMonthpickerProps, inputProps: tomInputProps } = useMonthpicker({
    defaultSelected: tom ? new Date(`${tom}-01`) : undefined,
    locale: 'nb',
    inputFormat: 'MMMM yyyy',
    onMonthChange: (dato) => settPeriode((forrige) => ({ ...forrige, tom: dato ? format(dato, 'yyyy-MM') : '' })),
    onValidate: (validering) => {
      if (validering.isEmpty) settPeriode((forrige) => ({ ...forrige, tom: '' }))
    },
  })

  return (
    <HGrid columns={2} gap="space-16" maxWidth="30rem">
      {kanRedigere ? (
        <MonthPicker {...fomMonthpickerProps}>
          <MonthPicker.Input {...fomInputProps} id={`${id}-fom`} label="Fra dato" />
        </MonthPicker>
      ) : (
        <TextField id={`${id}-fom`} label="Fra dato" value={fom ? formaterMaanedAar(fom) : ''} readOnly />
      )}
      {visTilDato &&
        (kanRedigere ? (
          <MonthPicker {...tomMonthpickerProps}>
            <MonthPicker.Input {...tomInputProps} id={`${id}-tom`} label="Til dato" />
          </MonthPicker>
        ) : (
          <TextField id={`${id}-tom`} label="Til dato" value={tom ? formaterMaanedAar(tom) : ''} readOnly />
        ))}
    </HGrid>
  )
}

export const ForlengetOmsAktivitetsperiode = ({ periode: { fom, tom } }: { periode: Periode }) => (
  <HGrid columns={2} gap="space-16" maxWidth="30rem">
    <div>
      <Label as="p">Fra dato</Label>
      <BodyShort>{fom && formaterMaanedAar(fom)}</BodyShort>
    </div>
    <div>
      <Label as="p">Til dato</Label>
      <BodyShort>{tom && formaterMaanedAar(tom)}</BodyShort>
    </div>
  </HGrid>
)
