import { useContext, useState } from 'react'
import { Alert, BodyShort, Box, Button, Label, Radio, RadioGroup, VStack } from '@navikt/ds-react'
import { BehandlingRouteContext } from '~components/behandling/BehandlingRoutes'
import { BehandlingHandlingKnapper } from '~components/behandling/handlinger/BehandlingHandlingKnapper'
import { NesteOgTilbake } from '~components/behandling/handlinger/NesteOgTilbake'
import { useBehandling } from '~components/behandling/useBehandling'
import { OppdatertGrunnlagAlert } from '~components/behandling/trygdetid/Grunnlagopplysninger'
import { VilkaarsvurderingResultat } from '~shared/api/vilkaarsvurdering'
import {
  manglerPaakrevdVirkningstidspunkt,
  virkningstidspunktSamsvarer,
} from '~components/behandling/vilkaarsvurdering/utils'
import { isPending, mapFailure } from '~shared/api/apiUtils'
import { ApiErrorAlert } from '~ErrorBoundary'
import { useForlengetOms } from './ForlengetOmsContext'
import { ForlengetOmsUtfall } from '~shared/api/forlengetOms'
import { useApiCall } from '~shared/hooks/useApiCall'
import { upsertVedtak } from '~shared/api/vedtaksvurdering'

export const ResultatForlengetOms = () => {
  const {
    utfall,
    settUtfall,
    harTilgang,
    kanRedigere,
    lagreAktivitetStatus,
    harLagretAktivitet,
    harUlagredeEndringer,
    harLagretTilDato,
    lagreUtfall,
    lagreUtfallStatus,
    redigerVurdering,
    redigerStatus,
    vilkaarsvurdering,
    kanGaaVidere,
  } = useForlengetOms()
  const { next } = useContext(BehandlingRouteContext)
  const behandling = useBehandling()
  const manglerVirkningstidspunkt =
    !!behandling && !!vilkaarsvurdering?.resultat && manglerPaakrevdVirkningstidspunkt(behandling, vilkaarsvurdering)
  const virkningstidspunktErEndret =
    !!vilkaarsvurdering?.resultat &&
    !manglerVirkningstidspunkt &&
    !virkningstidspunktSamsvarer(vilkaarsvurdering, behandling?.virkningstidspunkt?.dato)
  const [utfallValideringsfeil, settUtfallValideringsfeil] = useState<string[]>([])
  const [vedtakStatus, oppdaterVedtak] = useApiCall(upsertVedtak)
  const lagrer = isPending(lagreAktivitetStatus) || isPending(lagreUtfallStatus) || isPending(redigerStatus)

  const gaaVidere = () => {
    if (!kanGaaVidere || !behandling || isPending(vedtakStatus)) return
    if (vilkaarsvurdering?.resultat?.utfall === VilkaarsvurderingResultat.IKKE_OPPFYLT) {
      oppdaterVedtak(behandling.id, () => next())
    } else {
      next()
    }
  }

  const validerOgLagreUtfall = () => {
    if (!kanRedigere) return
    const feil: string[] = []
    if (!utfall) feil.push('Velg om forlenget OMS innvilges eller avslås.')
    if (!harLagretAktivitet || harUlagredeEndringer) {
      feil.push('Lagre vurderingen av aktivitet før utfallet lagres.')
    } else if (utfall === 'INNVILGELSE' && !harLagretTilDato) {
      feil.push('Innvilgelse krever til og med-måned. Lagre vurderingen av aktivitet med til dato.')
    }
    settUtfallValideringsfeil(feil)
    if (feil.length === 0) lagreUtfall()
  }

  return (
    <VStack gap="space-16">
      <Box background="meta-purple-soft" borderRadius="12" padding="space-16">
        <VStack gap="space-16">
          <Label as="p">Utfall for forlenget omstillingsstønad</Label>
          {vilkaarsvurdering?.resultat ? (
            <>
              <BodyShort>
                {vilkaarsvurdering.resultat.utfall === VilkaarsvurderingResultat.OPPFYLT
                  ? 'Forlenget OMS innvilges'
                  : 'Forlenget OMS avslås'}
              </BodyShort>
              {harTilgang && (
                <Button
                  variant="tertiary"
                  size="small"
                  onClick={redigerVurdering}
                  loading={isPending(redigerStatus)}
                  disabled={lagrer || isPending(vedtakStatus)}
                >
                  Rediger vurdering
                </Button>
              )}
            </>
          ) : (
            <RadioGroup
              legend="Innvilg eller avslå forlenget OMS"
              hideLegend
              value={utfall}
              onChange={(verdi: ForlengetOmsUtfall) => settUtfall(verdi)}
              disabled={!kanRedigere}
            >
              <Radio value="INNVILGELSE">Innvilg forlenget OMS</Radio>
              <Radio value="AVSLAG">Avslå forlenget OMS</Radio>
            </RadioGroup>
          )}
          {harTilgang && !vilkaarsvurdering?.resultat && (
            <Box>
              <Button
                size="small"
                onClick={validerOgLagreUtfall}
                loading={isPending(lagreUtfallStatus)}
                disabled={!kanRedigere}
              >
                Lagre utfall
              </Button>
              {utfallValideringsfeil.length > 0 && (
                <Alert variant="error">
                  <ul>
                    {utfallValideringsfeil.map((feil) => (
                      <li key={feil}>{feil}</li>
                    ))}
                  </ul>
                </Alert>
              )}
            </Box>
          )}
        </VStack>
      </Box>
      {mapFailure(lagreUtfallStatus, (error) => (
        <ApiErrorAlert>Kunne ikke lagre utfallet: {error.detail}</ApiErrorAlert>
      ))}
      {manglerVirkningstidspunkt && (
        <OppdatertGrunnlagAlert variant="error">
          Utfallet mangler virkningstidspunkt. Velg &quot;Rediger vurdering&quot;, lagre vurderingen av aktivitet med
          fra dato og lagre utfallet på nytt.
        </OppdatertGrunnlagAlert>
      )}
      {virkningstidspunktErEndret && (
        <OppdatertGrunnlagAlert variant="warning">
          Virkningstidspunktet er endret siden vilkårene ble vurdert sist. Du må se over vurderingene og sjekke at de
          fortsatt er riktige. Velg &quot;Rediger vurdering&quot; for å gjøre dette.
        </OppdatertGrunnlagAlert>
      )}
      {harTilgang && vilkaarsvurdering?.isGrunnlagUtdatert && (
        <OppdatertGrunnlagAlert variant="warning">
          OBS! Grunnlaget for vilkårsvurderingen har blitt oppdatert siden sist. <br />
          Du må se over vurderingene og sjekke at de fortsatt er riktige.
        </OppdatertGrunnlagAlert>
      )}
      {mapFailure(redigerStatus, (error) => (
        <ApiErrorAlert>Kunne ikke åpne utfallet for redigering: {error.detail}</ApiErrorAlert>
      ))}
      {mapFailure(vedtakStatus, (error) => (
        <ApiErrorAlert>Kunne ikke opprette eller oppdatere vedtak: {error.detail}</ApiErrorAlert>
      ))}
      {harTilgang ? (
        <BehandlingHandlingKnapper>
          <Button
            onClick={gaaVidere}
            loading={isPending(vedtakStatus)}
            disabled={!kanGaaVidere || isPending(vedtakStatus)}
          >
            Neste
          </Button>
        </BehandlingHandlingKnapper>
      ) : (
        <NesteOgTilbake />
      )}
    </VStack>
  )
}
