import { Alert, HGrid, MonthPicker, TextField, useMonthpicker, VStack } from '@navikt/ds-react'
import { format } from 'date-fns'
import { ReactNode } from 'react'
import { formaterMaanedAar } from '~utils/formatering/dato'
import { useForlengetOms } from './ForlengetOmsContext'

export const ForlengetOmsPeriode = ({
  children,
  visTilDato = true,
}: {
  children?: ReactNode
  visTilDato?: boolean
}) => {
  const { periode, settPeriode, kanRedigere, vilkaarsvurdering } = useForlengetOms()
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
    <VStack paddingInline="space-64 space-32" paddingBlock="space-24 space-32" gap="space-24">
      <VStack gap="space-16" maxWidth="30rem">
        <HGrid columns={2} gap="space-16">
          {kanRedigere ? (
            <MonthPicker {...fomMonthpickerProps}>
              <MonthPicker.Input {...fomInputProps} id="fom" label="Fra dato" />
            </MonthPicker>
          ) : (
            <TextField label="Fra dato" value={fom ? formaterMaanedAar(fom) : ''} readOnly />
          )}
          {visTilDato &&
            (kanRedigere ? (
              <MonthPicker {...tomMonthpickerProps}>
                <MonthPicker.Input {...tomInputProps} id="tom" label="Til dato" />
              </MonthPicker>
            ) : (
              <TextField label="Til dato" value={tom ? formaterMaanedAar(tom) : ''} readOnly />
            ))}
        </HGrid>
      </VStack>
      {children}
      {!vilkaarsvurdering?.resultat && (
        <Alert variant="info">
          Fra dato blir virkningstidspunktet for revurderingen når du lagrer vurderingen av aktivitet.
          {visTilDato && ' Innvilgelse krever også en til dato. Avslag krever ingen til dato.'}
        </Alert>
      )}
      {!vilkaarsvurdering && <Alert variant="info">Vilkårene må vurderes på vilkårsvurderingssiden først.</Alert>}
    </VStack>
  )
}
