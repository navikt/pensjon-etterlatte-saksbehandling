import { createContext, Dispatch, ReactNode, SetStateAction, useContext, useEffect, useState } from 'react'
import { Loader } from '@navikt/ds-react'
import {
  AktivitetOgUtfall,
  ForlengetOmsAktivitet,
  ForlengetOmsUtfall,
  hentAktivitetOgUtfall,
  LagretForlengetOmsVurdering,
  lagreForlengetOmsAktivitet,
  lagreForlengetOmsUtfall,
  Tiltaksomfang,
} from '~shared/api/forlengetOms'
import {
  IBehandlingReducer,
  oppdaterBehandlingsstatus,
  oppdaterRevurderingInfo,
  oppdaterVirkningstidspunkt,
  updateVilkaarsvurdering,
} from '~store/reducers/BehandlingReducer'
import { useAppDispatch } from '~store/Store'
import { useInnloggetSaksbehandler } from '~components/behandling/useInnloggetSaksbehandler'
import { erBehandlingRedigerbar } from '~components/behandling/felles/utils'
import { useApiCall } from '~shared/hooks/useApiCall'
import { isPending, isSuccess, mapResult, Result } from '~shared/api/apiUtils'
import { IVilkaarsvurdering, slettTotalVurdering } from '~shared/api/vilkaarsvurdering'
import {
  manglerPaakrevdVirkningstidspunkt,
  virkningstidspunktSamsvarer,
} from '~components/behandling/vilkaarsvurdering/utils'
import { IBehandlingStatus } from '~shared/types/IDetaljertBehandling'
import { JaNei } from '~shared/types/ISvar'
import { ApiErrorAlert } from '~ErrorBoundary'
import { Periode } from './ForlengetOmsPeriode'

const tomPeriode: Periode = { fom: '', tom: '' }

interface AktivitetUtdanning {
  skole: string
  studium: string
  studererMinst50Prosent: JaNei | ''
}

interface ArbeidsrettetTiltak {
  tiltak: string
  omfang: Tiltaksomfang | ''
  aktivitetsplan: JaNei | ''
}

interface ForlengetOmsContextValue {
  aktivitetType: ForlengetOmsAktivitet['type'] | ''
  utfall: ForlengetOmsUtfall | ''
  settUtfall: Dispatch<SetStateAction<ForlengetOmsUtfall | ''>>
  begrunnelse: string
  settBegrunnelse: Dispatch<SetStateAction<string>>
  aktivitetsperiode: Periode
  settAktivitetsperiode: Dispatch<SetStateAction<Periode>>
  vedtaksperiode: Periode
  settVedtaksperiode: Dispatch<SetStateAction<Periode>>
  vedtaksperiodeBegrunnelse: string
  settVedtaksperiodeBegrunnelse: Dispatch<SetStateAction<string>>
  settAktivitetType: Dispatch<SetStateAction<ForlengetOmsAktivitet['type'] | ''>>
  lagreAktivitet: () => void
  lagreAktivitetStatus: Result<AktivitetOgUtfall>
  harLagretAktivitet: boolean
  harUlagredeEndringer: boolean
  lagreUtfall: () => void
  lagreUtfallStatus: Result<LagretForlengetOmsVurdering>
  redigerVurdering: () => void
  redigerStatus: Result<IVilkaarsvurdering>
  harTilgang: boolean
  kanRedigere: boolean
  kanRedigereAktivitet: boolean
  aktivitetErLaast: boolean
  redigerAktivitet: () => void
  nullstillAktivitet: () => void
  vilkaarsvurdering: IVilkaarsvurdering | undefined
  kanGaaVidere: boolean
  aktivitetUtdanning: AktivitetUtdanning
  oppdaterUtdanning: (endringer: Partial<AktivitetUtdanning>) => void
  arbeidsrettetTiltak: ArbeidsrettetTiltak
  oppdaterArbeidsrettetTiltak: (endringer: Partial<ArbeidsrettetTiltak>) => void
}

interface Props {
  behandling: IBehandlingReducer
  children: ReactNode
}

const ForlengetOmsContext = createContext<ForlengetOmsContextValue | undefined>(undefined)

const tilAktivitet = (
  aktivitetType: ForlengetOmsAktivitet['type'] | '',
  aktivitetUtdanning: AktivitetUtdanning,
  arbeidsrettetTiltak: ArbeidsrettetTiltak,
  aktivitetsperiode: Periode
): ForlengetOmsAktivitet | undefined => {
  const fom = aktivitetsperiode.fom || undefined
  const tom = aktivitetsperiode.tom || undefined
  switch (aktivitetType) {
    case 'UTDANNING':
      return aktivitetUtdanning.studererMinst50Prosent
        ? {
            type: 'UTDANNING',
            skole: aktivitetUtdanning.skole,
            studium: aktivitetUtdanning.studium,
            studererMinst50Prosent: aktivitetUtdanning.studererMinst50Prosent,
            fom,
            tom,
          }
        : undefined
    case 'ARBEIDSRETTET_TILTAK':
      return arbeidsrettetTiltak.omfang && arbeidsrettetTiltak.aktivitetsplan
        ? {
            type: 'ARBEIDSRETTET_TILTAK',
            tiltak: arbeidsrettetTiltak.tiltak,
            omfang: arbeidsrettetTiltak.omfang,
            aktivitetsplan: arbeidsrettetTiltak.aktivitetsplan,
            fom,
            tom,
          }
        : undefined
    case 'NEI':
      return { type: 'NEI' }
    default:
      return undefined
  }
}

const erSammeAktivitet = (a: ForlengetOmsAktivitet, b: ForlengetOmsAktivitet) => {
  switch (a.type) {
    case 'UTDANNING':
      return (
        b.type === 'UTDANNING' &&
        a.skole === b.skole &&
        a.studium === b.studium &&
        a.studererMinst50Prosent === b.studererMinst50Prosent &&
        a.fom === b.fom &&
        a.tom === b.tom
      )
    case 'ARBEIDSRETTET_TILTAK':
      return (
        b.type === 'ARBEIDSRETTET_TILTAK' &&
        a.tiltak === b.tiltak &&
        a.omfang === b.omfang &&
        a.aktivitetsplan === b.aktivitetsplan &&
        a.fom === b.fom &&
        a.tom === b.tom
      )
    case 'NEI':
      return b.type === 'NEI'
  }
}

const lagretTilDato = (behandling: IBehandlingReducer) => {
  const lagretPeriode = behandling.revurderinginfo?.revurderingInfo
  return lagretPeriode?.type === 'FORLENGET_OMS' ? lagretPeriode.tom : ''
}

export const ForlengetOmsProvider = ({ behandling, children }: Props) => {
  const dispatch = useAppDispatch()
  const saksbehandler = useInnloggetSaksbehandler()
  const [hentAktivitetOgUtfallStatus, settHentAktivitetOgUtfallStatus] = useState<Result<AktivitetOgUtfall | null>>({
    status: 'initial',
  })
  const [aktivitetType, settAktivitetType] = useState<ForlengetOmsAktivitet['type'] | ''>('')
  const [aktivitetUtdanning, settAktivitetUtdanning] = useState<AktivitetUtdanning>({
    skole: '',
    studium: '',
    studererMinst50Prosent: '',
  })
  const [arbeidsrettetTiltak, settArbeidsrettetTiltak] = useState<ArbeidsrettetTiltak>({
    tiltak: '',
    omfang: '',
    aktivitetsplan: '',
  })
  const [aktivitetsperiode, settAktivitetsperiode] = useState<Periode>(tomPeriode)
  const [vedtaksperiode, settVedtaksperiode] = useState<Periode>(tomPeriode)
  const [vedtaksperiodeBegrunnelse, settVedtaksperiodeBegrunnelse] = useState('')
  const [begrunnelse, settBegrunnelse] = useState('')
  const [utfall, settUtfall] = useState<ForlengetOmsUtfall | ''>('')
  const [redigererAktivitet, settRedigererAktivitet] = useState(false)
  const [lagreAktivitetStatus, lagreAktivitetKall] = useApiCall(lagreForlengetOmsAktivitet)
  const [lagreUtfallStatus, lagreUtfallKall] = useApiCall(lagreForlengetOmsUtfall)
  const [redigerStatus, rediger] = useApiCall(slettTotalVurdering)

  useEffect(() => {
    settHentAktivitetOgUtfallStatus({ status: 'pending' })
    hentAktivitetOgUtfall(behandling.id).then((response) => {
      if (response.ok) {
        const aktivitet = response.data?.aktivitet
        settHentAktivitetOgUtfallStatus({ status: 'success', data: response.data })

        settAktivitetType(aktivitet?.type ?? '')

        settAktivitetUtdanning({
          skole: aktivitet?.type === 'UTDANNING' ? aktivitet.skole : '',
          studium: aktivitet?.type === 'UTDANNING' ? aktivitet.studium : '',
          studererMinst50Prosent: aktivitet?.type === 'UTDANNING' ? aktivitet.studererMinst50Prosent : '',
        })
        settArbeidsrettetTiltak({
          tiltak: aktivitet?.type === 'ARBEIDSRETTET_TILTAK' ? aktivitet.tiltak : '',
          omfang: aktivitet?.type === 'ARBEIDSRETTET_TILTAK' ? aktivitet.omfang : '',
          aktivitetsplan: aktivitet?.type === 'ARBEIDSRETTET_TILTAK' ? aktivitet.aktivitetsplan : '',
        })

        settAktivitetsperiode({
          fom: (aktivitet?.type !== 'NEI' && aktivitet?.fom) || '',
          tom: (aktivitet?.type !== 'NEI' && aktivitet?.tom) || '',
        })
        settVedtaksperiode({
          fom: behandling.virkningstidspunkt?.dato.slice(0, 7) ?? '',
          tom: lagretTilDato(behandling),
        })
        settVedtaksperiodeBegrunnelse(response.data?.vedtaksperiodeBegrunnelse ?? '')

        settBegrunnelse(response.data?.begrunnelse ?? behandling.vilkaarsvurdering?.resultat?.kommentar ?? '')
        settUtfall(response.data?.utfall ?? '')
      } else {
        settHentAktivitetOgUtfallStatus({ status: 'error', error: response })
      }
    })
  }, [behandling.id])

  const vilkaarsvurdering = behandling.vilkaarsvurdering
  const harTilgang = erBehandlingRedigerbar(behandling.status, behandling.sakEnhetId, saksbehandler.skriveEnheter)
  const lagrer = isPending(lagreAktivitetStatus) || isPending(lagreUtfallStatus) || isPending(redigerStatus)
  const kanRedigere = harTilgang && !vilkaarsvurdering?.resultat && !lagrer
  const aktivitet = tilAktivitet(aktivitetType, aktivitetUtdanning, arbeidsrettetTiltak, aktivitetsperiode)
  const lagretAktivitet = isSuccess(hentAktivitetOgUtfallStatus) ? hentAktivitetOgUtfallStatus.data : null
  const aktivitetErLaast = !!vilkaarsvurdering?.resultat || (!!lagretAktivitet && !redigererAktivitet)
  const kanRedigereAktivitet = kanRedigere && !aktivitetErLaast
  const harUlagredeEndringer =
    !lagretAktivitet ||
    !aktivitet ||
    !erSammeAktivitet(aktivitet, lagretAktivitet.aktivitet) ||
    begrunnelse !== lagretAktivitet.begrunnelse

  const oppdaterUtdanning = (endringer: Partial<AktivitetUtdanning>) => {
    settAktivitetUtdanning((forrige) => ({ ...forrige, ...endringer }))
  }

  const oppdaterArbeidsrettetTiltak = (endringer: Partial<ArbeidsrettetTiltak>) => {
    settArbeidsrettetTiltak((forrige) => ({ ...forrige, ...endringer }))
  }

  const lagreAktivitet = () => {
    if (!kanRedigereAktivitet || !aktivitet) return
    lagreAktivitetKall({ behandlingId: behandling.id, aktivitet, begrunnelse }, (lagret) => {
      settHentAktivitetOgUtfallStatus({ status: 'success', data: lagret })
      settRedigererAktivitet(false)
    })
  }

  const lagreUtfall = () => {
    if (!kanRedigere || !utfall || !vedtaksperiode.fom || harUlagredeEndringer) return
    lagreUtfallKall(
      {
        behandlingId: behandling.id,
        utfall,
        fom: vedtaksperiode.fom,
        tom: utfall === 'INNVILGELSE' ? vedtaksperiode.tom || undefined : undefined,
        begrunnelse: vedtaksperiodeBegrunnelse,
      },
      (lagret) => {
        settHentAktivitetOgUtfallStatus({ status: 'success', data: lagret.vurdering })
        dispatch(oppdaterVirkningstidspunkt(lagret.virkningstidspunkt))
        dispatch(updateVilkaarsvurdering(lagret.vilkaarsvurdering))
        dispatch(
          oppdaterRevurderingInfo(lagret.periode ? { revurderingInfo: lagret.periode, begrunnelse: undefined } : null)
        )
        dispatch(oppdaterBehandlingsstatus(IBehandlingStatus.VILKAARSVURDERT))
      }
    )
  }

  const redigerAktivitet = () => {
    if (!kanRedigere) return
    settRedigererAktivitet(true)
  }

  const nullstillAktivitet = () => {
    if (!kanRedigereAktivitet) return
    settAktivitetType('')
    settAktivitetUtdanning({ skole: '', studium: '', studererMinst50Prosent: '' })
    settArbeidsrettetTiltak({ tiltak: '', omfang: '', aktivitetsplan: '' })
    settAktivitetsperiode(tomPeriode)
    settBegrunnelse('')
  }

  const redigerVurdering = () => {
    if (!harTilgang || lagrer || !vilkaarsvurdering?.resultat) {
      return
    }
    rediger(behandling.id, (oppdatert) => {
      dispatch(updateVilkaarsvurdering(oppdatert))
      dispatch(oppdaterBehandlingsstatus(IBehandlingStatus.OPPRETTET))
    })
  }

  const value: ForlengetOmsContextValue = {
    aktivitetType,
    settAktivitetType,
    utfall,
    settUtfall,
    begrunnelse,
    settBegrunnelse,
    aktivitetsperiode,
    settAktivitetsperiode,
    vedtaksperiode,
    settVedtaksperiode,
    vedtaksperiodeBegrunnelse,
    settVedtaksperiodeBegrunnelse,
    lagreAktivitet,
    lagreAktivitetStatus,
    harLagretAktivitet: !!lagretAktivitet,
    harUlagredeEndringer,
    lagreUtfall,
    lagreUtfallStatus,
    redigerVurdering,
    redigerStatus,
    harTilgang,
    kanRedigere,
    kanRedigereAktivitet,
    aktivitetErLaast,
    redigerAktivitet,
    nullstillAktivitet,
    vilkaarsvurdering,
    kanGaaVidere:
      !!vilkaarsvurdering?.resultat &&
      !manglerPaakrevdVirkningstidspunkt(behandling, vilkaarsvurdering) &&
      virkningstidspunktSamsvarer(vilkaarsvurdering, behandling.virkningstidspunkt?.dato) &&
      !vilkaarsvurdering.isGrunnlagUtdatert &&
      !lagrer,
    aktivitetUtdanning,
    oppdaterUtdanning,
    arbeidsrettetTiltak,
    oppdaterArbeidsrettetTiltak,
  }
  return (
    <ForlengetOmsContext.Provider value={value}>
      {isSuccess(hentAktivitetOgUtfallStatus)
        ? children
        : mapResult(hentAktivitetOgUtfallStatus, {
            initial: <Loader title="Henter aktivitet og utfall" />,
            pending: <Loader title="Henter aktivitet og utfall" />,
            error: (error) => <ApiErrorAlert>Kunne ikke hente aktivitet og utfall: {error.detail}</ApiErrorAlert>,
          })}
    </ForlengetOmsContext.Provider>
  )
}

export const useForlengetOms = () => {
  const context = useContext(ForlengetOmsContext)
  if (!context) throw new Error('useForlengetOms må brukes innenfor ForlengetOmsProvider')
  return context
}
