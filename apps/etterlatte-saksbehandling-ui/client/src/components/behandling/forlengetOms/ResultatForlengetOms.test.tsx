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
  LagretForlengetOmsAktivitet,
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

  function response(aktivitet: ForlengetOmsAktivitet, utfall: 'INNVILGELSE' | 'AVSLAG'): LagretForlengetOmsVurdering {
    const data: LagretForlengetOmsVurdering = {
      vurdering: { behandlingId: behandling.id, aktivitet, begrunnelse: 'Begrunnelse', utfall },
      periode: utfall === 'INNVILGELSE' ? { type: 'FORLENGET_OMS', fom: '2027-01', tom: '2027-06' } : null,
      vilkaarsvurdering: {
        vilkaar: [],
        virkningstidspunkt: '2027-01-01',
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

  function aktivitetResponse(
    aktivitet: ForlengetOmsAktivitet,
    periode: LagretForlengetOmsAktivitet['periode'] = null,
    fom = '2027-01'
  ): LagretForlengetOmsAktivitet {
    return {
      vurdering: { behandlingId: behandling.id, aktivitet, begrunnelse: 'Begrunnelse', utfall: null },
      periode,
      virkningstidspunkt: {
        dato: `${fom}-01`,
        kilde: { type: KildeType.saksbehandler, ident: 'Z123456', tidspunkt: '2026-11-16T12:00:00Z' },
        begrunnelse: 'Fra og med-måneden i vurderingen av aktivitet for forlenget omstillingsstønad.',
        kravdato: null,
      },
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

  async function lagreAktivitet() {
    await act(async () => knapp('Lagre').click())
  }

  async function redigerAktivitet() {
    await act(async () => knapp('Rediger').click())
  }

  async function velgOgLagre(utfall: ForlengetOmsUtfall) {
    const radio = container.querySelector<HTMLInputElement>(`input[value="${utfall}"]`)!
    await act(async () => radio.click())
    await act(async () => knapp('Lagre utfall').click())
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
    const rediger = Array.from(container.querySelectorAll('button')).find(
      (button) => button.textContent === 'Rediger vurdering'
    )!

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

  it('lagrer aktivitet med fra dato som virkningstidspunkt og deretter utfall', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Tiltak',
      omfang: 'DELTID',
      aktivitetsplan: JaNei.NEI,
    }
    const periode = { type: 'FORLENGET_OMS', fom: '2027-03', tom: '2027-06' } as const
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ ok: true, status: 200, data: aktivitetResponse(aktivitet, periode, '2027-03') })
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        data: { ...response(aktivitet, 'INNVILGELSE'), periode },
      })
    await renderAktivitet({ ...response(aktivitet, 'INNVILGELSE').vurdering, utfall: null })
    expect(container.querySelector('#fom')).toBeNull()
    await redigerAktivitet()
    const fra = container.querySelector<HTMLInputElement>('#fom')!
    expect(fra.value).toBe('januar 2027')
    for (const [felt, verdi] of [
      ['fom', 'mars 2027'],
      ['tom', 'juni 2027'],
    ]) {
      const maaned = container.querySelector<HTMLInputElement>(`#${felt}`)!
      await skriv(maaned, verdi)
      await act(async () => maaned.dispatchEvent(new FocusEvent('focusout', { bubbles: true })))
    }

    await velgOgLagre('INNVILGELSE')
    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Lagre vurderingen av aktivitet før utfallet lagres.')

    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet,
      begrunnelse: 'Begrunnelse',
      fom: '2027-03',
      tom: '2027-06',
    })
    expect(store.getState().behandlingReducer.behandling?.virkningstidspunkt?.dato).toBe('2027-03-01')
    expect(store.getState().behandlingReducer.behandling?.revurderinginfo?.revurderingInfo).toEqual(periode)
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
    expect(container.querySelector<HTMLTextAreaElement>('textarea')!.readOnly).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="ARBEIDSRETTET_TILTAK"]')!.disabled).toBe(true)
    expect(knapp('Rediger')).toBeDefined()
    expect(knapp('Lagre')).toBeUndefined()

    await velgOgLagre('INNVILGELSE')

    expect(post).toHaveBeenLastCalledWith('/behandling/behandling-id/forlenget-oms', { utfall: 'INNVILGELSE' })
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.VILKAARSVURDERT)
    expect(container.textContent).toContain('Forlenget OMS innvilges')
    expect(container.textContent).toContain('Rediger vurdering')
    for (const felt of container.querySelectorAll<HTMLInputElement>('input[type="text"]')) {
      expect(felt.readOnly).toBe(true)
    }
  })

  it('lagrer avslag med bare utfallet og viser feil uten aa laase ved mislykket lagring', async () => {
    const aktivitet: ForlengetOmsAktivitet = { type: 'NEI' }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ ok: false, status: 400, detail: 'Kunne ikke lagre' })
    await renderAktivitet(response(aktivitet, 'AVSLAG').vurdering)
    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms', { utfall: 'AVSLAG' })
    expect(container.textContent).toContain('Kunne ikke lagre utfallet: Kunne ikke lagre')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
    expect(knapp('Lagre utfall').disabled).toBe(false)
  })

  it('viser bare fra dato og fjerner en tidligere periode naar bruker ikke er i aktivitet', async () => {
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
    expect(container.querySelector('#fom')).not.toBeNull()
    expect(container.querySelector('#tom')).toBeNull()
    const begrunnelse = container.querySelector('textarea')!
    await skriv(begrunnelse, 'Begrunnelse')
    expect(knapp('Neste').disabled).toBe(true)

    await lagreAktivitet()

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms/aktivitet', {
      aktivitet,
      begrunnelse: 'Begrunnelse',
      fom: '2027-01',
    })
    expect(store.getState().behandlingReducer.behandling?.revurderinginfo).toBeNull()

    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenLastCalledWith('/behandling/behandling-id/forlenget-oms', { utfall: 'AVSLAG' })
    expect(container.textContent).toContain('Forlenget OMS avslås')
    expect(begrunnelse.readOnly).toBe(true)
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
    await skriv(container.querySelector('textarea')!, 'Ulagret begrunnelse')

    await velgOgLagre('AVSLAG')

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Lagre vurderingen av aktivitet før utfallet lagres.')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
  })

  it('krever fra dato ved lagring av aktivitet naar virkningstidspunkt mangler', async () => {
    const post = vi.spyOn(apiClient, 'post')
    store.dispatch(setBehandling({ ...behandling, virkningstidspunkt: null }))
    await renderAktivitet(null)
    await act(async () => container.querySelector<HTMLInputElement>('input[value="NEI"]')!.click())
    await skriv(container.querySelector('textarea')!, 'Begrunnelse')
    expect(container.querySelector<HTMLInputElement>('#fom')!.value).toBe('')

    await lagreAktivitet()

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Velg fra dato. Den blir virkningstidspunktet for revurderingen.')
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
    expect(container.querySelector<HTMLInputElement>('input[value="NEI"]')?.checked).toBe(true)
    const begrunnelse = container.querySelector('textarea')!
    expect(begrunnelse.value).toBe('Begrunnelse')
    expect(begrunnelse.readOnly).toBe(true)

    const rediger = Array.from(container.querySelectorAll('button')).find(
      (button) => button.textContent === 'Rediger vurdering'
    )!
    await act(async () => rediger.click())

    expect(slett).toHaveBeenCalledExactlyOnceWith('/vilkaarsvurdering/resultat/behandling-id')
    expect(begrunnelse.readOnly).toBe(true)
    const neste = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Neste')!
    expect(neste.disabled).toBe(true)

    await act(async () => {
      fullfoer({ ok: false, status: 400, detail: 'Kunne ikke åpne vurderingen' })
    })

    expect(begrunnelse.readOnly).toBe(true)
    expect(store.getState().behandlingReducer.behandling?.vilkaarsvurdering?.resultat).toEqual(
      lagret.vilkaarsvurdering.resultat
    )
    expect(container.textContent).toContain('Kunne ikke åpne vurderingen')

    await act(async () => rediger.click())

    expect(slett).toHaveBeenCalledTimes(2)
    expect(begrunnelse.value).toBe('Begrunnelse')
    expect(begrunnelse.readOnly).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.checked).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.disabled).toBe(false)
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)

    await redigerAktivitet()

    expect(begrunnelse.readOnly).toBe(false)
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
    const aktivitetsvalg = container.querySelector<HTMLInputElement>('input[value="NEI"]')!
    const begrunnelse = container.querySelector('textarea')!
    expect(aktivitetsvalg.disabled).toBe(true)
    expect(begrunnelse.readOnly).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.disabled).toBe(true)
    for (const felt of container.querySelectorAll<HTMLInputElement>('input[type="text"]')) {
      expect(felt.readOnly).toBe(true)
    }

    await act(async () => {
      fullfoer({ ok: false, status: 400, detail: 'Kunne ikke lagre' })
    })

    expect(aktivitetsvalg.disabled).toBe(true)
    expect(begrunnelse.readOnly).toBe(true)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')?.disabled).toBe(false)
    for (const felt of container.querySelectorAll<HTMLInputElement>('input[type="text"]')) {
      expect(felt.readOnly).toBe(true)
    }
    expect(container.textContent).toContain('Kunne ikke lagre')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)
  })

  it('validerer periode ved innvilgelse og lagrer avslag uten periode', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Skole',
      studium: 'Studium',
      studererMinst50Prosent: JaNei.JA,
    }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: true,
      status: 200,
      data: response(aktivitet, 'AVSLAG'),
    })
    await renderAktivitet(response(aktivitet, 'INNVILGELSE').vurdering)
    await velgOgLagre('INNVILGELSE')

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain(
      'Innvilgelse krever til og med-måned. Lagre vurderingen av aktivitet med til dato.'
    )
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)

    await velgOgLagre('AVSLAG')

    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms', { utfall: 'AVSLAG' })
    expect(container.textContent).toContain('Forlenget OMS avslås')
  })

  it('lagrer endrede svar for arbeidsrettet tiltak fra skjemaet', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Nytt tiltak',
      omfang: 'HELTID',
      aktivitetsplan: JaNei.JA,
    }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: true,
      status: 200,
      data: response(aktivitet, 'AVSLAG'),
    })
    await renderAktivitet(
      response(
        { type: 'ARBEIDSRETTET_TILTAK', tiltak: 'Lagret tiltak', omfang: 'DELTID', aktivitetsplan: JaNei.NEI },
        'AVSLAG'
      ).vurdering
    )
    await redigerAktivitet()
    const tiltak = container.querySelector<HTMLInputElement>('input[type="text"]')!
    const begrunnelse = container.querySelector('textarea')!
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
      fom: '2027-01',
    })
    expect(container.textContent).toContain('Fra dato')
    expect(container.textContent).toContain('Til dato')
  })

  it('lagrer endrede utdanningssvar fra skjemaet', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Ny skole',
      studium: 'Nytt studium',
      studererMinst50Prosent: JaNei.NEI,
    }
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      ok: true,
      status: 200,
      data: response(aktivitet, 'AVSLAG'),
    })
    await renderAktivitet(
      response(
        { type: 'UTDANNING', skole: 'Lagret skole', studium: 'Lagret studium', studererMinst50Prosent: JaNei.JA },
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
    const begrunnelse = container.querySelector('textarea')!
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
      fom: '2027-01',
    })
  })

  it('nullstiller alle aktivitetssvar ved avbryt', async () => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Lagret skole',
      studium: 'Lagret studium',
      studererMinst50Prosent: JaNei.JA,
    }
    store.dispatch(
      oppdaterRevurderingInfo({
        revurderingInfo: { type: 'FORLENGET_OMS', fom: '2027-01', tom: '2027-06' },
        begrunnelse: undefined,
      })
    )
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(response(aktivitet, 'AVSLAG').vurdering)
    expect(knapp('Avbryt')).toBeUndefined()

    await redigerAktivitet()
    const avbryt = knapp('Avbryt')
    expect(avbryt.compareDocumentPosition(knapp('Lagre')) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    await act(async () => avbryt.click())

    expect(post).not.toHaveBeenCalled()
    for (const type of ['UTDANNING', 'ARBEIDSRETTET_TILTAK', 'NEI']) {
      expect(container.querySelector<HTMLInputElement>(`input[value="${type}"]`)!.checked).toBe(false)
    }
    expect(container.querySelector('textarea')!.value).toBe('')
    expect(container.querySelector('#fom')).toBeNull()

    await act(async () => container.querySelector<HTMLInputElement>('input[value="UTDANNING"]')!.click())
    for (const felt of container.querySelectorAll<HTMLInputElement>('input[type="text"]')) {
      expect(felt.value).toBe('')
    }
    expect(container.querySelector<HTMLInputElement>('#fom')!.value).toBe('')
    expect(container.querySelector<HTMLInputElement>('#tom')!.value).toBe('')
    expect(container.querySelector<HTMLInputElement>('input[value="JA"]')!.checked).toBe(false)
  })

  it('viser begrunnelse uten at aktivitetssvar er valgt', async () => {
    await renderAktivitet(null)
    const begrunnelse = container.querySelector('textarea')!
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
    expect(container.querySelector('textarea')!.value).toBe('Selvstendig begrunnelse')
    expect(
      Array.from(container.querySelectorAll('label')).filter((label) => label.textContent === 'Begrunnelse')
    ).toHaveLength(1)
  })

  it('tillater valg av utfall foer aktivitet og viser manglende svar ved lagring', async () => {
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(null)
    const lagre = knapp('Lagre')
    expect(lagre.disabled).toBe(false)
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.disabled).toBe(false)

    await act(async () => lagre.click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Velg om bruker tar utdanning eller deltar i arbeidsrettet tiltak.')
    expect(container.textContent).toContain('Oppgi en begrunnelse.')

    await act(async () => knapp('Lagre utfall').click())

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain('Velg om forlenget OMS innvilges eller avslås.')
    expect(container.textContent).toContain('Lagre vurderingen av aktivitet før utfallet lagres.')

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
    const begrunnelse = container.querySelector('textarea')!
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
    expect(container.querySelector('textarea')!.value).toBe('Ulagret begrunnelse')
    expect(container.querySelector<HTMLInputElement>('input[value="AVSLAG"]')!.checked).toBe(true)

    await act(async () => container.querySelector<HTMLInputElement>('input[value="UTDANNING"]')!.click())
    expect(container.querySelector<HTMLInputElement>('input[type="text"]')!.value).toBe('Ulagret skole')
    expect(container.querySelector('textarea')!.value).toBe('Ulagret begrunnelse')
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
    expect(container.querySelector('textarea')!.value).toBe('')
    const lagre = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Lagre')!
    expect(lagre.disabled).toBe(false)
  })

  it.each([
    ['2026-12', 'desember 2026'],
    ['2027-02', 'februar 2027'],
  ])('henter fra dato fra virkningstidspunktet og ikke fra lagret periode: %s', async (dato, visning) => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'UTDANNING',
      skole: 'Skole',
      studium: 'Studium',
      studererMinst50Prosent: JaNei.JA,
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
    await redigerAktivitet()

    const fra = container.querySelector<HTMLInputElement>('#fom')!
    expect(fra.readOnly).toBe(false)
    expect(fra.value).toBe(visning)
    expect(container.querySelector<HTMLInputElement>('#tom')!.value).toBe('juni 2027')
  })

  it.each([
    { felt: 'fom', verdi: '', melding: 'Velg fra dato. Den blir virkningstidspunktet for revurderingen.' },
    { felt: 'tom', verdi: 'desember 2026', melding: 'Til og med-måneden må være lik eller etter fra og med-måneden.' },
  ])('validerer en endret periode ved lagring av aktivitet: $felt $verdi', async ({ felt, verdi, melding }) => {
    const aktivitet: ForlengetOmsAktivitet = {
      type: 'ARBEIDSRETTET_TILTAK',
      tiltak: 'Tiltak',
      omfang: 'HELTID',
      aktivitetsplan: JaNei.JA,
    }
    store.dispatch(
      oppdaterRevurderingInfo({
        revurderingInfo: { type: 'FORLENGET_OMS', fom: '2027-01', tom: '2027-06' },
        begrunnelse: undefined,
      })
    )
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet(response(aktivitet, 'INNVILGELSE').vurdering)
    await redigerAktivitet()
    const maaned = container.querySelector<HTMLInputElement>(`#${felt}`)!
    await act(async () => {
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(maaned, verdi)
      maaned.dispatchEvent(new Event('input', { bubbles: true }))
      maaned.dispatchEvent(new FocusEvent('focusout', { bubbles: true }))
    })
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
    const lagre = knapp('Lagre')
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

    const begrunnelse = container.querySelector('textarea')!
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
      aktivitet: { type: 'UTDANNING', skole: 'Svar', studium: 'Svar', studererMinst50Prosent: JaNei.JA },
      begrunnelse: 'Begrunnelse',
      fom: '2027-01',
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
    const lagre = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Lagre')!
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
    const lagre = Array.from(container.querySelectorAll('button')).find((button) => button.textContent === 'Lagre')!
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
    expect(post).toHaveBeenCalledExactlyOnceWith('/behandling/behandling-id/forlenget-oms', {
      utfall: 'INNVILGELSE',
    })
    expect(container.textContent).toContain('Kunne ikke lagre utfallet: Ugyldig innvilgelse')
    expect(store.getState().behandlingReducer.behandling?.status).toBe(IBehandlingStatus.OPPRETTET)

    await velgOgLagre('AVSLAG')
    expect(post).toHaveBeenNthCalledWith(2, '/behandling/behandling-id/forlenget-oms', { utfall: 'AVSLAG' })
  })

  it('blokkerer innvilgelse uten til dato naar aktivitet er nei', async () => {
    const aktivitet: ForlengetOmsAktivitet = { type: 'NEI' }
    const post = vi.spyOn(apiClient, 'post')
    await renderAktivitet({ ...response(aktivitet, 'AVSLAG').vurdering, utfall: null })

    await velgOgLagre('INNVILGELSE')

    expect(post).not.toHaveBeenCalled()
    expect(container.textContent).toContain(
      'Innvilgelse krever til og med-måned. Lagre vurderingen av aktivitet med til dato.'
    )
  })
})
