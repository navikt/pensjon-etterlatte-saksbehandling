/**
 * Skjuler navn, fødselsnummer og adresser i visningen når saksbehandler har slått det på.
 *
 * Innstillingen lagres i localStorage, slik at den også gjelder i nye faner. Siden lastes på nytt når
 * innstillingen endres, så funksjonene kan brukes direkte i rendering og vanlige hjelpefunksjoner.
 *
 * Bruk funksjonene bare på verdier som vises. Verdier som sendes til backend, kopieres eller brukes i
 * skjemaer, oppslag og lenker skal ikke maskeres.
 */

const SKJUL_SENSITIVE_OPPLYSNINGER_KEY = 'skjul-sensitive-opplysninger'

export function skalSkjuleSensitiveOpplysninger(): boolean {
  try {
    return localStorage.getItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY) === 'true'
  } catch {
    return false
  }
}

export function settSkjulSensitiveOpplysninger(skjul: boolean): void {
  if (skjul) {
    localStorage.setItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY, 'true')
  } else {
    localStorage.removeItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY)
  }
}

function maskerOrd(ord: string): string {
  if (ord.length <= 1) return '*'
  if (ord.length === 2) return `${ord[0]}*`
  return `${ord[0]}${'*'.repeat(ord.length - 2)}${ord[ord.length - 1]}`
}

// 11 sammenhengende siffer, eventuelt med mellomrom etter fødselsdatoen
const FNR_REGEX = /(?<!\d)(\d{6})(\s?)\d{5}(?!\d)/g

/**
 * «Ola Nordmann-Hansen» blir «O*a N******n-H****n»
 */
export function skjulNavn(navn: string): string
export function skjulNavn(navn: string | null | undefined): string | null | undefined
export function skjulNavn(navn: string | null | undefined): string | null | undefined {
  if (!navn || !skalSkjuleSensitiveOpplysninger()) return navn
  return navn.replace(/[\p{L}\p{N}]+/gu, maskerOrd)
}

/**
 * Skjuler personnummeret i alle fødselsnummer i teksten: «01010112345» blir «010101*****».
 * Annen tekst, som saksnummer, beholdes.
 */
export function skjulFnr(tekst: string): string
export function skjulFnr(tekst: string | null | undefined): string | null | undefined
export function skjulFnr(tekst: string | null | undefined): string | null | undefined {
  if (!tekst || !skalSkjuleSensitiveOpplysninger()) return tekst
  return tekst.replace(FNR_REGEX, '$1$2*****')
}

/**
 * Skjuler adresselinjer: «Storgata 12B» blir «S******a 1*B». Bruk den ikke på postnummer, poststed og land.
 */
export const skjulAdresse = skjulNavn
