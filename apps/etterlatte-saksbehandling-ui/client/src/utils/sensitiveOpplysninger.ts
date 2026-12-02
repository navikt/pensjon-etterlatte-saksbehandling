/**
 * Skjuler navn, fødselsnummer og adresser i visningen når saksbehandler har slått det på.
 *
 * Innstillingen lagres i localStorage, slik at den også gjelder i nye faner. Den leses én gang når modulen
 * lastes. Siden lastes på nytt når innstillingen endres, så funksjonene kan brukes direkte i rendering og
 * vanlige hjelpefunksjoner.
 *
 * Bruk funksjonene bare på verdier som vises. Verdier som sendes til backend, kopieres eller brukes i
 * skjemaer, oppslag og lenker skal ikke maskeres.
 */

export const SKJUL_SENSITIVE_OPPLYSNINGER_KEY = 'skjul-sensitive-opplysninger'

function lesSkjulSensitiveOpplysninger(): boolean {
  try {
    if (typeof localStorage === 'undefined') return false
    return localStorage.getItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY) === 'true'
  } catch (error) {
    console.error('Kunne ikke lese innstillingen for skjuling av sensitive opplysninger', error)
    return false
  }
}

let skjulSensitiveOpplysninger = lesSkjulSensitiveOpplysninger()

export function skalSkjuleSensitiveOpplysninger(): boolean {
  return skjulSensitiveOpplysninger
}

export function settSkjulSensitiveOpplysninger(skjul: boolean): void {
  if (skjul) {
    localStorage.setItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY, 'true')
  } else {
    localStorage.removeItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY)
  }
  skjulSensitiveOpplysninger = skjul
}

// Fast lengde, så ordlengden ikke avslører noe
function maskerOrd(ord: string): string {
  return `${ord[0]}***`
}

// 11 sammenhengende siffer, eventuelt med mellomrom etter fødselsdatoen
const FNR_REGEX = /(?<!\d)\d{6}(\s?)\d{5}(?!\d)/g

/**
 * «Ola Nordmann-Hansen» blir «O*** N***-H***»
 */
export function skjulNavn(navn: string): string
export function skjulNavn(navn: string | null | undefined): string | null | undefined
export function skjulNavn(navn: string | null | undefined): string | null | undefined {
  if (!navn || !skalSkjuleSensitiveOpplysninger()) return navn
  return navn.replace(/[\p{L}\p{N}]+/gu, maskerOrd)
}

/**
 * Skjuler hele fødselsnummeret, også fødselsdatoen: «01010112345» blir «***********».
 * Alle frittstående 11-sifrede tall maskeres, også kontonummer. Det er med vilje.
 * Annen tekst, som saksnummer, beholdes.
 */
export function skjulFnr(tekst: string): string
export function skjulFnr(tekst: string | null | undefined): string | null | undefined
export function skjulFnr(tekst: string | null | undefined): string | null | undefined {
  if (!tekst || !skalSkjuleSensitiveOpplysninger()) return tekst
  return tekst.replace(FNR_REGEX, '******$1*****')
}

/**
 * Skjuler adresselinjer: «Storgata 12B» blir «S*** 1***». Bruk den ikke på postnummer, poststed og land.
 */
export const skjulAdresse = skjulNavn
