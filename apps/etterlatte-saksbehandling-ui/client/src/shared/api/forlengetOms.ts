import { apiClient, ApiResponse } from './apiClient'
import { IVilkaarsvurdering } from './vilkaarsvurdering'
import { ForlengetOmsInfo } from '~shared/types/RevurderingInfo'
import { JaNei } from '~shared/types/ISvar'
import { Virkningstidspunkt } from '~shared/types/IDetaljertBehandling'

export type Tiltaksomfang = 'HELTID' | 'DELTID'
export type ForlengetOmsUtfall = 'INNVILGELSE' | 'AVSLAG'

export type ForlengetOmsAktivitet =
  | { type: 'UTDANNING'; skole: string; studium: string; studererMinst50Prosent: JaNei }
  | { type: 'ARBEIDSRETTET_TILTAK'; tiltak: string; omfang: Tiltaksomfang; aktivitetsplan: JaNei }
  | { type: 'NEI' }

export interface AktivitetOgUtfall {
  behandlingId: string
  aktivitet: ForlengetOmsAktivitet
  begrunnelse: string
  utfall: ForlengetOmsUtfall | null
}

export interface LagreForlengetOmsAktivitet {
  aktivitet: ForlengetOmsAktivitet
  begrunnelse: string
  fom: string
  tom?: string
}

export interface LagretForlengetOmsAktivitet {
  vurdering: AktivitetOgUtfall
  periode: ForlengetOmsInfo | null
  virkningstidspunkt: Virkningstidspunkt
}

export interface LagretForlengetOmsVurdering {
  vurdering: AktivitetOgUtfall
  vilkaarsvurdering: IVilkaarsvurdering
  periode: ForlengetOmsInfo | null
}

export const hentAktivitetOgUtfall = (behandlingId: string): Promise<ApiResponse<AktivitetOgUtfall | null>> =>
  apiClient.get(`/behandling/${behandlingId}/forlenget-oms`)

export const lagreForlengetOmsAktivitet = ({
  behandlingId,
  ...request
}: LagreForlengetOmsAktivitet & { behandlingId: string }): Promise<ApiResponse<LagretForlengetOmsAktivitet>> =>
  apiClient.post(`/behandling/${behandlingId}/forlenget-oms/aktivitet`, request)

export const lagreForlengetOmsUtfall = ({
  behandlingId,
  utfall,
}: {
  behandlingId: string
  utfall: ForlengetOmsUtfall
}): Promise<ApiResponse<LagretForlengetOmsVurdering>> =>
  apiClient.post(`/behandling/${behandlingId}/forlenget-oms`, { utfall })
