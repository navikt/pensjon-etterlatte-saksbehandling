// @vitest-environment jsdom
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { useApiCall } from '~shared/hooks/useApiCall'
import { Revurderingaarsak } from '~shared/types/Revurderingaarsak'
import { settSkjulSensitiveOpplysninger } from '~utils/sensitiveOpplysninger'
import { GrunnlagForVirkningstidspunkt } from './GrunnlagForVirkningstidspunkt'

vi.mock('~components/behandling/useBehandling', () => ({
  useBehandling: () => ({ id: 'behandling-id', sakId: 1, revurderingsaarsak: Revurderingaarsak.ADOPSJON }),
}))

vi.mock('~components/person/usePersonopplysninger', () => ({
  usePersonopplysninger: () => ({ avdoede: [], gjenlevende: [] }),
}))

vi.mock('~shared/hooks/useApiCall', () => ({ useApiCall: vi.fn() }))

describe('GrunnlagForVirkningstidspunkt', () => {
  afterEach(() => {
    settSkjulSensitiveOpplysninger(false)
    vi.resetAllMocks()
  })

  it.each([false, true])('viser ident uten navneopplysninger når skjuling er %s', (skjul) => {
    const forelder = '01010112345'
    settSkjulSensitiveOpplysninger(skjul)
    vi.mocked(useApiCall).mockReturnValue([
      {
        status: 'success',
        data: { opplysning: { ansvarligeForeldre: [{ forelder, fraDato: '2020-01-01' }] } },
      },
      vi.fn(),
      vi.fn(),
    ])

    const html = renderToStaticMarkup(<GrunnlagForVirkningstidspunkt />)

    expect(html).toContain(skjul ? '***********' : forelder)
    if (skjul) {
      expect(html).not.toContain(forelder)
    }
  })
})
