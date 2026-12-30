package no.nav.etterlatte.beregningkafka

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningBeregningResultat
import java.time.Duration
import java.util.UUID

class BeregningService(
    private val beregningApp: HttpClient,
    private val url: String,
) {
    suspend fun beregnOmregning(
        behandlingId: UUID,
        request: OmregningBeregningRequest,
    ): OmregningBeregningResultat =
        beregningApp
            .post("$url/api/beregning/omregning/$behandlingId") {
                contentType(ContentType.Application.Json)
                setBody(request)
                // Ett kall gjør hele omregningsberegningen og kan ta lenger tid enn standard timeout
                timeout {
                    requestTimeoutMillis = OMREGNING_TIMEOUT.toMillis()
                    socketTimeoutMillis = OMREGNING_TIMEOUT.toMillis()
                }
            }.body()

    private companion object {
        val OMREGNING_TIMEOUT: Duration = Duration.ofSeconds(60)
    }
}
