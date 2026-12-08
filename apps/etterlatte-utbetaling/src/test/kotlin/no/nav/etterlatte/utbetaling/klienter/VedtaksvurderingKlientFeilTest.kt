package no.nav.etterlatte.utbetaling.klienter

import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.post
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

class VedtaksvurderingKlientFeilTest {
    private val behandlingId = UUID.randomUUID()

    @Test
    fun `4xx fra behandling videresendes med kode og melding fra behandling`() =
        runBlocking<Unit> {
            val feil =
                responseException(
                    HttpStatusCode.BadRequest,
                    """{"status":400,"detail":"Det mangler forventet inntekt for 2027.","code":"VEDTAKSVURDERING_MANGLER_INNTEKTSAAR","meta":null}""",
                ).tilForespoerselExceptionForVedtak(behandlingId)

            feil.status shouldBe 400
            feil.code shouldBe "VEDTAKSVURDERING_MANGLER_INNTEKTSAAR"
            feil.detail shouldBe "Det mangler forventet inntekt for 2027."
        }

    @Test
    fun `4xx uten parsebar feilrespons gir ukjent feil med samme status`() =
        runBlocking<Unit> {
            val feil =
                responseException(HttpStatusCode.Conflict, "ikke json").tilForespoerselExceptionForVedtak(behandlingId)

            feil.status shouldBe 409
            feil.code shouldBe "UKJENT_FEIL_HENTING_AV_VEDTAKSVURDERING"
        }

    @Test
    fun `5xx fra behandling gir ukjent feil`() =
        runBlocking<Unit> {
            val feil =
                responseException(
                    HttpStatusCode.InternalServerError,
                    """{"status":500,"detail":"Intern feil","code":"INTERNFEIL","meta":null}""",
                ).tilForespoerselExceptionForVedtak(behandlingId)

            feil.status shouldBe 500
            feil.code shouldBe "UKJENT_FEIL_HENTING_AV_VEDTAKSVURDERING"
            feil.detail shouldBe "Ukjent feil oppsto ved henting av vedtak for behandling"
        }

    private fun responseException(
        status: HttpStatusCode,
        body: String,
    ): ResponseException {
        val client =
            HttpClient(MockEngine) {
                expectSuccess = true
                engine {
                    addHandler {
                        respond(
                            content = body,
                            status = status,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }
            }
        return assertThrows<ResponseException> { runBlocking { client.post("http://behandling/api/vedtak") } }
    }
}
