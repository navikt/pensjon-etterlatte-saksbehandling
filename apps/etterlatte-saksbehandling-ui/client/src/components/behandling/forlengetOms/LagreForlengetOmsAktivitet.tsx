import { useState } from 'react'
import { Alert, Box, Button, HStack, VStack } from '@navikt/ds-react'
import { isPending, mapFailure } from '~shared/api/apiUtils'
import { ApiErrorAlert } from '~ErrorBoundary'
import { useForlengetOms } from './ForlengetOmsContext'

export const LagreForlengetOmsAktivitet = () => {
  const {
    aktivitetType,
    aktivitetUtdanning,
    arbeidsrettetTiltak,
    aktivitetsperiode,
    begrunnelse,
    harTilgang,
    kanRedigere,
    kanRedigereAktivitet,
    aktivitetErLaast,
    redigerAktivitet,
    nullstillAktivitet,
    lagreAktivitet,
    lagreAktivitetStatus,
    vilkaarsvurdering,
  } = useForlengetOms()
  const [valideringsfeil, settValideringsfeil] = useState<string[]>([])

  const validerOgLagre = () => {
    if (!kanRedigereAktivitet) return
    const feil: string[] = []
    if (!aktivitetType) {
      feil.push('Velg om bruker tar utdanning eller deltar i arbeidsrettet tiltak.')
    } else if (
      aktivitetType === 'UTDANNING' &&
      (!aktivitetUtdanning.skole.trim() ||
        !aktivitetUtdanning.studium.trim() ||
        !aktivitetUtdanning.studererMinst50Prosent)
    ) {
      feil.push('Fyll ut skole, studium og om bruker studerer minst 50 prosent.')
    } else if (
      aktivitetType === 'ARBEIDSRETTET_TILTAK' &&
      (!arbeidsrettetTiltak.tiltak.trim() || !arbeidsrettetTiltak.omfang || !arbeidsrettetTiltak.aktivitetsplan)
    ) {
      feil.push('Fyll ut tiltak, omfang og om bruker har en aktivitetsplan.')
    }
    if (!begrunnelse.trim()) feil.push('Oppgi en begrunnelse.')
    if (aktivitetType === 'UTDANNING' || aktivitetType === 'ARBEIDSRETTET_TILTAK') {
      if (!aktivitetsperiode.fom || !aktivitetsperiode.tom) {
        feil.push('Velg fra dato og til dato for aktiviteten.')
      } else if (aktivitetsperiode.tom < aktivitetsperiode.fom) {
        feil.push('Til dato for aktiviteten må være lik eller etter fra dato.')
      }
    }
    settValideringsfeil(feil)
    if (feil.length === 0) lagreAktivitet()
  }

  return (
    <VStack gap="space-16" maxWidth="30rem">
      {harTilgang && !vilkaarsvurdering?.resultat && (
        <Box>
          {aktivitetErLaast ? (
            <Button variant="secondary" size="small" onClick={redigerAktivitet} disabled={!kanRedigere}>
              Rediger
            </Button>
          ) : (
            <HStack gap="space-8">
              <Button
                variant="secondary"
                size="small"
                onClick={() => {
                  nullstillAktivitet()
                  settValideringsfeil([])
                }}
                disabled={!kanRedigereAktivitet}
              >
                Avbryt
              </Button>
              <Button
                size="small"
                onClick={validerOgLagre}
                loading={isPending(lagreAktivitetStatus)}
                disabled={!kanRedigereAktivitet}
              >
                Lagre
              </Button>
            </HStack>
          )}
        </Box>
      )}
      {valideringsfeil.length > 0 && (
        <Alert variant="error">
          <ul>
            {valideringsfeil.map((feil) => (
              <li key={feil}>{feil}</li>
            ))}
          </ul>
        </Alert>
      )}
      {mapFailure(lagreAktivitetStatus, (error) => (
        <ApiErrorAlert>Kunne ikke lagre vurderingen av aktivitet: {error.detail}</ApiErrorAlert>
      ))}
    </VStack>
  )
}
