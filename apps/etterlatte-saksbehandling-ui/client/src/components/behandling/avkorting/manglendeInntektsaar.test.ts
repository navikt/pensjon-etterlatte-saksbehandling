import { describe, expect, it } from 'vitest'
import { meldingOmManglendeInntektsaar } from './manglendeInntektsaar'

describe('meldingOmManglendeInntektsaar', () => {
  it('gir ingen melding når ingen år mangler inntekt', () => {
    expect(meldingOmManglendeInntektsaar([])).toBeUndefined()
  })

  it('lister opp år som mangler inntekt', () => {
    expect(meldingOmManglendeInntektsaar([2026, 2027])).toBe('Du må legge inn forventet inntekt for 2026 og 2027.')
  })

  it('blokkerer når manglende inntektsår ikke er hentet', () => {
    expect(meldingOmManglendeInntektsaar(undefined)).toBe(
      'Kunne ikke bekrefte at forventet inntekt er lagt inn for alle påkrevde år.'
    )
  })
})
