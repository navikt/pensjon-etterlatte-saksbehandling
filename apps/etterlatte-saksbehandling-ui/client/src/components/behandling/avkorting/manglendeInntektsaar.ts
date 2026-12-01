import { ogSeparertListe } from '~components/behandling/felles/utils'

export const meldingOmManglendeInntektsaar = (manglendeInntektsaar: number[] | undefined): string | undefined => {
  if (manglendeInntektsaar === undefined) {
    return 'Kunne ikke bekrefte at forventet inntekt er lagt inn for alle påkrevde år.'
  }
  if (manglendeInntektsaar.length > 0) {
    return `Du må legge inn forventet inntekt for ${ogSeparertListe(manglendeInntektsaar)}.`
  }
  return undefined
}
