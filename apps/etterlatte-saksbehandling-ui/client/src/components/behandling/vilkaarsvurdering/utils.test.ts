import { describe, expect, it } from 'vitest'
import { IVilkaarsvurdering, VilkaarsvurderingResultat } from '~shared/api/vilkaarsvurdering'
import {
  manglerPaakrevdVirkningstidspunkt,
  vilkaarsvurderingErPaaNyttRegelverk,
} from '~components/behandling/vilkaarsvurdering/utils'
import { IBehandlingsType, IDetaljertBehandling } from '~shared/types/IDetaljertBehandling'
import { Revurderingaarsak } from '~shared/types/Revurderingaarsak'
import { SakType } from '~shared/types/sak'
// @vitest-environment jsdom

describe('Tester hjelpefunksjoner for vilkårsvurdering', () => {
  it('barnepensjon vilkaarsvurdering er ikke paa nytt regelverk', () => {
    const vilkaarsVurderingPaaGammeltRegelverk: IVilkaarsvurdering = {
      vilkaar: [
        {
          hovedvilkaar: {
            type: 'BP_FORMAAL',
            tittel: 'Lever barnet?',
            beskrivelse:
              'Formålet med barnepensjon er å sikre inntekt for barn når en av foreldrene eller begge er døde. Dette betyr at barnet må være i live for å ha rett på barnepensjon.',
            spoersmaal: 'Lever barnet det søkes barnepensjon for på virkningstidspunktet?',
            lovreferanse: {
              paragraf: '§ 18-1',
              lenke: 'https://lovdata.no/lov/1997-02-28-19/%C2%A718-3',
            },
          },
          unntaksvilkaar: [],
          grunnlag: [],
          kopiertFraVilkaarId: null,
          id: '6f745fd1-1598-4b0a-96ea-e73d975c2a69',
        },
      ],
      virkningstidspunkt: '2023-11',
      isYrkesskade: false,
    }

    expect(vilkaarsvurderingErPaaNyttRegelverk(vilkaarsVurderingPaaGammeltRegelverk)).toBeFalsy()
  })

  it('barnepensjon vilkaarsvurdering er paa nytt regelverk', () => {
    const vilkaarsVurderingPaaNyttRegelverk: IVilkaarsvurdering = {
      vilkaar: [
        {
          hovedvilkaar: {
            type: 'BP_FORMAAL_2024',
            tittel: 'Lever barnet?',
            beskrivelse:
              'Formålet med barnepensjon er å sikre inntekt for barn når en av foreldrene eller begge er døde. Dette betyr at barnet må være i live for å ha rett på barnepensjon.',
            spoersmaal: 'Lever barnet det søkes barnepensjon for på virkningstidspunktet?',
            lovreferanse: {
              paragraf: '§ 18-1',
              lenke: 'https://lovdata.no/lov/1997-02-28-19/%C2%A718-3',
            },
          },
          unntaksvilkaar: [],
          grunnlag: [],
          kopiertFraVilkaarId: null,
          id: '6f745fd1-1598-4b0a-96ea-e73d975c2a69',
        },
      ],
      virkningstidspunkt: '2023-11',
      isYrkesskade: false,
    }

    expect(vilkaarsvurderingErPaaNyttRegelverk(vilkaarsVurderingPaaNyttRegelverk)).toBeTruthy()
  })

  it('OMS vilkaarsvurdering er ikke paa nytt regelverk', () => {
    const omsVilkaarsvurdering: IVilkaarsvurdering = {
      vilkaar: [
        {
          hovedvilkaar: {
            type: 'OMS_FORMAAL',
            tittel: 'Lever barnet?',
            beskrivelse:
              'Formålet med barnepensjon er å sikre inntekt for barn når en av foreldrene eller begge er døde. Dette betyr at barnet må være i live for å ha rett på barnepensjon.',
            spoersmaal: 'Lever barnet det søkes barnepensjon for på virkningstidspunktet?',
            lovreferanse: {
              paragraf: '§ 18-1',
              lenke: 'https://lovdata.no/lov/1997-02-28-19/%C2%A718-3',
            },
          },
          unntaksvilkaar: [],
          grunnlag: [],
          kopiertFraVilkaarId: null,
          id: '6f745fd1-1598-4b0a-96ea-e73d975c2a69',
        },
      ],
      virkningstidspunkt: '2023-11',
      isYrkesskade: false,
    }

    expect(vilkaarsvurderingErPaaNyttRegelverk(omsVilkaarsvurdering)).toBeFalsy()
  })
})

type Behandlingsart = Pick<IDetaljertBehandling, 'sakType' | 'behandlingType' | 'revurderingsaarsak'>

const behandlingsart = (sakType: SakType, revurderingsaarsak: Revurderingaarsak | null): Behandlingsart => ({
  sakType,
  behandlingType: revurderingsaarsak ? IBehandlingsType.REVURDERING : IBehandlingsType.FØRSTEGANGSBEHANDLING,
  revurderingsaarsak,
})

const vilkaarsvurderingMed = (
  virkningstidspunkt: string | null,
  utfall?: VilkaarsvurderingResultat
): Pick<IVilkaarsvurdering, 'virkningstidspunkt' | 'resultat'> => ({
  virkningstidspunkt,
  resultat: utfall ? { utfall, saksbehandler: 'Z123456', tidspunkt: new Date('2026-11-16T12:00:00Z') } : undefined,
})

describe('Påkrevd virkningstidspunkt i vilkårsvurderingen', () => {
  const forlengetOms = behandlingsart(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.FORLENGET_OMS)

  it.each([
    { virkningstidspunkt: null, utfall: undefined, mangler: false },
    { virkningstidspunkt: null, utfall: VilkaarsvurderingResultat.IKKE_OPPFYLT, mangler: true },
    { virkningstidspunkt: null, utfall: VilkaarsvurderingResultat.OPPFYLT, mangler: true },
    { virkningstidspunkt: '2027-01-01', utfall: VilkaarsvurderingResultat.IKKE_OPPFYLT, mangler: false },
    { virkningstidspunkt: '2027-01-01', utfall: VilkaarsvurderingResultat.OPPFYLT, mangler: false },
  ])('forlenget OMS krever virkningstidspunkt når utfall er satt: %j', ({ virkningstidspunkt, utfall, mangler }) => {
    const vilkaarsvurdering = vilkaarsvurderingMed(virkningstidspunkt, utfall)

    expect(manglerPaakrevdVirkningstidspunkt(forlengetOms, vilkaarsvurdering)).toBe(mangler)
  })

  it.each([
    behandlingsart(SakType.BARNEPENSJON, null),
    behandlingsart(SakType.OMSTILLINGSSTOENAD, null),
    behandlingsart(SakType.BARNEPENSJON, Revurderingaarsak.FORLENGET_OMS),
    behandlingsart(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.ETTEROPPGJOER),
    behandlingsart(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.ANNEN),
  ])('$sakType $behandlingType $revurderingsaarsak krever virkningstidspunkt uansett utfall', (behandling) => {
    for (const utfall of [undefined, VilkaarsvurderingResultat.IKKE_OPPFYLT, VilkaarsvurderingResultat.OPPFYLT]) {
      expect(manglerPaakrevdVirkningstidspunkt(behandling, vilkaarsvurderingMed(null, utfall))).toBe(true)
      expect(manglerPaakrevdVirkningstidspunkt(behandling, vilkaarsvurderingMed('2027-01-01', utfall))).toBe(false)
    }
  })
})
