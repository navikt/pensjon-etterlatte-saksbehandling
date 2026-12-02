// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import { settSkjulSensitiveOpplysninger, skjulAdresse, skjulFnr, skjulNavn } from './sensitiveOpplysninger'

describe('sensitiveOpplysninger', () => {
  afterEach(() => settSkjulSensitiveOpplysninger(false))

  it('endrer ingenting når innstillingen er av', () => {
    expect(skjulNavn('Ola Nordmann')).toBe('Ola Nordmann')
    expect(skjulFnr('01010112345')).toBe('01010112345')
    expect(skjulAdresse('Storgata 12B')).toBe('Storgata 12B')
  })

  it('maskerer navn med første og siste bokstav i hvert navneledd', () => {
    settSkjulSensitiveOpplysninger(true)

    expect(skjulNavn('Ola Nordmann-Hansen')).toBe('O*a N******n-H****n')
    expect(skjulNavn('Åse Øy Ø')).toBe('Å*e Ø* *')
    expect(skjulNavn(undefined)).toBeUndefined()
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
  })
})
