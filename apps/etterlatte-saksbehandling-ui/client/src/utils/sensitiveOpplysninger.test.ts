// @vitest-environment jsdom
import { afterEach, describe, expect, expectTypeOf, it } from 'vitest'
import { settSkjulSensitiveOpplysninger, skjulAdresse, skjulFnr, skjulNavn } from './sensitiveOpplysninger'

describe('sensitiveOpplysninger', () => {
  afterEach(() => settSkjulSensitiveOpplysninger(false))

  describe.each([
    { type: 'navn', skjul: skjulNavn, tekst: 'Ola Nordmann' },
    { type: 'fødselsnummer', skjul: skjulFnr, tekst: '01010112345' },
    { type: 'adresse', skjul: skjulAdresse, tekst: 'Storgata 12B' },
  ])('$type', ({ skjul, tekst }) => {
    it('endrer ingenting når innstillingen er av', () => {
      expect(skjul(tekst)).toBe(tekst)
    })

    it('beholder tomme og manglende verdier når innstillingen er på', () => {
      settSkjulSensitiveOpplysninger(true)

      expect(skjul('')).toBe('')
      expect(skjul(null)).toBeNull()
      expect(skjul(undefined)).toBeUndefined()
    })

    it('returnerer string, ikke den opprinnelige literaltypen', () => {
      expectTypeOf(skjul('Ola')).toEqualTypeOf<string>()
    })
  })

  it('maskerer navn med første og siste bokstav i hvert navneledd', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulNavn('Ola Nordmann-Hansen')).toBe('O*a N******n-H****n')
    expect(skjulNavn('Åse Øy Ø')).toBe('Å*e Ø* *')
  })

  it('maskerer personnummeret, men ikke andre tall', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulFnr('01010112345')).toBe('010101*****')
    expect(skjulFnr('010101 12345')).toBe('010101 *****')
    expect(skjulFnr('Ident 01010112345 er erstattet med 02020212345')).toBe(
      'Ident 010101***** er erstattet med 020202*****'
    )
    expect(skjulFnr('123456')).toBe('123456')
    expect(skjulFnr('123456789012')).toBe('123456789012')
  })

  it('maskerer adresselinjer', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulAdresse('Storgata 12B')).toBe('S******a 1*B')
    expect(skjulAdresse('  Storgata 12B,\nHus-2 / A. ')).toBe('  S******a 1*B,\nH*s-* / *. ')
  })
})
