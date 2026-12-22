import { useEtteroppgjoerForbehandling } from '~store/reducers/EtteroppgjoerReducer'
import { Alert, BodyShort, Box, Heading, VStack } from '@navikt/ds-react'
import { OpplysningerFraSkatteetaten } from '~components/etteroppgjoer/components/inntektsopplysninger/OpplysningerFraSkatteetaten'
import { BrukeroppgittInntektForInnvilgedePerioder } from '~components/etteroppgjoer/components/inntektsopplysninger/BrukeroppgittInntektForInnvilgedePerioder'
import { OpplysningerFraAInntektSummert } from '~components/etteroppgjoer/components/inntektsopplysninger/OpplysningerFraAInntektSummert'
import { EtteroppgjoerForbehandling } from '~shared/types/EtteroppgjoerForbehandling'
import React from 'react'
import { OppdaterInntektsopplysninger } from './OppdaterInntektsopplysninger'

interface Props {
  forbehandling: EtteroppgjoerForbehandling
  erRedigerbar: boolean
}

export const Inntektsopplysninger = ({ forbehandling, erRedigerbar }: Props) => {
  const { opplysninger } = useEtteroppgjoerForbehandling()

  const erSkatteoppgjoerBekreftet = opplysninger.erSkatteoppgjoerBekreftet ?? forbehandling.mottattSkatteoppgjoer

  return (
    <>
      <Box maxWidth="60rem">
        {erSkatteoppgjoerBekreftet ? (
          <BodyShort>
            <b>Skatteoppgjør mottatt.</b>
            {!opplysninger.summertPgi && ' Pensjonsgivende inntekt er ikke tilgjengelig.'}
          </BodyShort>
        ) : (
          <BodyShort>
            <b>Skatteoppgjør er ikke bekreftet.</b> Vi har verken registrert en melding om skatteoppgjør eller hentet
            pensjonsgivende inntekt for etteroppgjørsåret.
          </BodyShort>
        )}
      </Box>
      <Box>
        <VStack gap="space-32">
          <Heading size="medium" level="2">
            Inntektsopplysninger
          </Heading>

          <OppdaterInntektsopplysninger forbehandling={forbehandling} erRedigerbar={erRedigerbar} />

          {opplysninger.summertPgi && (
            <OpplysningerFraSkatteetaten inntektFraSkatteetatenSummert={opplysninger.summertPgi} />
          )}

          {opplysninger.summertAInntekt && (
            <OpplysningerFraAInntektSummert
              inntekter={opplysninger.summertAInntekt}
              avkorting={opplysninger.tidligereAvkorting}
              innvilgetPeriode={forbehandling.innvilgetPeriode}
            />
          )}

          {opplysninger.tidligereAvkorting ? (
            <BrukeroppgittInntektForInnvilgedePerioder
              avkortingGrunnlag={opplysninger.tidligereAvkorting.avkortingGrunnlag}
            />
          ) : (
            <Alert variant="error">Kunne ikke hente eksisterende avkorting i saken.</Alert>
          )}
        </VStack>
      </Box>
    </>
  )
}
