package no.nav.etterlatte.brukerdialog.soeknad.pdf

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.PDFMal
import no.nav.etterlatte.libs.common.logging.CORRELATION_ID
import no.nav.etterlatte.libs.common.logging.getCorrelationId
import no.nav.etterlatte.libs.common.toJsonNode
import org.slf4j.LoggerFactory

class PdfGeneratorKlient(
    private val klient: HttpClient,
    private val apiUrl: String,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    suspend fun genererPdf(
        payload: PDFMal,
        mal: String,
    ): ByteArray {
        logger.info("Genererer PDF med ey-pdfgenrs (mal=$mal)")

        val respons =
            klient.post("$apiUrl/$mal") {
                header(CORRELATION_ID, getCorrelationId())
                contentType(ContentType.Application.Json)
                setBody(TextContent(payload.toJsonNode().toPrettyString(), ContentType.Application.Json))
            }

        // Klienten forventer ikke suksess, så uten denne sjekken blir feilmeldingen fra pdfgenrs sendt videre som PDF
        if (!respons.status.isSuccess()) {
            throw ResponseException(respons, respons.bodyAsText())
        }

        return respons.body()
    }
}
