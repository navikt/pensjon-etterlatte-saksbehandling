import { apiClient, ApiResponse } from './apiClient'
import { IVilkaarsvurdering } from './vilkaarsvurdering'
import { ForlengetOmsInfo } from '~shared/types/RevurderingInfo'
import { JaNei } from '~shared/types/ISvar'
import { Virkningstidspunkt } from '~shared/types/IDetaljertBehandling'

export type Tiltaksomfang = 'HELTID' | 'DELTID'
export type ForlengetOmsUtfall = 'INNVILGELSE' | 'AVSLAG'

export type ForlengetOmsAktivitet =
  | { type: 'UTDANNING'; skole: string; studium: string; studererMinst50Prosent: JaNei; fom?: string; tom?: string }
  | {
      type: 'ARBEIDSRETTET_TILTAK'
      tiltak: string
      omfang: Tiltaksomfang
      aktivitetsplan: JaNei
      fom?: string
      tom?: string
    }
  | { type: 'NEI' }

export interface AktivitetOgUtfall {
  behandlingId: string
  aktivitet: ForlengetOmsAktivitet
  begrunnelse: string
  utfall: ForlengetOmsUtfall | null
  vedtaksperiodeBegrunnelse: string | null
}

export interface LagreForlengetOmsAktivitet {
  aktivitet: ForlengetOmsAktivitet
  begrunnelse: string
}

export interface LagreForlengetOmsUtfall {
  utfall: ForlengetOmsUtfall
  fom: string
  tom?: string
  begrunnelse: string
}

export interface LagretForlengetOmsVurdering {
  vurdering: AktivitetOgUtfall
  vilkaarsvurdering: IVilkaarsvurdering
  periode: ForlengetOmsInfo | null
  virkningstidspunkt: Virkningstidspunkt
}

export const hentAktivitetOgUtfall = (behandlingId: string): Promise<ApiResponse<AktivitetOgUtfall | null>> =>
  apiClient.get(`/behandling/${behandlingId}/forlenget-oms`)

export const lagreForlengetOmsAktivitet = ({
  behandlingId,
  ...request
}: LagreForlengetOmsAktivitet & { behandlingId: string }): Promise<ApiResponse<AktivitetOgUtfall>> =>
  apiClient.post(`/behandling/${behandlingId}/forlenget-oms/aktivitet`, request)

export const lagreForlengetOmsUtfall = ({
  behandlingId,
  ...request
}: LagreForlengetOmsUtfall & { behandlingId: string }): Promise<ApiResponse<LagretForlengetOmsVurdering>> =>
  apiClient.post(`/behandling/${behandlingId}/forlenget-oms`, request)
