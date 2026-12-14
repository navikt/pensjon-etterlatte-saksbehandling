import { useContext, useState } from 'react'
import { Alert, BodyShort, Box, Button, Heading, Label, Radio, RadioGroup, Textarea, VStack } from '@navikt/ds-react'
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
import { ForlengetOmsPeriode } from './ForlengetOmsPeriode'
import { TekstMedMellomrom } from '~shared/TekstMedMellomrom'
import { formaterMaanedAar } from '~utils/formatering/dato'

export const ResultatForlengetOms = () => {
  const {
    utfall,
    settUtfall,
    vedtaksperiode,
    settVedtaksperiode,
    vedtaksperiodeBegrunnelse,
    settVedtaksperiodeBegrunnelse,
    harTilgang,
    kanRedigere,
    lagreAktivitetStatus,
    harLagretAktivitet,
    harUlagredeEndringer,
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
  const erInnvilgelse = vilkaarsvurdering?.resultat
    ? vilkaarsvurdering.resultat.utfall === VilkaarsvurderingResultat.OPPFYLT
    : utfall === 'INNVILGELSE'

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
    if (!utfall) feil.push('Velg om forlenget omstillingsstønad innvilges eller avslås.')
    if (!harLagretAktivitet || harUlagredeEndringer) {
      feil.push('Lagre vurderingen av aktivitet før utfallet lagres.')
    }
    if (!vedtaksperiode.fom) {
      feil.push('Velg fra dato for vedtaksperioden. Den blir virkningstidspunktet for revurderingen.')
    }
    if (utfall === 'INNVILGELSE') {
      if (!vedtaksperiode.tom) {
        feil.push('Innvilgelse krever til dato for vedtaksperioden.')
      } else if (vedtaksperiode.fom && vedtaksperiode.tom < vedtaksperiode.fom) {
        feil.push('Til dato for vedtaksperioden må være lik eller etter fra dato.')
      }
    }
    if (!vedtaksperiodeBegrunnelse.trim()) feil.push('Oppgi en begrunnelse for vedtaksperioden.')
    settUtfallValideringsfeil(feil)
    if (feil.length === 0) lagreUtfall()
  }

  return (
    <VStack gap="space-16">
      <Box background="meta-purple-soft" borderRadius="12" padding="space-16">
        <Heading size="medium" level="2">
          Velg vedtaksresultat
        </Heading>
        <VStack gap="space-16">
          <Label as="p">Velg vedtaksresultat</Label>
          {kanRedigere ? (
            <>
              <RadioGroup
                legend="Innvilg eller avslå forlenget omstillingsstønad"
                hideLegend
                value={utfall}
                onChange={(verdi: ForlengetOmsUtfall) => settUtfall(verdi)}
              >
                <Radio value="INNVILGELSE">Innvilgelse</Radio>
                <Radio value="AVSLAG">Avslag</Radio>
              </RadioGroup>
              {utfall && (
                <>
                  <Label as="p">Oppgi vedtaksperiode</Label>
                  <ForlengetOmsPeriode
                    id="vedtaksperiode"
                    periode={vedtaksperiode}
                    settPeriode={settVedtaksperiode}
                    kanRedigere
                    visTilDato={erInnvilgelse}
                  />
                  <VStack maxWidth="30rem">
                    <Textarea
                      id="vedtaksperiode-begrunnelse"
                      label={utfall === 'INNVILGELSE' ? 'Begrunnelse' : 'Begrunnelse for avslag'}
                      value={vedtaksperiodeBegrunnelse}
                      onChange={(event) => settVedtaksperiodeBegrunnelse(event.target.value)}
                      minRows={6}
                    />
                  </VStack>
                </>
              )}
            </>
          ) : (
            <>
              <BodyShort>{utfall && (utfall === 'INNVILGELSE' ? 'Innvilgelse' : 'Avslag')}</BodyShort>
              {utfall && (
                <>
                  <Label as="p">Oppgi vedtaksperiode</Label>
                  <BodyShort>
                    {vedtaksperiode.fom && formaterMaanedAar(vedtaksperiode.fom)}
                    {erInnvilgelse && vedtaksperiode.tom && (
                      <>
                        <br />
                        {formaterMaanedAar(vedtaksperiode.tom)}
                      </>
                    )}
                  </BodyShort>
                  <div>
                    <Label as="p">Begrunnelse</Label>
                    <TekstMedMellomrom>{vedtaksperiodeBegrunnelse}</TekstMedMellomrom>
                  </div>
                </>
              )}
            </>
          )}
          {!vilkaarsvurdering && <Alert variant="info">Vilkårene må vurderes på vilkårsvurderingssiden først.</Alert>}
          {harTilgang && vilkaarsvurdering?.resultat && (
            <Box>
              <Button
                variant="secondary"
                size="small"
                onClick={redigerVurdering}
                loading={isPending(redigerStatus)}
                disabled={lagrer || isPending(vedtakStatus)}
              >
                Rediger
              </Button>
            </Box>
          )}
          {harTilgang && !vilkaarsvurdering?.resultat && (
            <Box>
              <Button
                size="small"
                onClick={validerOgLagreUtfall}
                loading={isPending(lagreUtfallStatus)}
                disabled={!kanRedigere}
              >
                Lagre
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
          Utfallet mangler virkningstidspunkt. Velg &quot;Rediger&quot; under utfallet, oppgi fra dato for
          vedtaksperioden og lagre utfallet på nytt.
        </OppdatertGrunnlagAlert>
      )}
      {virkningstidspunktErEndret && (
        <OppdatertGrunnlagAlert variant="warning">
          Virkningstidspunktet er endret siden vilkårene ble vurdert sist. Du må se over vurderingene og sjekke at de
          fortsatt er riktige. Velg &quot;Rediger&quot; under utfallet for å gjøre dette.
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
