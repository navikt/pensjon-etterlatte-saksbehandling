// @vitest-environment jsdom

import { act } from 'react'
import { createRoot, Root } from 'react-dom/client'
import { Provider } from 'react-redux'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SakMedBehandlinger } from '~components/person/typer'
import { apiClient } from '~shared/api/apiClient'
import { Result } from '~shared/api/apiUtils'
import { Beskrivelse } from '~shared/api/kodeverk'
import { Journalpost, Journalposter, Journalposttype, Journalstatus } from '~shared/types/Journalpost'
import { SakType } from '~shared/types/sak'
import { store } from '~store/Store'
import { Dokumentliste } from './Dokumentliste'
import { DokumentRad } from './DokumentRad'

vi.mock('./DokumentRad', () => ({
  DokumentRad: vi.fn(({ dokument }: { dokument: Journalpost }) => (
    <tr>
      <td>{dokument.tittel}</td>
    </tr>
  )),
}))

vi.mock('./OpprettOppgaveTilJournalpost', () => ({
  OpprettOppgaveTilJournalpost: () => null,
}))

const fnr = '12345678901'
const standardtemaer = ['EYB', 'EYO', 'PEN']

const arkivtemaer: Beskrivelse[] = [
  { term: 'YRK', tekst: 'Yrkesskade' },
  { term: 'EYO', tekst: 'Omstillingsstønad' },
  { term: 'SYM', tekst: 'Sykmelding' },
  { term: 'DAG', tekst: 'Dagpenger' },
  { term: 'EYB', tekst: 'Barnepensjon' },
  { term: 'PEN', tekst: 'Pensjon' },
  { term: 'AAP', tekst: 'Arbeidsavklaringspenger' },
]

const journalpost = (tema: string, saksbehandlerHarTilgang = true): Journalpost => ({
  journalpostId: `journalpost-${tema}`,
  tittel: `Dokument ${tema}`,
  tema,
  journalposttype: Journalposttype.I,
  journalstatus: Journalstatus.JOURNALFOERT,
  dokumenter: [
    {
      dokumentInfoId: `dokument-${tema}`,
      tittel: `Dokument ${tema}`,
      dokumentvarianter: [{ variantformat: 'ARKIV', saksbehandlerHarTilgang }],
    },
  ],
  bruker: { id: fnr },
  avsenderMottaker: { navn: 'Avsender' },
  kanal: 'NAV_NO',
  datoOpprettet: '2026-12-01',
  relevanteDatoer: [],
})

const dokumenter: Journalposter = {
  journalposter: [journalpost('EYO'), journalpost('EYB'), journalpost('PEN', false)],
  sideInfo: { sluttpeker: 'neste-side', finnesNesteSide: true, antall: 3, totaltAntall: 4 },
}

describe('Dokumentliste', () => {
  let container: HTMLDivElement
  let root: Root

  beforeEach(() => {
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
    vi.spyOn(apiClient, 'post').mockResolvedValue({ ok: true, status: 200, data: dokumenter })
    vi.spyOn(apiClient, 'get').mockResolvedValue({ ok: true, status: 200, data: arkivtemaer })
    container = document.createElement('div')
    document.body.appendChild(container)
    root = createRoot(container)
  })

  afterEach(async () => {
    await act(async () => root.unmount())
    container.remove()
    vi.restoreAllMocks()
    vi.clearAllMocks()
    vi.unstubAllGlobals()
  })

  async function render(enhet: string, sakType: SakType) {
    const sakResult: Result<SakMedBehandlinger> = {
      status: 'success',
      data: { sak: { id: 1, ident: fnr, enhet, sakType }, behandlinger: [] },
    }

    await act(async () => {
      root.render(
        <Provider store={store}>
          <Dokumentliste fnr={fnr} sakResult={sakResult} />
        </Provider>
      )
    })
  }

  async function aapneTemafilter() {
    const tema = container.querySelector<HTMLInputElement>('input[role="combobox"]')!
    await act(async () => {
      tema.focus()
      tema.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }))
    })
    return document.getElementById(tema.getAttribute('aria-controls')!)!
  }

  async function velgTema(tekst: string) {
    const liste = await aapneTemafilter()
    const tema = Array.from(liste.querySelectorAll<HTMLElement>('[role="option"]')).find(
      (option) => option.textContent === tekst
    )!
    await act(async () => {
      tema.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }))
    })
  }

  async function fjernTema(tekst: string) {
    const fjern = Array.from(container.querySelectorAll('button')).find((button) =>
      button.textContent?.includes(tekst)
    )!
    await act(async () => fjern.click())
  }

  it.each([
    ['4808', SakType.BARNEPENSJON],
    ['4808', SakType.OMSTILLINGSSTOENAD],
    ['4862', SakType.BARNEPENSJON],
    ['4862', SakType.OMSTILLINGSSTOENAD],
    ['0001', SakType.BARNEPENSJON],
    ['0001', SakType.OMSTILLINGSSTOENAD],
  ])('forhåndsvelger BP, OMS og pensjon for enhet %s og sakstype %s', async (enhet, sakType) => {
    await render(enhet, sakType)

    expect(apiClient.post).toHaveBeenCalledExactlyOnceWith('/dokumenter', {
      foedselsnummer: fnr,
      tema: standardtemaer,
      journalstatuser: [],
      journalposttyper: [],
      foerste: 50,
      etter: undefined,
    })
    for (const dokument of dokumenter.journalposter) {
      expect(container.textContent).toContain(dokument.tittel)
      expect(vi.mocked(DokumentRad).mock.calls.some(([props]) => props.dokument === dokument)).toBe(true)
    }
    for (const tekst of ['Barnepensjon', 'Omstillingsstønad', 'Pensjon']) {
      expect(
        Array.from(container.querySelectorAll('button')).some((button) => button.textContent?.includes(tekst))
      ).toBe(true)
    }
  })

  it.each(['4808', '4862', '0001'])('viser alle arkivtemaer som filtervalg for enhet %s', async (enhet) => {
    await render(enhet, SakType.OMSTILLINGSSTOENAD)
    const liste = await aapneTemafilter()

    expect(apiClient.get).toHaveBeenCalledExactlyOnceWith('/kodeverk/arkivtemaer')
    expect(Array.from(liste.querySelectorAll('[role="option"]'), (option) => option.textContent?.trim())).toEqual([
      'Arbeidsavklaringspenger',
      'Barnepensjon',
      'Dagpenger',
      'Omstillingsstønad',
      'Pensjon',
      'Sykmelding',
      'Yrkesskade',
    ])
  })

  it.each([
    ['YRK', 'Yrkesskade'],
    ['SYM', 'Sykmelding'],
    ['DAG', 'Dagpenger'],
  ])('lar saksbehandler velge og fjerne temafilter %s', async (kode, tekst) => {
    await render('0001', SakType.OMSTILLINGSSTOENAD)
    await velgTema(tekst)

    expect(apiClient.post).toHaveBeenLastCalledWith(
      '/dokumenter',
      expect.objectContaining({ tema: [...standardtemaer, kode] })
    )

    await fjernTema(tekst)

    expect(apiClient.post).toHaveBeenLastCalledWith('/dokumenter', expect.objectContaining({ tema: standardtemaer }))
  })

  it('lar saksbehandler velge flere temaer samtidig', async () => {
    await render('0001', SakType.OMSTILLINGSSTOENAD)
    await velgTema('Yrkesskade')
    await velgTema('Dagpenger')

    expect(apiClient.post).toHaveBeenLastCalledWith(
      '/dokumenter',
      expect.objectContaining({ tema: [...standardtemaer, 'YRK', 'DAG'] })
    )
  })

  it('henter alle temaer når saksbehandler fjerner standardvalgene', async () => {
    await render('0001', SakType.OMSTILLINGSSTOENAD)
    await fjernTema('Barnepensjon')
    await fjernTema('Omstillingsstønad')
    vi.mocked(apiClient.post).mockResolvedValueOnce({
      ok: true,
      status: 200,
      data: {
        ...dokumenter,
        journalposter: [...dokumenter.journalposter, journalpost('AAP', false)],
      } satisfies Journalposter,
    })

    await fjernTema('Pensjon')

    expect(apiClient.post).toHaveBeenLastCalledWith('/dokumenter', expect.objectContaining({ tema: [] }))
    expect(container.textContent).toContain('Dokument AAP')
  })

  it('viser feil hvis temaene ikke kan hentes, uten å skjule dokumentoversikten', async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({ ok: false, status: 500, detail: 'Kodeverk er utilgjengelig' })

    await render('0001', SakType.OMSTILLINGSSTOENAD)

    expect(container.textContent).toContain('Kunne ikke hente temaer. Last siden på nytt.')
    expect(container.textContent).toContain('Dokument PEN')
  })

  it('henter neste side med standardtemaene og beholder dokumentene fra forrige side', async () => {
    await render('0001', SakType.OMSTILLINGSSTOENAD)
    vi.mocked(apiClient.post).mockResolvedValueOnce({
      ok: true,
      status: 200,
      data: {
        journalposter: [{ ...journalpost('PEN'), journalpostId: 'neste-journalpost', tittel: 'Neste dokument' }],
        sideInfo: { sluttpeker: '', finnesNesteSide: false, antall: 1, totaltAntall: 4 },
      } satisfies Journalposter,
    })

    const lastFlere = Array.from(container.querySelectorAll('button')).find(
      (button) => button.textContent === 'Last flere'
    )!
    await act(async () => lastFlere.click())

    expect(apiClient.post).toHaveBeenLastCalledWith(
      '/dokumenter',
      expect.objectContaining({ tema: standardtemaer, etter: 'neste-side' })
    )
    expect(container.textContent).toContain('Dokument PEN')
    expect(container.textContent).toContain('Neste dokument')
    expect(container.textContent).not.toContain('Last flere')
  })
})
