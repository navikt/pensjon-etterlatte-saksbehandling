package no.nav.etterlatte.utbetaling.klienter

import com.github.michaelbull.result.mapBoth
import com.typesafe.config.Config
import io.ktor.client.HttpClient
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.bodyAsText
import no.nav.etterlatte.libs.common.deserialize
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.feilhaandtering.ForespoerselException
import no.nav.etterlatte.libs.common.vedtak.VedtakDto
import no.nav.etterlatte.libs.ktor.ktor.ktorobo.AzureAdClient
import no.nav.etterlatte.libs.ktor.ktor.ktorobo.DownstreamResourceClient
import no.nav.etterlatte.libs.ktor.ktor.ktorobo.Resource
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import org.slf4j.LoggerFactory
import java.util.UUID

class VedtaksvurderingKlient(
    config: Config,
    httpClient: HttpClient,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    private val azureAdClient = AzureAdClient(config)
    private val downstreamResourceClient = DownstreamResourceClient(azureAdClient, httpClient)

    private val clientId = config.getString("behandling.client.id")
    private val resourceUrl = config.getString("behandling.resource.url")

    internal suspend fun hentVedtakSimulering(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): VedtakDto {
        try {
            logger.info("Henter vedtak for behandlingId=$behandlingId")

            return downstreamResourceClient
                .post(
                    Resource(clientId, "$resourceUrl/api/vedtak/$behandlingId/simulering"),
                    brukerTokenInfo,
                    {},
                ).mapBoth(
                    success = { resource -> deserialize(resource.response.toString()) },
                    failure = { errorResponse -> throw errorResponse },
                )
        } catch (re: ResponseException) {
            throw re.tilForespoerselExceptionForVedtak(behandlingId)
        }
    }
}

private const val UKJENT_FEIL_KODE = "UKJENT_FEIL_HENTING_AV_VEDTAKSVURDERING"

private val feilLogger = LoggerFactory.getLogger(VedtaksvurderingKlient::class.java)

internal suspend fun ResponseException.tilForespoerselExceptionForVedtak(behandlingId: UUID): ForespoerselException {
    val status = response.status.value
    if (status !in 400..499) {
        feilLogger.error("Ukjent feil ved henting av vedtak for behandling=$behandlingId", this)
        return ukjentFeilVedHentingAvVedtak(status, behandlingId)
    }

    val feilFraBehandling =
        try {
            deserialize<ExceptionResponse>(response.bodyAsText())
        } catch (e: Exception) {
            null
        }
    if (feilFraBehandling == null) {
        feilLogger.warn("Behandling svarte $status ved henting av vedtak for behandling=$behandlingId", this)
        return ukjentFeilVedHentingAvVedtak(status, behandlingId)
    }

    feilLogger.warn(
        "Behandling svarte $status (${feilFraBehandling.code}) ved henting av vedtak for " +
            "behandling=$behandlingId: ${feilFraBehandling.detail}",
    )
    return ForespoerselException(
        status = status,
        code = feilFraBehandling.code ?: UKJENT_FEIL_KODE,
        detail = feilFraBehandling.detail,
        meta = mapOf("behandlingId" to behandlingId),
    )
}

private fun ukjentFeilVedHentingAvVedtak(
    status: Int,
    behandlingId: UUID,
) = ForespoerselException(
    status = status,
    code = UKJENT_FEIL_KODE,
    detail = "Ukjent feil oppsto ved henting av vedtak for behandling",
    meta = mapOf("behandlingId" to behandlingId),
)
