package no.nav.etterlatte.modules.trygdetid.klienter

import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.vedtak.VedtakSammendragDto
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtaksvurderingService
import no.nav.etterlatte.modules.vedtaksvurdering.toVedtakSammendragDto

class VedtaksvurderingKlientAdapter(
    private val vedtaksvurderingService: VedtaksvurderingService,
) : VedtaksvurderingKlient {
    override suspend fun hentIverksatteVedtak(
        sakId: SakId,
        brukerTokenInfo: BrukerTokenInfo,
    ): List<VedtakSammendragDto> = vedtaksvurderingService.hentIverksatteVedtakISak(sakId).map { it.toVedtakSammendragDto() }
}
