import { erBehandlingRedigerbar } from '../felles/utils'
import { useAppDispatch, useAppSelector } from '~store/Store'
import { BehandlingRouteContext } from '../BehandlingRoutes'
import React, { useContext, useEffect, useState } from 'react'
import { hentBeregning } from '~shared/api/beregning'
import { oppdaterBeregning } from '~store/reducers/BehandlingReducer'
import Spinner from '~shared/Spinner'
import { BehandlingHandlingKnapper } from '~components/behandling/handlinger/BehandlingHandlingKnapper'
import { Alert, Box, Button, HStack, VStack } from '@navikt/ds-react'
import { useApiCall } from '~shared/hooks/useApiCall'
import { IBehandlingStatus } from '~shared/types/IDetaljertBehandling'
import { NesteOgTilbake } from '../handlinger/NesteOgTilbake'
import { SendTilAttesteringModal } from '~components/behandling/handlinger/SendTilAttesteringModal'
import { OmstillingsstoenadSammendrag } from '~components/behandling/beregne/OmstillingsstoenadSammendrag'
import { Avkorting } from '~components/behandling/avkorting/Avkorting'
import { fattVedtak, upsertVedtak } from '~shared/api/vedtaksvurdering'
import { ApiErrorAlert } from '~ErrorBoundary'
import { handlinger } from '~components/behandling/handlinger/typer'

import { isPending, mapApiResult } from '~shared/api/apiUtils'
import { isFailureHandler } from '~shared/api/IsFailureHandler'
import { Brevutfall } from '~components/behandling/brevutfall/Brevutfall'
import { VilkaarsvurderingResultat } from '~shared/api/vilkaarsvurdering'
import { useInnloggetSaksbehandler } from '../useInnloggetSaksbehandler'
import { SimulerUtbetaling } from '~components/behandling/beregne/SimulerUtbetaling'
import { useBehandling } from '~components/behandling/useBehandling'
import { meldingOmManglendeInntektsaar } from '~components/behandling/avkorting/manglendeInntektsaar'

export const BeregneOMS = () => {
  const behandling = useBehandling()
  if (behandling == null) {
    return
  }

  const { next } = useContext(BehandlingRouteContext)
  const dispatch = useAppDispatch()
  const [beregning, hentBeregningRequest] = useApiCall(hentBeregning)

  const [vedtakStatus, oppdaterVedtakRequest] = useApiCall(upsertVedtak)
  const [visAttesteringsmodal, setVisAttesteringsmodal] = useState(false)

  const innloggetSaksbehandler = useInnloggetSaksbehandler()

  const redigerbar = erBehandlingRedigerbar(
    behandling.status,
    behandling.sakEnhetId,
    innloggetSaksbehandler.skriveEnheter
  )
  const brevutfallOgEtterbetaling = useAppSelector(
    (state) => state.behandlingReducer.behandling?.brevutfallOgEtterbetaling
  )

  const [manglerBrevutfall, setManglerbrevutfall] = useState(false)
  const [visManglendeInntektsaar, setVisManglendeInntektsaar] = useState(false)

  const erOpphoer = behandling.vilkaarsvurdering?.resultat?.utfall == VilkaarsvurderingResultat.IKKE_OPPFYLT

  const manglendeInntektsaar = useAppSelector((state) => state.behandlingReducer.behandling?.manglendeInntektsaar)
  const manglendeInntektsaarMelding =
    redigerbar && !erOpphoer ? meldingOmManglendeInntektsaar(manglendeInntektsaar) : undefined

  useEffect(() => {
    if (!erOpphoer) {
      hentBeregningRequest(behandling.id, (res) => dispatch(oppdaterBeregning(res)))
    }
  }, [])

  useEffect(() => {
    if (!manglendeInntektsaarMelding) {
      setVisManglendeInntektsaar(false)
    }
  }, [manglendeInntektsaarMelding])

  const erAvkortet = !(
    [
      IBehandlingStatus.OPPRETTET,
      IBehandlingStatus.VILKAARSVURDERT,
      IBehandlingStatus.TRYGDETID_OPPDATERT,
      IBehandlingStatus.BEREGNET,
    ] as IBehandlingStatus[]
  ).includes(behandling.status)

  const visSimuleringOgBrevutfall = erAvkortet && !manglendeInntektsaarMelding

  const opprettEllerOppdaterVedtak = () => {
    if (manglendeInntektsaarMelding) {
      setVisManglendeInntektsaar(true)
      return
    }
    setVisManglendeInntektsaar(false)

    const skalSendeBrev = behandling.sendeBrev
    if (skalSendeBrev && !brevutfallOgEtterbetaling?.brevutfall) {
      setManglerbrevutfall(true)
      return
    }
    setManglerbrevutfall(false)

    oppdaterVedtakRequest(behandling.id, () => {
      if (skalSendeBrev) {
        next()
      } else {
        setVisAttesteringsmodal(true)
      }
    })
  }

  return (
    <>
      {erOpphoer ? (
        <Box paddingInline="space-72" paddingBlock="space-16">
          <SimulerUtbetaling behandling={behandling} />
          <Brevutfall behandling={behandling} resetBrevutfallvalidering={() => setManglerbrevutfall(false)} />
        </Box>
      ) : (
        <>
          {mapApiResult(
            beregning,
            <Spinner label="Henter beregning" />,
            () => (
              <ApiErrorAlert>Kunne ikke hente beregning</ApiErrorAlert>
            ),
            (beregning) => (
              <VStack paddingInline="space-72" paddingBlock="space-16" gap="space-32">
                <>
                  <OmstillingsstoenadSammendrag beregning={beregning} />
                  <Avkorting />
                </>
                {visSimuleringOgBrevutfall && <SimulerUtbetaling behandling={behandling} />}
                {visSimuleringOgBrevutfall && (
                  <Brevutfall behandling={behandling} resetBrevutfallvalidering={() => setManglerbrevutfall(false)} />
                )}
                {manglerBrevutfall && (
                  <Alert style={{ maxWidth: '16em' }} variant="error">
                    Du må fylle ut utfall i brev
                  </Alert>
                )}
                {visManglendeInntektsaar && manglendeInntektsaarMelding && (
                  <Alert style={{ maxWidth: '30em' }} variant="error">
                    {manglendeInntektsaarMelding}
                  </Alert>
                )}
              </VStack>
            )
          )}
        </>
      )}
      {isFailureHandler({
        apiResult: vedtakStatus,
        errorMessage: 'Vedtaksoppdatering feilet',
        wrapperComponent: { component: HStack, props: { justify: 'center' } },
      })}
      <Box paddingBlock="space-16 space-0" borderWidth="1 0 0 0" borderColor="neutral-subtle">
        {redigerbar ? (
          <BehandlingHandlingKnapper>
            {visAttesteringsmodal ? (
              <SendTilAttesteringModal
                behandlingId={behandling.id}
                fattVedtakApi={fattVedtak}
                validerKanSendeTilAttestering={() => true}
              />
            ) : (
              <Button loading={isPending(vedtakStatus)} variant="primary" onClick={opprettEllerOppdaterVedtak}>
                {behandling.sendeBrev ? handlinger.NESTE.navn : handlinger.FATT_VEDTAK.navn}
              </Button>
            )}
          </BehandlingHandlingKnapper>
        ) : (
          <NesteOgTilbake />
        )}
      </Box>
    </>
  )
}
