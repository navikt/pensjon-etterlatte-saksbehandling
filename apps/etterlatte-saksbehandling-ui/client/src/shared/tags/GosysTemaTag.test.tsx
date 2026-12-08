import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { GosysTemaTag } from './GosysTemaTag'

describe('GosysTemaTag', () => {
  it.each([
    ['EYO', 'Omstillingsstønad'],
    ['EYB', 'Barnepensjon'],
    ['PEN', 'Pensjon'],
    ['AAP', 'AAP'],
    ['UFO', 'UFO'],
    ['', 'Ukjent tema'],
  ])('viser tema %s som %s', (tema, tekst) => {
    expect(renderToStaticMarkup(<GosysTemaTag tema={tema} />)).toContain(tekst)
  })
})
