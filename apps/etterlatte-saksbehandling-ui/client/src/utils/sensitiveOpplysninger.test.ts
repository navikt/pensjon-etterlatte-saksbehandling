// @vitest-environment jsdom
import { afterEach, describe, expect, expectTypeOf, it, vi } from 'vitest'
import { settSkjulSensitiveOpplysninger, skjulAdresse, skjulFnr, skjulNavn } from './sensitiveOpplysninger'

describe('sensitiveOpplysninger', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    settSkjulSensitiveOpplysninger(false)
  })

  it('logger lesefeil hvis localStorage er utilgjengelig', async () => {
    const feil = new DOMException('Lagring er blokkert', 'SecurityError')
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw feil
    })
    const loggFeil = vi.spyOn(console, 'error').mockImplementation(() => {})
    vi.resetModules()

    const { skalSkjuleSensitiveOpplysninger } = await import('./sensitiveOpplysninger')

    expect(skalSkjuleSensitiveOpplysninger()).toBe(false)
    expect(loggFeil).toHaveBeenCalledExactlyOnceWith(
      'Kunne ikke lese innstillingen for skjuling av sensitive opplysninger',
      feil
    )
  })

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

  it('maskerer navn med bare første bokstav og fast lengde i hvert navneledd', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulNavn('Ola Nordmann-Hansen')).toBe('O*** N***-H***')
    expect(skjulNavn('Åse Øy Ø')).toBe('Å*** Ø*** Ø***')
  })

  it('maskerer hele fødselsnummeret, men ikke andre tall', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulFnr('01010112345')).toBe('***********')
    expect(skjulFnr('010101 12345')).toBe('****** *****')
    expect(skjulFnr('Ident 01010112345 er erstattet med 02020212345')).toBe(
      'Ident *********** er erstattet med ***********'
    )
    expect(skjulFnr('123456')).toBe('123456')
    expect(skjulFnr('123456789012')).toBe('123456789012')
  })

  it('maskerer adresselinjer', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulAdresse('Storgata 12B')).toBe('S*** 1***')
    expect(skjulAdresse('  Storgata 12B,\nHus-2 / A. ')).toBe('  S*** 1***,\nH***-2*** / A***. ')
  })
})
