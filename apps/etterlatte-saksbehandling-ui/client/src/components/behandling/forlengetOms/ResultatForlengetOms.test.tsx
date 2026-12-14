// @vitest-environment jsdom

import { act, ReactNode, useContext } from 'react'
import { createRoot, Root } from 'react-dom/client'
import { Provider, useSelector } from 'react-redux'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { apiClient, ApiError, ApiResponse } from '~shared/api/apiClient'
import { BehandlingRouteContext } from '~components/behandling/BehandlingRoutes'
import {
  AktivitetOgUtfall,
  ForlengetOmsAktivitet,
  ForlengetOmsUtfall,
  LagretForlengetOmsVurdering,
} from '~shared/api/forlengetOms'
import { VilkaarsvurderingResultat } from '~shared/api/vilkaarsvurdering'
import { IBehandlingStatus, IBehandlingsType, Opprinnelse, Vedtaksloesning } from '~shared/types/IDetaljertBehandling'
import { KildeType } from '~shared/types/kilde'
import { Revurderingaarsak } from '~shared/types/Revurderingaarsak'
import { SakType } from '~shared/types/sak'
import { JaNei } from '~shared/types/ISvar'
import { store } from '~store/Store'
import {
  IBehandlingReducer,
  oppdaterRevurderingInfo,
  resetBehandling,
  setBehandling,
  updateVilkaarsvurdering,
} from '~store/reducers/BehandlingReducer'
import { ForlengetOmsAktivitet as ForlengetOmsAktivitetSide } from './ForlengetOmsAktivitet'

vi.mock('~components/behandling/handlinger/BehandlingHandlingKnapper', () => ({
  BehandlingHandlingKnapper: ({ children }: { children: ReactNode }) => <>{children}</>,
}))

vi.mock('~components/behandling/useInnloggetSaksbehandler', () => ({
  useInnloggetSaksbehandler: () => ({ skriveEnheter: ['4808'] }),
}))

vi.mock('~components/person/usePersonopplysninger', () => ({
  usePersonopplysningerOmsAvdoede: () => undefined,
}))

const behandling: IBehandlingReducer = {
  id: 'behandling-id',
  sakId: 1,
  sakType: SakType.OMSTILLINGSSTOENAD,
  sakEnhetId: '4808',
  relatertBehandlingId: null,
  kommerBarnetTilgode: null,
  virkningstidspunkt: {
    dato: '2027-01-01',
    kilde: { type: KildeType.saksbehandler, ident: 'Z123456', tidspunkt: '2026-11-16T12:00:00Z' },
    begrunnelse: 'Forlengelse',
    kravdato: null,
  },
  utlandstilknytning: null,
  boddEllerArbeidetUtlandet: null,
  status: IBehandlingStatus.OPPRETTET,
  hendelser: [],
  behandlingType: IBehandlingsType.REVURDERING,
  revurderingsaarsak: Revurderingaarsak.FORLENGET_OMS,
  revurderinginfo: null,
  begrunnelse: null,
  kilde: Vedtaksloesning.GJENNY,
  sendeBrev: true,
  viderefoertOpphoer: null,
  tidligereFamiliepleier: null,
  erSluttbehandling: false,
  opprinnelse: Opprinnelse.SAKSBEHANDLER,
  vilkaarsvurdering: { vilkaar: [], virkningstidspunkt: '2027-01-01', isYrkesskade: false },
}

const alleUtfall: ForlengetOmsUtfall[] = ['INNVILGELSE', 'AVSLAG']
const avslagRequest = { utfall: 'AVSLAG', fom: '2027-01', begrunnelse: 'Vedtaksperiode' }
const innvilgelseRequest = { utfall: 'INNVILGELSE', fom: '2027-01', tom: '2027-06', begrunnelse: 'Vedtaksperiode' }
const aktivitetsperiode = { fom: '2026-08', tom: '2027-06' }
const ikkeVedtaksperiode = 'input[type="text"]:not([id^="vedtaksperiode"])'
const vedtaksperiodeBegrunnelseSelector = '#vedtaksperiode-begrunnelse'
const aktivitetBegrunnelseSelector = 'textarea:not(#vedtaksperiode-begrunnelse)'

describe('Lagre vurdering av aktivitet', () => {
  let container: HTMLDivElement
  let root: Root
  const nesteSteg = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
    nesteSteg.mockReset()
    store.dispatch(resetBehandling())
    store.dispatch(setBehandling(behandling))
    container = document.createElement('div')
    document.body.appendChild(container)
    root = createRoot(container)
  })

  afterEach(async () => {
    await act(async () => root.unmount())
    container.remove()
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  async function renderAktivitet(aktivitetOgUtfall: AktivitetOgUtfall | null) {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ ok: true, status: 200, data: aktivitetOgUtfall })
    function AktivitetSide() {
      const oppdatertBehandling = useSelector(() => store.getState().behandlingReducer.behandling)
      const routes = useContext(BehandlingRouteContext)
      return (
        <BehandlingRouteContext.Provider value={{ ...routes, next: nesteSteg }}>
          <ForlengetOmsAktivitetSide behandling={oppdatertBehandling!} />
        </BehandlingRouteContext.Provider>
      )
    }
    await act(async () => {
      root.render(
        <Provider store={store}>
          <MemoryRouter>
            <AktivitetSide />
          </MemoryRouter>
        </Provider>
      )
    })
    return get
  }

  function response(
    aktivitet: ForlengetOmsAktivitet,
    utfall: 'INNVILGELSE' | 'AVSLAG',
    fom = '2027-01'
  ): LagretForlengetOmsVurdering {
    const data: LagretForlengetOmsVurdering = {
      vurdering: {
        behandlingId: behandling.id,
        aktivitet,
        begrunnelse: 'Begrunnelse',
        utfall,
        vedtaksperiodeBegrunnelse: 'Vedtaksperiode',
      },
      periode: utfall === 'INNVILGELSE' ? { type: 'FORLENGET_OMS', fom, tom: '2027-06' } : null,
      virkningstidspunkt: {
        dato: `${fom}-01`,
        kilde: { type: KildeType.saksbehandler, ident: 'Z123456', tidspunkt: '2026-11-16T12:00:00Z' },
        begrunnelse: 'Fra og med-måneden i vedtaksperioden for forlenget omstillingsstønad.',
        kravdato: null,
      },
      vilkaarsvurdering: {
        vilkaar: [],
        virkningstidspunkt: `${fom}-01`,
        isYrkesskade: false,
        resultat: {
          utfall: utfall === 'INNVILGELSE' ? VilkaarsvurderingResultat.OPPFYLT : VilkaarsvurderingResultat.IKKE_OPPFYLT,
          saksbehandler: 'Z123456',
          tidspunkt: new Date('2026-11-16T12:00:00Z'),
          kommentar: 'Begrunnelse',
        },
      },
    }
    return JSON.parse(JSON.stringify(data))
  }

  function aktivitetResponse(aktivitet: ForlengetOmsAktivitet): AktivitetOgUtfall {
    return {
      behandlingId: behandling.id,
      aktivitet,
      begrunnelse: 'Begrunnelse',
      utfall: null,
      vedtaksperiodeBegrunnelse: null,
    }
  }

  function knapp(tekst: string) {
    return Array.from(container.querySelectorAll('button')).find((button) => button.textContent === tekst)!
  }

  async function skriv(felt: HTMLInputElement | HTMLTextAreaElement, verdi: string) {
    const prototype = felt instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype
    await act(async () => {
      Object.getOwnPropertyDescriptor(prototype, 'value')!.set!.call(felt, verdi)
      felt.dispatchEvent(new Event('input', { bubbles: true }))
    })
  }

  async function settMaaned(id: string, verdi: string) {
    const maaned = container.querySelector<HTMLInputElement>(`#${id}`)!
    await skriv(maaned, verdi)
    await act(async () => maaned.dispatchEvent(new FocusEvent('focusout', { bubbles: true })))
  }

  function vedtaksperiodeBegrunnelse() {
    return container.querySelector<HTMLTextAreaElement>(vedtaksperiodeBegrunnelseSelector)!
  }

  function lagreAktivitetKnapp() {
    return knapp('Avbryt')?.nextElementSibling as HTMLButtonElement | undefined
  }

  function lagreUtfallKnapp() {
    return Array.from(container.querySelectorAll('button'))
      .filter((button) => button.textContent === 'Lagre')
      .find((button) => button !== lagreAktivitetKnapp())
  }

  async function lagreAktivitet() {
    await act(async () => lagreAktivitetKnapp()!.click())
  }

  async function redigerAktivitet() {
    await act(async () => knapp('Rediger').click())
  }

  function utfallsvalg(utfall: ForlengetOmsUtfall) {
    return container.querySelector<HTMLInputElement>(`input[value="${utfall}"]`)!
  }

  function forventAktivitetssvar(...svar: string[]) {
    const overskrift = Array.from(container.querySelectorAll('h2')).find(
      (heading) => heading.textContent === 'Vurdering av forlengelse av omstillingsstønad'
    )!
    const aktivitet = overskrift.parentElement!
    expect(aktivitet.querySelector('input, textarea')).toBeNull()
    const avsnitt = Array.from(aktivitet.querySelectorAll('p')).map((element) => element.textContent)
    expect(avsnitt).toContain('Tar bruker utdanning eller deltar i arbeidsrettet tiltak?')
    for (const verdi of svar) {
      expect(avsnitt).toContain(verdi)
    }
  }

  async function velgUtfall(utfall: ForlengetOmsUtfall) {
    await act(async () => utfallsvalg(utfall).click())
  }

  async function velgOgLagre(utfall: ForlengetOmsUtfall) {
    await velgUtfall(utfall)
    const tom = container.querySelector<HTMLInputElement>('#vedtaksperiode-tom')
    if (tom && !tom.value && !tom.readOnly) await settMaaned('vedtaksperiode-tom', 'juni 2027')
    const begrunnelse = vedtaksperiodeBegrunnelse()
    if (!begrunnelse.value && !begrunnelse.readOnly) await skriv(begrunnelse, 'Vedtaksperiode')
    await act(async () => lagreUtfallKnapp()!.click())
  }

  it('oppretter vedtak ved avslag og venter paa svar foer neste steg', async () => {
    const lagret = response({ type: 'NEI' }, 'AVSLAG')
    store.dispatch(
      setBehandling({
        ...behandling,
        status: IBehandlingStatus.VILKAARSVURDERT,
      })
    )
    store.dispatch(updateVilkaarsvurdering(lagret.vilkaarsvurdering))
    let fullfoer!: (response: ApiResponse<unknown>) => void
    const post = vi.spyOn(apiClient, 'post').mockImplementationOnce(
      () =>
        new Promise<ApiResponse<unknown>>((resolve) => {
          fullfoer = resolve
        })
    )
    await renderAktivitet(lagret.vurdering)
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!
    const rediger = knapp('Rediger')

    await act(async () => neste.click())

    expect(post).toHaveBeenCalledExactlyOnceWith('/vedtak/behandling-id/upsert', {})
    expect(nesteSteg).not.toHaveBeenCalled()
    expect(neste.disabled).toBe(true)
    expect(rediger.disabled).toBe(true)

    await act(async () => neste.click())
    expect(post).toHaveBeenCalledTimes(1)

    await act(async () => fullfoer({ ok: true, status: 200, data: {} }))

    expect(nesteSteg).toHaveBeenCalledExactlyOnceWith()
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.VILKAARSVURDERT)
  })

  it('viser vedtaksfeil uten aa gaa videre og tillater nytt forsoek', async () => {
    const lagret = response({ type: 'NEI' }, 'AVSLAG')
    store.dispatch(
      setBehandling({
        ...behandling,
        status: IBehandlingStatus.VILKAARSVURDERT,
      })
    )
    store.dispatch(updateVilkaarsvurdering(lagret.vilkaarsvurdering))
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ ok: false, status: 400, detail: 'Kunne ikke lagre vedtak' })
      .mockResolvedValue({ ok: true, status: 200, data: {} })
    await renderAktivitet(lagret.vurdering)
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!

    await act(async () => neste.click())

    expect(post).toHaveBeenCalledExactlyOnceWith('/vedtak/behandling-id/upsert', {})
    expect(nesteSteg).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Kunne ikke opprette eller oppdatere vedtak: Kunne ikke lagre vedtak')
    expect(neste.disabled).toBe(false)
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.VILKAARSVURDERT)

    await act(async () => neste.click())

    expect(post).toHaveBeenCalledTimes(2)
    expect(nesteSteg).toHaveBeenCalledExactlyOnceWith()
    expect(container.textContent).not.toContain('Kunne ikke opprette eller oppdatere vedtak')
  })

  it('gaar videre ved innvilgelse uten aa opprette vedtak paa aktivitetssiden', async () => {
    const lagret = response(
      { type: 'UTDANNING', skole: 'Skole', studium: 'Studium', studererMinst50Prosent: JaNei.JA },
      'INNVILGELSE'
    )
    store.dispatch(
      setBehandling({
        ...behandling,
        status: IBehandlingStatus.VILKAARSVURDERT,
      })
    )
    store.dispatch(updateVilkaarsvurdering(lagret.vilkaarsvurdering))
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(lagret.vurdering)
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!

    await act(async () => neste.click())

    expect(post).not.toHaveBeenCalled()
    expect(nesteSteg).toHaveBeenCalledExactlyOnceWith()
  })

  it('lagrer aktivitetsperioden med aktiviteten og vedtaksperioden med utfallet', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Tiltak',
      omfang: 'DELTID',
      aktivitetsplan: JaNei.NEI,
      fom: '2027-03',
      tom: '2027-06',
    }
    const periode = { type: 'FORLENGET_OMS', fom: '2027-03', tom: '2027-09' } as const
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ ok: true, status: 200, data: aktivitetResponse(aktivitet) })
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        data: { ...response(aktivitet, 'INNVILGELSE', '2027-03'), periode },
      })
    await renderAktivitet({
      ...response({ ...aktivitet, ...aktivitetsperiode }, 'INNVILGELSE').vurdering,
      utfall: null,
      vedtaksperiodeBegrunnelse: null,
    })
    forventAktivitetssvar('08.2026')
    await redigerAktivitet()
    await velgUtfall('INNVILGELSE')
    expect(container.querySelector<HTMLInputElement>('#aktivitet-fom')!.value).toBe('august 2026')
    expect(container.querySelector<HTMLInputElement>('#vedtaksperiode-fom')!.value).toBe('januar 2027')
    await settMaaned('aktivitet-fom', 'mars 2027')
    await settMaaned('aktivitet-tom', 'juni 2027')
    await settMaaned('vedtaksperiode-fom', 'mars 2027')
    await settMaaned('vedtaksperiode-tom', 'september 2027')

    await velgOgLagre('INNVILGELSE')
    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Lagre vurderingen av aktivitet før utfallet lagres.')

    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet,
      begrunnelse: 'Begrunnelse',
    })
    expect(store.getState().behandlingReducer.behandling?.virkningstidspunkt?.dato).toBe('2027-01-01')
    expect(store.getState().behandlingReducer.behandling?.revurderinginfo).toBeNull()
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
    forventAktivitetssvar('Ja, bruker deltar i arbeidsrettet tiltak', 'Begrunnelse')
    expect(knapp('Rediger')).toBeDefined()
    expect(lagreAktivitetKnapp()).toBeUndefined()

    await velgOgLagre('INNVILGELSE')

    expect(post).toHaveBeenLastCalledWith('/behandling/behandling-id/forlenget-oms', {
      utfall: 'INNVILGELSE',
      fom: '2027-03',
      tom: '2027-09',
      begrunnelse: 'Vedtaksperiode',
    })
    expect(store.getState().behandlingReducer.behandling?.virkningstidspunkt?.dato).toBe('2027-03-01')
    expect(store.getState().behandlingReducer.behandling?.revurderinginfo?.revurderingInfo).toEqual(periode)
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.VILKAARSVURDERT)
    expect(utfallsvalg('INNVILGELSE').checked).toBe(true)
    expect(utfallsvalg('INNVILGELSE').disabled).toBe(true)
    expect(knapp('Rediger')).toBeDefined()
    for (const felt of container.querySelectorAll<HTMLInputElement>('input[type="text"]')) {
      expect(felt.readOnly).toBe(true)
    }
    expect(vedtaksperiodeBegrunnelse().readOnly).toBe(true)
    forventAktivitetssvar()
  })

  it('lagrer avslag uten til dato og viser feil uten aa laase ved mislykket lagring', async () => {
    const aktivitet: ForlengetOmsAktivitet = { type: 'NEI' }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ ok: false, status: 400, detail: 'Kunne ikke lagre' })
    await renderAktivitet(response(aktivitet, 'AVSLAG').vurdering)
    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms', avslagRequest)
    expect(container.querySelector('#vedtaksperiode-tom')).toBeNull()
    expect(container.textContent).toContain('Kunne ikke lagre utfallet: Kunne ikke lagre')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
    expect(lagreUtfallKnapp()!.disabled).toBe(false)
  })

  it('viser ikke aktivitetsperiode naar bruker ikke er i aktivitet og fjerner periode ved avslag', async () => {
    const aktivitet: ForlengetOmsAktivitet = { type: 'NEI' }
    const behandlingMedPeriode: IBehandlingReducer = {
      ...behandling,
      revurderinginfo: {
        revurderingInfo: { type: 'FORLENGET_OMS', fom: '2027-01', tom: '2027-06' },
        begrunnelse: undefined,
      },
    }
    store.dispatch(setBehandling(behandlingMedPeriode))
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ ok: true, status: 200, data: aktivitetResponse(aktivitet) })
      .mockResolvedValueOnce({ ok: true, status: 200, data: response(aktivitet, 'AVSLAG') })
    await renderAktivitet(null)
    await act(async () => container.querySelector<HTMLInputElement>('input[value="NEI"]')!.click())
    expect(container.querySelector('#aktivitet-fom')).toBeNull()
    expect(container.querySelector('#aktivitet-tom')).toBeNull()
    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    await skriv(begrunnelse, 'Begrunnelse')
    expect(knapp('Neste').disabled).toBe(true)

    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet,
      begrunnelse: 'Begrunnelse',
    })
    expect(store.getState().behandlingReducer.behandling?.revurderinginfo).toEqual(behandlingMedPeriode.revurderinginfo)

    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenLastCalledWith('/behandling/behandling-id/forlenget-oms', avslagRequest)
    expect(store.getState().behandlingReducer.behandling?.revurderinginfo).toBeNull()
    expect(utfallsvalg('AVSLAG').checked).toBe(true)
    expect(utfallsvalg('AVSLAG').disabled).toBe(true)
    forventAktivitetssvar('Nei', 'Begrunnelse')
    expect(knapp('Neste').disabled).toBe(false)
  })

  it.each([
    { virkningstidspunkt: '2026-12-01', isGrunnlagUtdatert: false },
    { virkningstidspunkt: '2027-01-01', isGrunnlagUtdatert: true },
  ])('varsler og hindrer neste ved utdatert vurdering: %j', async ({ virkningstidspunkt, isGrunnlagUtdatert }) => {
    const lagret = response({ type: 'NEI' }, 'AVSLAG')
    store.dispatch(
      setBehandling({
        ...behandling,
        status: IBehandlingStatus.VILKAARSVURDERT,
      })
    )
    store.dispatch(updateVilkaarsvurdering({ ...lagret.vilkaarsvurdering, virkningstidspunkt, isGrunnlagUtdatert }))
    await renderAktivitet(lagret.vurdering)

    expect(container.textContent?.includes('Virkningstidspunktet er endret siden vilkårene ble vurdert sist.')).toBe(
      !isGrunnlagUtdatert
    )
    expect(
      container.textContent?.includes('OBS! Grunnlaget for vilkårsvurderingen har blitt oppdatert siden sist.')
    ).toBe(isGrunnlagUtdatert)
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!
    expect(neste.disabled).toBe(true)
  })

  it.each(alleUtfall)('lagret utfall uten virkningstidspunkt hindrer neste: %s', async (utfall) => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Tiltak',
      omfang: 'DELTID',
      aktivitetsplan: JaNei.NEI,
    }
    const lagret = response(aktivitet, utfall)
    store.dispatch(
      setBehandling({ ...behandling, virkningstidspunkt: null, status: IBehandlingStatus.VILKAARSVURDERT })
    )
    store.dispatch(updateVilkaarsvurdering({ ...lagret.vilkaarsvurdering, virkningstidspunkt: null }))
    await renderAktivitet(lagret.vurdering)

    expect(container.textContent).not.toContain('Virkningstidspunktet er endret siden vilkårene ble vurdert sist.')
    expect(container.textContent).toContain('Utfallet mangler virkningstidspunkt.')
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!
    expect(neste.disabled).toBe(true)
  })

  it('lagrer ikke utfall foer vurderingen av aktivitet er lagret uten endringer', async () => {
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(response({ type: 'NEI' }, 'AVSLAG').vurdering)
    await redigerAktivitet()
    await skriv(container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!, 'Ulagret begrunnelse')

    await velgOgLagre('AVSLAG')

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Lagre vurderingen av aktivitet før utfallet lagres.')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
  })

  it('krever fra dato for vedtaksperioden naar virkningstidspunkt mangler', async () => {
    const post = vi.spyOn(apiClient, 'post')
    store.dispatch(setBehandling({ ...behandling, virkningstidspunkt: null }))
    await renderAktivitet({ ...response({ type: 'NEI' }, 'AVSLAG').vurdering, utfall: null })
    await velgUtfall('AVSLAG')
    expect(container.querySelector<HTMLInputElement>('#vedtaksperiode-fom')!.value).toBe('')

    await act(async () => lagreUtfallKnapp()!.click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain(
      'Velg fra dato for vedtaksperioden. Den blir virkningstidspunktet for revurderingen.'
    )
  })

  it('beholder lagrede svar laast til backend har aapnet vurderingen for redigering', async () => {
    const lagret = response({ type: 'NEI' }, 'AVSLAG')
    lagret.vilkaarsvurdering.resultat!.kommentar = 'Kommentar fra vilkår'
    const lagretBehandling: IBehandlingReducer = {
      ...behandling,
      status: IBehandlingStatus.VILKAARSVURDERT,
      vilkaarsvurdering: lagret.vilkaarsvurdering,
    }
    store.dispatch(setBehandling(lagretBehandling))
    let fullfoer!: (error: ApiError) => void
    const slett = vi
      .spyOn(apiClient, 'delete')
      .mockImplementationOnce(
        () =>
          new Promise<ApiError>((resolve) => {
            fullfoer = resolve
          })
      )
      .mockResolvedValue({
        ok: true,
        status: 200,
        data: { ...lagret.vilkaarsvurdering, resultat: undefined },
      })
    const get = await renderAktivitet(lagret.vurdering)

    expect(get).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms')
    forventAktivitetssvar('Nei', 'Begrunnelse')

    const rediger = knapp('Rediger')
    await act(async () => rediger.click())

    expect(slett).toHaveBeenCalledExactlyOnceWith('/vilkaarsvurdering/resultat/behandling-id')
    forventAktivitetssvar()
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!
    expect(neste.disabled).toBe(true)

    await act(async () => {
      fullfoer({ ok: false, status: 400, detail: 'Kunne ikke åpne vurderingen' })
    })

    forventAktivitetssvar()
    expect(store.getState().behandlingReducer.behandling?.vilkaarsvurdering?.resultat).toEqual(
      lagret.vilkaarsvurdering.resultat
    )
    expect(container.textContent).toContain('Kunne ikke åpne vurderingen')

    await act(async () => rediger.click())

    expect(slett).toHaveBeenCalledTimes(2)
    forventAktivitetssvar('Begrunnelse')
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.checked).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.disabled).toBe(false)
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)

    await redigerAktivitet()

    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    expect(begrunnelse.readOnly).toBe(false)
    expect(begrunnelse.value).toBe('Begrunnelse')
  })

  it.each<ForlengetOmsAktivitet>([
    { type: 'NEI' },
    { type: 'UTDANNING', skole: 'Skole', studium: 'Studium', studererMinst50Prosent: JaNei.JA },
    { type: 'ARBEIDSRETTET_TILTAK', tiltak: 'Tiltak', omfang: 'DELTID', aktivitetsplan: JaNei.NEI },
  ])('holder lagret aktivitet laast og aapner utfall etter feil: $type', async (aktivitet) => {
    let fullfoer!: (error: ApiError) => void
    const post = vi.spyOn(apiClient, 'post').mockImplementationOnce(
      () =>
        new Promise<ApiError>((resolve) => {
          fullfoer = resolve
        })
    )
    await renderAktivitet(response(aktivitet, 'AVSLAG').vurdering)
    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenCalledTimes(1)
    forventAktivitetssvar()
    expect(vedtaksperiodeBegrunnelse().readOnly).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.disabled).toBe(true)
    for (const felt of container.querySelectorAll<HTMLInputElement>('input[type="text"]')) {
      expect(felt.readOnly).toBe(true)
    }

    await act(async () => {
      fullfoer({ ok: false, status: 400, detail: 'Kunne ikke lagre' })
    })

    forventAktivitetssvar()
    expect(vedtaksperiodeBegrunnelse().readOnly).toBe(false)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.disabled).toBe(false)
    expect(container.textContent).toContain('Kunne ikke lagre')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
  })

  it.each(alleUtfall)('viser vedtaksperiode og begrunnelse trinnvis ved %s', async (utfall) => {
    store.dispatch(setBehandling({ ...behandling, virkningstidspunkt: null }))
    await renderAktivitet(aktivitetResponse({ type: 'NEI' }))

    expect(container.querySelector('#vedtaksperiode-fom')).toBeNull()
    expect(container.querySelector('#vedtaksperiode-tom')).toBeNull()
    expect(container.querySelector(vedtaksperiodeBegrunnelseSelector)).toBeNull()

    await velgUtfall(utfall)

    expect(container.querySelector('#vedtaksperiode-fom')).not.toBeNull()
    expect(!!container.querySelector('#vedtaksperiode-tom')).toBe(utfall === 'INNVILGELSE')
    expect(container.querySelector(vedtaksperiodeBegrunnelseSelector)).toBeNull()

    await settMaaned('vedtaksperiode-fom', 'januar 2027')
    if (utfall === 'INNVILGELSE') {
      expect(container.querySelector(vedtaksperiodeBegrunnelseSelector)).toBeNull()
      await settMaaned('vedtaksperiode-tom', 'juni 2027')
    }

    expect(vedtaksperiodeBegrunnelse().value).toBe('')
  })

  it('validerer vedtaksperioden ved innvilgelse og lagrer avslag uten til dato', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Skole',
      studium: 'Studium',
      studererMinst50Prosent: JaNei.JA,
      ...aktivitetsperiode,
    }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: true,
      status: 200,
      data: response(aktivitet, 'AVSLAG'),
    })
    await renderAktivitet({
      ...response(aktivitet, 'INNVILGELSE').vurdering,
      utfall: null,
      vedtaksperiodeBegrunnelse: null,
    })
    await act(async () => container.querySelector<HTMLInputElement>('input[value="INNVILGELSE"]')!.click())
    await act(async () => lagreUtfallKnapp()!.click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Innvilgelse krever til dato for vedtaksperioden.')
    expect(container.textContent).toContain('Oppgi en begrunnelse for vedtaksperioden.')

    await settMaaned('vedtaksperiode-tom', 'desember 2026')
    await act(async () => lagreUtfallKnapp()!.click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Til dato for vedtaksperioden må være lik eller etter fra dato.')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)

    await act(async () => container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.click())
    expect(container.querySelector('#vedtaksperiode-tom')).toBeNull()
    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms', avslagRequest)
    expect(utfallsvalg('AVSLAG').checked).toBe(true)
    expect(utfallsvalg('AVSLAG').disabled).toBe(true)
  })

  it('lagrer endrede svar for arbeidsrettet tiltak fra skjemaet', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Nytt tiltak',
      omfang: 'HELTID',
      aktivitetsplan: JaNei.JA,
      ...aktivitetsperiode,
    }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: true,
      status: 200,
      data: aktivitetResponse(aktivitet),
    })
    await renderAktivitet(
      response(
        {
          type: 'ARBEIDSRETTET_TILTAK',
          tiltak: 'Lagret tiltak',
          omfang: 'DELTID',
          aktivitetsplan: JaNei.NEI,
          ...aktivitetsperiode,
        },
        'AVSLAG'
      ).vurdering
    )
    await redigerAktivitet()
    const tiltak = container.querySelector<HTMLInputElement>('input[type="text"]')!
    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    expect(tiltak.value).toBe('Lagret tiltak')
    expect(begrunnelse.value).toBe('Begrunnelse')
    expect(container.querySelector<HTMLInputElement>('input[value="DELTID"]')!.checked).toBe(true)
    expect(container.querySelectorAll<HTMLInputElement>('input[value="NEI"]')[1].checked).toBe(true)

    await act(async () => {
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(tiltak, aktivitet.tiltak)
      tiltak.dispatchEvent(new Event('input', { bubbles: true }))
      Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')!.set!.call(
        begrunnelse,
        'Oppdatert begrunnelse'
      )
      begrunnelse.dispatchEvent(new Event('input', { bubbles: true }))
    })
    await act(async () => container.querySelector<HTMLInputElement>('input[value="HELTID"]')!.click())
    await act(async () => container.querySelector<HTMLInputElement>('input[value="JA"]')!.click())
    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet,
      begrunnelse: 'Oppdatert begrunnelse',
    })
    forventAktivitetssvar(
      'Ja, bruker deltar i arbeidsrettet tiltak',
      'Nytt tiltak',
      'Heltid',
      'Ja, bruker har en aktivitetsplan',
      '08.2026',
      '06.2027',
      'Oppdatert begrunnelse'
    )
  })

  it('lagrer endrede utdanningssvar fra skjemaet', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Ny skole',
      studium: 'Nytt studium',
      studererMinst50Prosent: JaNei.NEI,
      ...aktivitetsperiode,
    }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: true,
      status: 200,
      data: aktivitetResponse(aktivitet),
    })
    await renderAktivitet(
      response(
        {
          type: 'UTDANNING',
          skole: 'Lagret skole',
          studium: 'Lagret studium',
          studererMinst50Prosent: JaNei.JA,
          ...aktivitetsperiode,
        },
        'AVSLAG'
      ).vurdering
    )
    await redigerAktivitet()
    const [skole, studium] = container.querySelectorAll<HTMLInputElement>('input[type="text"]')
    for (const [felt, verdi] of [
      [skole, aktivitet.skole],
      [studium, aktivitet.studium],
    ] as const) {
      await act(async () => {
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(felt, verdi)
        felt.dispatchEvent(new Event('input', { bubbles: true }))
      })
    }
    await act(async () => container.querySelectorAll<HTMLInputElement>('input[value="NEI"]')[1].click())
    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    await act(async () => {
      Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')!.set!.call(
        begrunnelse,
        'Oppdatert begrunnelse'
      )
      begrunnelse.dispatchEvent(new Event('input', { bubbles: true }))
    })
    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet,
      begrunnelse: 'Oppdatert begrunnelse',
    })
    forventAktivitetssvar(
      'Ja, bruker tar utdanning',
      'Ny skole',
      'Nytt studium',
      'Nei, prosenten er lavere',
      '08.2026',
      '06.2027',
      'Oppdatert begrunnelse'
    )
  })

  it('nullstiller alle aktivitetssvar ved avbryt uten aa endre vedtaksperioden', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Lagret skole',
      studium: 'Lagret studium',
      studererMinst50Prosent: JaNei.JA,
      ...aktivitetsperiode,
    }
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet({ ...response(aktivitet, 'AVSLAG').vurdering, utfall: null })
    expect(knapp('Avbryt')).toBeUndefined()

    await velgUtfall('AVSLAG')
    await redigerAktivitet()
    const avbryt = knapp('Avbryt')
    expect(avbryt.compareDocumentPosition(lagreAktivitetKnapp()!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    await act(async () => avbryt.click())

    expect(post).not.toHaveBeenCalled()
    for (const type of ['UTDANNING', 'ARBEIDSRETTET_TILTAK', 'NEI']) {
      expect(container.querySelector<HTMLInputElement>(`input[value="${type}"]`)!.checked).toBe(false)
    }
    expect(container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!.value).toBe('')
    expect(container.querySelector('#aktivitet-fom')).toBeNull()
    expect(container.querySelector<HTMLInputElement>('#vedtaksperiode-fom')!.value).toBe('januar 2027')
    expect(vedtaksperiodeBegrunnelse().value).toBe('Vedtaksperiode')

    await act(async () => container.querySelector<HTMLInputElement>('input[value="UTDANNING"]')!.click())
    for (const felt of container.querySelectorAll<HTMLInputElement>(ikkeVedtaksperiode)) {
      expect(felt.value).toBe('')
    }
    expect(container.querySelector<HTMLInputElement>('#aktivitet-fom')!.value).toBe('')
    expect(container.querySelector<HTMLInputElement>('#aktivitet-tom')!.value).toBe('')
    expect(container.querySelector<HTMLInputElement>('input[value="JA"]')!.checked).toBe(false)
  })

  it('viser begrunnelse uten at aktivitetssvar er valgt', async () => {
    await renderAktivitet(null)
    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    expect(begrunnelse.readOnly).toBe(false)
    await act(async () => {
      Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')!.set!.call(
        begrunnelse,
        'Selvstendig begrunnelse'
      )
      begrunnelse.dispatchEvent(new Event('input', { bubbles: true }))
    })

    await act(async () => container.querySelector<HTMLInputElement>('input[value="UTDANNING"]')!.click())

    expect(container.querySelector<HTMLInputElement>('input[value="JA"]')!.checked).toBe(false)
    expect(container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!.value).toBe(
      'Selvstendig begrunnelse'
    )
    expect(
      Array.from(container.querySelectorAll('label')).filter((label) => label.textContent === 'Begrunnelse')
    ).toHaveLength(1)
    expect(container.querySelector(vedtaksperiodeBegrunnelseSelector)).toBeNull()
  })

  it('tillater valg av utfall foer aktivitet og viser manglende svar ved lagring', async () => {
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(null)
    const lagre = lagreAktivitetKnapp()!
    expect(lagre.disabled).toBe(false)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.disabled).toBe(false)

    await act(async () => lagre.click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Velg om bruker tar utdanning eller deltar i arbeidsrettet tiltak.')
    expect(container.textContent).toContain('Oppgi en begrunnelse.')

    await act(async () => lagreUtfallKnapp()!.click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Velg om forlenget omstillingsstønad innvilges eller avslås.')
    expect(container.textContent).toContain('Lagre vurderingen av aktivitet før utfallet lagres.')
    expect(container.textContent).toContain('Oppgi en begrunnelse for vedtaksperioden.')

    await act(async () => container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.click())
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.checked).toBe(true)
  })

  it('beholder begrunnelse og ulagrede aktivitetssvar ved aktivitetsbytte', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Lagret skole',
      studium: 'Lagret studium',
      studererMinst50Prosent: JaNei.JA,
    }
    await renderAktivitet(response(aktivitet, 'AVSLAG').vurdering)
    await redigerAktivitet()
    const skole = container.querySelector<HTMLInputElement>('input[type="text"]')!
    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    await act(async () => {
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(skole, 'Ulagret skole')
      skole.dispatchEvent(new Event('input', { bubbles: true }))
      Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')!.set!.call(
        begrunnelse,
        'Ulagret begrunnelse'
      )
      begrunnelse.dispatchEvent(new Event('input', { bubbles: true }))
    })

    await act(async () => container.querySelector<HTMLInputElement>('input[value="ARBEIDSRETTET_TILTAK"]')!.click())
    expect(container.querySelector<HTMLInputElement>('input[type="text"]')!.value).toBe('')
    expect(begrunnelse.value).toBe('Ulagret begrunnelse')
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.checked).toBe(true)

    await act(async () => container.querySelector<HTMLInputElement>('input[value="UTDANNING"]')!.click())
    expect(container.querySelector<HTMLInputElement>('input[type="text"]')!.value).toBe('Ulagret skole')
    expect(begrunnelse.value).toBe('Ulagret begrunnelse')
  })

  it('henter nye svar og nullstiller utkast naar behandling endres', async () => {
    const get = await renderAktivitet(response({ type: 'NEI' }, 'AVSLAG').vurdering)
    get.mockResolvedValueOnce({ ok: true, status: 200, data: null })

    await act(async () => {
      store.dispatch(setBehandling({ ...behandling, id: 'ny-behandling-id' }))
    })

    expect(get).toHaveBeenLastCalledWith('/behandling/ny-behandling-id/forlenget-oms')
    expect(container.querySelector<HTMLInputElement>('input[value="NEI"]')!.checked).toBe(false)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.checked).toBe(false)
    expect(container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!.value).toBe('')
    expect(container.querySelector(vedtaksperiodeBegrunnelseSelector)).toBeNull()
    await velgUtfall('AVSLAG')
    expect(vedtaksperiodeBegrunnelse().value).toBe('')
    const lagre = lagreAktivitetKnapp()!
    expect(lagre.disabled).toBe(false)
  })

  it.each([
    ['2026-12', 'desember 2026'],
    ['2027-02', 'februar 2027'],
  ])('henter vedtaksperiodens fra dato fra virkningstidspunktet: %s', async (dato, visning) => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Skole',
      studium: 'Studium',
      studererMinst50Prosent: JaNei.JA,
      ...aktivitetsperiode,
    }
    store.dispatch(
      setBehandling({
        ...behandling,
        virkningstidspunkt: { ...behandling.virkningstidspunkt!, dato: `${dato}-01` },
        revurderinginfo: {
          revurderingInfo: { type: 'FORLENGET_OMS', fom: '2027-01', tom: '2027-06' },
          begrunnelse: undefined,
        },
      })
    )
    await renderAktivitet({ ...response(aktivitet, 'INNVILGELSE').vurdering, utfall: null })
    await velgUtfall('INNVILGELSE')

    const fra = container.querySelector<HTMLInputElement>('#vedtaksperiode-fom')!
    expect(fra.readOnly).toBe(false)
    expect(fra.value).toBe(visning)
    expect(container.querySelector<HTMLInputElement>('#vedtaksperiode-tom')!.value).toBe('juni 2027')
    expect(vedtaksperiodeBegrunnelse().value).toBe('Vedtaksperiode')
    forventAktivitetssvar('08.2026')
  })

  it.each([
    { felt: 'aktivitet-fom', verdi: '', melding: 'Velg fra dato og til dato for aktiviteten.' },
    { felt: 'aktivitet-tom', verdi: '', melding: 'Velg fra dato og til dato for aktiviteten.' },
    {
      felt: 'aktivitet-tom',
      verdi: 'juli 2026',
      melding: 'Til dato for aktiviteten må være lik eller etter fra dato.',
    },
  ])('validerer aktivitetsperioden ved lagring av aktivitet: $felt $verdi', async ({ felt, verdi, melding }) => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Tiltak',
      omfang: 'HELTID',
      aktivitetsplan: JaNei.JA,
      ...aktivitetsperiode,
    }
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(response(aktivitet, 'INNVILGELSE').vurdering)
    await redigerAktivitet()
    await settMaaned(felt, verdi)
    await lagreAktivitet()

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain(melding)
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
  })

  it('viser backendfeil ved manglende vilkaarsvurdering', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: false,
      status: 400,
      detail: 'Vilkårene må vurderes før vurderingen av aktivitet kan lagres.',
    })
    await renderAktivitet(null)
    await act(async () => container.querySelector<HTMLInputElement>('input[value="UTDANNING"]')!.click())
    const lagre = lagreAktivitetKnapp()!
    expect(lagre.disabled).toBe(false)

    const [skole, studium] = container.querySelectorAll<HTMLInputElement>('input[type="text"]')
    for (const felt of [skole, studium]) {
      await act(async () => {
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(felt, 'Svar')
        felt.dispatchEvent(new Event('input', { bubbles: true }))
      })
      expect(lagre.disabled).toBe(false)
    }
    await act(async () => container.querySelector<HTMLInputElement>('input[value="JA"]')!.click())
    expect(lagre.disabled).toBe(false)
    await settMaaned('aktivitet-fom', 'august 2026')
    await settMaaned('aktivitet-tom', 'juni 2027')

    const begrunnelse = container.querySelector<HTMLTextAreaElement>(aktivitetBegrunnelseSelector)!
    for (const tekst of [' ', 'Begrunnelse']) {
      await act(async () => {
        Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')!.set!.call(begrunnelse, tekst)
        begrunnelse.dispatchEvent(new Event('input', { bubbles: true }))
      })
      expect(lagre.disabled).toBe(false)
    }
    await act(async () => {
      store.dispatch(updateVilkaarsvurdering(undefined))
    })
    expect(lagre.disabled).toBe(false)

    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet: {
        type: 'UTDANNING',
        skole: 'Svar',
        studium: 'Svar',
        studererMinst50Prosent: JaNei.JA,
        ...aktivitetsperiode,
      },
      begrunnelse: 'Begrunnelse',
    })
    expect(container.textContent).toContain(
      'Kunne ikke lagre vurderingen av aktivitet: Vilkårene må vurderes før vurderingen av aktivitet kan lagres.'
    )
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!
    expect(neste.disabled).toBe(true)
  })

  it.each([
    { type: 'UTDANNING', melding: 'Fyll ut skole, studium og om bruker studerer minst 50 prosent.' },
    { type: 'ARBEIDSRETTET_TILTAK', melding: 'Fyll ut tiltak, omfang og om bruker har en aktivitetsplan.' },
  ])('validerer ubesvarte aktivitetsspoersmaal ved lagring: $type', async ({ type, melding }) => {
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(null)
    await act(async () => container.querySelector<HTMLInputElement>(`input[value="${type}"]`)!.click())

    await lagreAktivitet()

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain(melding)
    expect(container.textContent).toContain('Velg fra dato og til dato for aktiviteten.')
  })

  it('validerer ufullstendige tiltakssvar ved lagring', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: ' ',
      omfang: 'DELTID',
      aktivitetsplan: JaNei.NEI,
    }
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(response(aktivitet, 'AVSLAG').vurdering)
    await redigerAktivitet()
    const lagre = lagreAktivitetKnapp()!
    expect(lagre.disabled).toBe(false)

    await lagreAktivitet()

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Fyll ut tiltak, omfang og om bruker har en aktivitetsplan.')
    expect(lagre.disabled).toBe(false)
  })

  it.each<ForlengetOmsAktivitet>([
    { type: 'ARBEIDSRETTET_TILTAK', tiltak: 'Tiltak', omfang: 'DELTID', aktivitetsplan: JaNei.NEI },
    { type: 'NEI' },
  ])('viser valideringsfeil uten aa deaktivere lagre ved manglende begrunnelse: $type', async (aktivitet) => {
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet({ ...response(aktivitet, 'AVSLAG').vurdering, begrunnelse: ' ' })
    await redigerAktivitet()
    const lagre = lagreAktivitetKnapp()!
    expect(lagre.disabled).toBe(false)
    await lagreAktivitet()

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Oppgi en begrunnelse.')
  })

  it('viser backendfeil ved ugyldig innvilgelse og lagrer deretter avslag', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Skole',
      studium: 'Studium',
      studererMinst50Prosent: JaNei.NEI,
    }
    const lagret = response(aktivitet, 'AVSLAG')
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ ok: false, status: 400, detail: 'Ugyldig innvilgelse' })
      .mockResolvedValue({ ok: true, status: 200, data: lagret })
    store.dispatch(
      oppdaterRevurderingInfo({
        revurderingInfo: { type: 'FORLENGET_OMS', fom: '2027-01', tom: '2027-06' },
        begrunnelse: undefined,
      })
    )
    await renderAktivitet({ ...lagret.vurdering, utfall: null })

    await velgOgLagre('INNVILGELSE')
    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms', innvilgelseRequest)
    expect(container.textContent).toContain('Kunne ikke lagre utfallet: Ugyldig innvilgelse')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)

    await velgOgLagre('AVSLAG')
    expect(post).toHaveBeenNthCalledWith(2, '/behandling/behandling-id/forlenget-oms', avslagRequest)
  })

  it.each(alleUtfall)('viser lagret vedtaksperiode skrivebeskyttet etter lagret utfall: %s', async (utfall) => {
    const lagret = response({ type: 'NEI' }, utfall)
    store.dispatch(
      setBehandling({
        ...behandling,
        status: IBehandlingStatus.VILKAARSVURDERT,
        revurderinginfo: lagret.periode ? { revurderingInfo: lagret.periode, begrunnelse: undefined } : null,
      })
    )
    store.dispatch(updateVilkaarsvurdering(lagret.vilkaarsvurdering))
    await renderAktivitet(lagret.vurdering)

    const fra = container.querySelector<HTMLInputElement>('#vedtaksperiode-fom')!
    expect(fra.readOnly).toBe(true)
    expect(fra.value).toBe('01.2027')
    const til = container.querySelector<HTMLInputElement>('#vedtaksperiode-tom')
    if (utfall === 'INNVILGELSE') {
      expect(til!.readOnly).toBe(true)
      expect(til!.value).toBe('06.2027')
    } else {
      expect(til).toBeNull()
    }
    expect(vedtaksperiodeBegrunnelse().value).toBe('Vedtaksperiode')
    expect(vedtaksperiodeBegrunnelse().readOnly).toBe(true)
    expect(lagreUtfallKnapp()).toBeUndefined()
    expect(
      vedtaksperiodeBegrunnelse().compareDocumentPosition(knapp('Rediger')) & Node.DOCUMENT_POSITION_FOLLOWING
    ).toBeTruthy()
  })
})
