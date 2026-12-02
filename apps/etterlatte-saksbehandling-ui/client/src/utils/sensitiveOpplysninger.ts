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

export const skalSkjuleSensitiveOpplysninger = (): boolean => {
  try {
    return localStorage.getItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY) === 'true'
  } catch {
    return false
  }
}

export const settSkjulSensitiveOpplysninger = (skjul: boolean) => {
  if (skjul) {
    localStorage.setItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY, 'true')
  } else {
    localStorage.removeItem(SKJUL_SENSITIVE_OPPLYSNINGER_KEY)
  }
}

const maskerOrd = (ord: string): string => {
  if (ord.length <= 1) return '*'
  if (ord.length === 2) return `${ord[0]}*`
  return `${ord[0]}${'*'.repeat(ord.length - 2)}${ord[ord.length - 1]}`
}

const maskerAlleOrd = (tekst: string): string => tekst.replace(/[\p{L}\p{N}]+/gu, maskerOrd)

// 11 sammenhengende siffer, eventuelt med mellomrom etter fødselsdatoen
const FNR_REGEX = /(?<!\d)(\d{6})(\s?)\d{5}(?!\d)/g

/**
 * «Ola Nordmann-Hansen» blir «O*a N******n-H****n»
 */
export const skjulNavn = <T extends string | null | undefined>(navn: T): T => {
  if (!navn || !skalSkjuleSensitiveOpplysninger()) return navn
  return maskerAlleOrd(navn) as T
}

/**
 * Skjuler personnummeret i alle fødselsnummer i teksten: «01010112345» blir «010101*****».
 * Annen tekst, som saksnummer, beholdes.
 */
export const skjulFnr = <T extends string | null | undefined>(tekst: T): T => {
  if (!tekst || !skalSkjuleSensitiveOpplysninger()) return tekst
  return tekst.replace(FNR_REGEX, '$1$2*****') as T
}

/**
 * Skjuler adresselinjer: «Storgata 12B» blir «S******a 1*B». Bruk den ikke på postnummer, poststed og land.
 */
export const skjulAdresse = <T extends string | null | undefined>(adresse: T): T => {
  if (!adresse || !skalSkjuleSensitiveOpplysninger()) return adresse
  return maskerAlleOrd(adresse) as T
}
