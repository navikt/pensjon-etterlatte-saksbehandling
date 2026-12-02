// @vitest-environment jsdom
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { useApiCall } from '~shared/hooks/useApiCall'
import { PersongalleriSamsvar } from '~shared/types/grunnlag'
import { SakType } from '~shared/types/sak'
import { settSkjulSensitiveOpplysninger } from '~utils/sensitiveOpplysninger'
import { SamsvarPersongalleri } from './SamsvarPersongalleri'

vi.mock('~components/behandling/useBehandling', () => ({
  useBehandling: () => ({ id: 'behandling-id', sakType: SakType.BARNEPENSJON }),
}))

vi.mock('~shared/hooks/useApiCall', () => ({ useApiCall: vi.fn() }))

const soeker = '01010112345'
const avdoed = '02020212345'
const gjenlevende = '03030312345'

const samsvar: PersongalleriSamsvar = {
  persongalleri: { soeker, avdoed: [avdoed], gjenlevende: [gjenlevende] },
  kilde: { type: 'saksbehandler', tidspunkt: '2026-01-01T12:00:00' },
  persongalleriPdl: { soeker: avdoed, avdoed: [gjenlevende], gjenlevende: [soeker] },
  kildePdl: { type: 'pdl', tidspunkt: '2026-01-01T12:00:00' },
  problemer: [],
}

describe('SamsvarPersongalleri', () => {
  afterEach(() => {
    settSkjulSensitiveOpplysninger(false)
    vi.resetAllMocks()
  })

  describe.each([false, true])('skjuling er %s', (skjul) => {
    it.each<PersongalleriSamsvar['problemer'][number]>(['ENDRET_SOEKER_FNR', 'EKSTRA_AVDOED'])(
      'viser identer i avviket %s med valgt maskering',
      (problem) => {
        settSkjulSensitiveOpplysninger(skjul)
        vi.mocked(useApiCall).mockReturnValue([
          { status: 'success', data: { ...samsvar, problemer: [problem] } },
          vi.fn(),
          vi.fn(),
        ])

        const html = renderToStaticMarkup(<SamsvarPersongalleri landListe={[]} />)
        const identer = problem === 'ENDRET_SOEKER_FNR' ? [soeker, avdoed] : [soeker, avdoed, gjenlevende]

        for (const ident of identer) {
          expect(html.includes(ident)).toBe(!skjul)
        }
        if (skjul) {
          expect(html).toContain('***********')
        }
      }
    )
  })
})
