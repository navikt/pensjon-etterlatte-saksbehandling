package no.nav.etterlatte.utbetaling.simulering

import com.typesafe.config.Config
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.timeout
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import no.nav.etterlatte.libs.common.feilhaandtering.ForespoerselException
import no.nav.etterlatte.libs.common.logging.getCorrelationId
import no.nav.etterlatte.libs.common.logging.sikkerlogger
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.system.os.tjenester.simulerfpservice.simulerfpserviceservicetypes.SimulerBeregningRequest
import no.nav.system.os.tjenester.simulerfpservice.simulerfpserviceservicetypes.SimulerBeregningResponse
import org.slf4j.LoggerFactory
import tools.jackson.core.JsonParser
import tools.jackson.core.StreamWriteFeature
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.cfg.EnumFeature
import tools.jackson.databind.deser.std.StdScalarDeserializer
import tools.jackson.databind.module.SimpleModule
import tools.jackson.module.kotlin.jacksonMapperBuilder
import tools.jackson.module.kotlin.readValue
import java.io.IOException
import java.time.Duration
import java.util.concurrent.CancellationException

private typealias RequestWrapper = no.nav.system.os.tjenester.simulerfpservice.simulerfpservicegrensesnitt.SimulerBeregningRequest
private typealias ResponseWrapper = no.nav.system.os.tjenester.simulerfpservice.simulerfpservicegrensesnitt.SimulerBeregningResponse

fun simuleringObjectMapper(): ObjectMapper =
    jacksonMapperBuilder()
        .disable(DateTimeFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
        .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
        .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
        .addModule(StringTrimModule())
        .build()

class SimuleringOsKlient(
    config: Config,
    private val client: HttpClient,
    private val objectMapper: ObjectMapper,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)
    private val sikkerlogg = sikkerlogger()

    private val url = config.getString("etterlatteproxy.url")

    suspend fun simuler(request: SimulerBeregningRequest): SimulerBeregningResponse {
        logger.info("Kaller simuleringstjeneste i Oppdrag (via proxy)")

        val response =
            client.post("$url/simuleringoppdrag/simulerberegning") {
                contentType(ContentType.Application.Json)
                setBody(
                    no.nav.etterlatte.utbetaling.simulering.RequestWrapper().apply {
                        this.request = request
                    },
                )
                timeout {
                    requestTimeoutMillis = Duration.ofSeconds(30).toMillis()
                    socketTimeoutMillis = Duration.ofSeconds(30).toMillis()
                    connectTimeoutMillis = Duration.ofSeconds(30).toMillis()
                }
                retry {
                    retryOnServerErrors(maxRetries = 2)
                    retryOnExceptionIf { _, cause -> cause !is ResponseException && cause !is CancellationException }
                }
            }
        if (!response.status.isSuccess()) {
            sikkerlogg.error("Simulering mot oppdrag feilet med status ${response.status}: ${response.bodyAsText()}")
            throw SimuleringOsKlientException(
                response.status,
                "Simulering mot Oppdrag feilet. Se hele feilen i sikkerlogg",
            )
        } else {
            return response.body<String>().let {
                objectMapper.readValue<ResponseWrapper>(it).response
                    ?: SimulerBeregningResponse()
            }
        }
    }
}

class SimuleringOsKlientException(
    statusCode: HttpStatusCode,
    override val message: String,
) : ForespoerselException(
        status = statusCode.value,
        code = "SIMULERING_OPPDRAG_FEIL",
        detail = message,
        meta =
            mapOf(
                "correlation-id" to getCorrelationId(),
                "tidspunkt" to Tidspunkt.now(),
            ),
    )

internal class StringTrimModule : SimpleModule("string-trim-module") {
    init {
        addDeserializer(
            String::class.java,
            object : StdScalarDeserializer<String?>(
                String::class.java,
            ) {
                @Throws(IOException::class)
                override fun deserialize(
                    jsonParser: JsonParser,
                    ctx: DeserializationContext,
                ): String = jsonParser.valueAsString.trim { it <= ' ' }
            },
        )
    }
}
