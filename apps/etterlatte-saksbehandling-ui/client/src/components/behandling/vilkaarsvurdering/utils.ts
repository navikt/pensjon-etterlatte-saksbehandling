import {
  IVilkaarsvurdering,
  Lovreferanse,
  VilkaarsvurderingResultat,
  VurderingsResultat,
} from '~shared/api/vilkaarsvurdering'
import { ISvar } from '~shared/types/ISvar'
import { IDetaljertBehandling } from '~shared/types/IDetaljertBehandling'
import { SakType } from '~shared/types/sak'
import { kanMangleVirkningstidspunkt } from '~components/behandling/felles/utils'

export const svarTilTotalResultat = (svar: ISvar) => {
  switch (svar) {
    case ISvar.JA:
      return VilkaarsvurderingResultat.OPPFYLT
    case ISvar.NEI:
      return VilkaarsvurderingResultat.IKKE_OPPFYLT
    case ISvar.IKKE_VURDERT:
      throw Error('IKKE_VURDERT er ikke et gyldig valg for VilkaarsvurderingResultat')
  }
}

export const totalResultatTilSvar = (totalResultat: VilkaarsvurderingResultat): ISvar => {
  switch (totalResultat) {
    case VilkaarsvurderingResultat.IKKE_OPPFYLT:
      return ISvar.NEI
    case VilkaarsvurderingResultat.OPPFYLT:
      return ISvar.JA
  }
}

export function formaterVurderingsResultat(vurderingsResultat?: VurderingsResultat | null): string {
  switch (vurderingsResultat) {
    case VurderingsResultat.OPPFYLT:
      return 'Ja'
    case VurderingsResultat.IKKE_OPPFYLT:
      return 'Nei'
    case VurderingsResultat.IKKE_VURDERT:
      return 'Ikke aktuelt'
    default:
      return 'Ukjent'
  }
}

// Siden vi ikke har noen versjonering av vilkårsvurdering p.t. så sjekker vi om det finnes vilkår
// som kun eksisterer for nytt regelverk på barnepensjon.
export function vilkaarsvurderingErPaaNyttRegelverk(vilkaarsvurdering: IVilkaarsvurdering): boolean {
  return vilkaarsvurdering.vilkaar.some(
    (vilkaar) => vilkaar.hovedvilkaar.type.startsWith('BP') && vilkaar.hovedvilkaar.type.endsWith('2024')
  )
}

export function behandlingGjelderBarnepensjonPaaNyttRegelverk(behandling: IDetaljertBehandling): boolean {
  return (
    behandling.sakType === SakType.BARNEPENSJON &&
    new Date(behandling.virkningstidspunkt!!.dato) >= new Date('2024-01-01')
  )
}

// Speiler backend: kun avslag på forlenget OMS, eller forlenget OMS uten utfall, er gyldig uten virkningstidspunkt.
export const manglerPaakrevdVirkningstidspunkt = (
  behandling: Pick<IDetaljertBehandling, 'sakType' | 'behandlingType' | 'revurderingsaarsak'>,
  vilkaarsvurdering: Pick<IVilkaarsvurdering, 'virkningstidspunkt' | 'resultat'>
): boolean =>
  !vilkaarsvurdering.virkningstidspunkt &&
  (!kanMangleVirkningstidspunkt(behandling) || vilkaarsvurdering.resultat?.utfall === VilkaarsvurderingResultat.OPPFYLT)

export const virkningstidspunktSamsvarer = (
  vilkaarsvurdering: Pick<IVilkaarsvurdering, 'virkningstidspunkt'>,
  virkningstidspunktDato: string | null | undefined
): boolean => vilkaarsvurdering.virkningstidspunkt === (virkningstidspunktDato ?? null)

export const formatertLovreferanse = (lovreferanse: Lovreferanse) => {
  let formatertStr = lovreferanse.paragraf

  if (lovreferanse.ledd) {
    const leddSomTekst = ['første', 'andre', 'tredje', 'fjerde', 'femte', 'sjette']
    formatertStr += ` ${leddSomTekst[lovreferanse.ledd - 1]} ledd`
  }

  if (lovreferanse.bokstav) {
    // TODO vi har en bug i vilkårsvurdering hvor paragraf har blitt lagret som bokstav - må fikses før dette kan vises
    // formatertStr += ` bokstav ${lovreferanse.bokstav}`
  }
  return formatertStr
}
