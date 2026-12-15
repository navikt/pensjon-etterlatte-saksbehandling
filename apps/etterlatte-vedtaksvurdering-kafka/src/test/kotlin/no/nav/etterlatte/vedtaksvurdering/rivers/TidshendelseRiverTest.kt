package no.nav.etterlatte.vedtaksvurdering.rivers

import com.github.navikt.tbd_libs.rapids_and_rivers.JsonMessage
import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.JacksonConverter
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.rapidsandrivers.EVENT_NAME_KEY
import no.nav.etterlatte.libs.common.revurdering.TRE_AARS_OPPHOER_AVBRUTT
import no.nav.etterlatte.libs.common.toJson
import no.nav.etterlatte.libs.common.vedtak.LoependeYtelseDTO
import no.nav.etterlatte.libs.common.vedtak.VedtakAldersovergangStepEvents
import no.nav.etterlatte.libs.common.vedtak.VedtakAldersovergangStepEvents.VURDERT_LOEPENDE_YTELSE
import no.nav.etterlatte.rapidsandrivers.BEHANDLING_ID_KEY
import no.nav.etterlatte.rapidsandrivers.DATO_KEY
import no.nav.etterlatte.rapidsandrivers.DRYRUN
import no.nav.etterlatte.rapidsandrivers.EventNames
import no.nav.etterlatte.rapidsandrivers.HENDELSE_DATA_KEY
import no.nav.etterlatte.rapidsandrivers.SAK_ID_KEY
import no.nav.etterlatte.rapidsandrivers.TIDSHENDELSE_ID_KEY
import no.nav.etterlatte.rapidsandrivers.TIDSHENDELSE_STEG_KEY
import no.nav.etterlatte.rapidsandrivers.TIDSHENDELSE_TYPE_KEY
import no.nav.etterlatte.vedtaksvurdering.VedtakOgRapid
import no.nav.etterlatte.vedtaksvurdering.VedtakService
import no.nav.etterlatte.vedtaksvurdering.VedtakServiceImpl
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.Month
import java.util.UUID

class TidshendelseRiverTest {
    private val vedtakService = mockk<VedtakService>()

    private val inspector = TestRapid().apply { TidshendelseRiver(this, vedtakService) }

    private val sakId = randomSakId()
    private val behandlingId = UUID.randomUUID()
    private val datoFom = LocalDate.of(2024, Month.FEBRUARY, 1)
    private val datoFomJanuar2024 = LocalDate.of(2024, Month.JANUARY, 1)

    @Test
    fun `skal lese melding og sjekke loepende ytelse`() {
        every { vedtakService.harLoependeYtelserFra(sakId, datoFom.plusMonths(1)) } returns
            LoependeYtelseDTO(
                erLoepende = true,
                underSamordning = false,
                dato = datoFom,
                behandlingId = behandlingId,
            )
        every {
            vedtakService.harLoependeYtelserFra(
                sakId,
                datoFomJanuar2024,
            )
        } returns
            LoependeYtelseDTO(
                erLoepende = true,
                underSamordning = false,
                dato = datoFomJanuar2024,
                behandlingId = behandlingId,
            )

        val melding =
            JsonMessage.newMessage(
                EventNames.TIDSHENDELSE.name,
                mapOf(
                    TIDSHENDELSE_STEG_KEY to VedtakAldersovergangStepEvents.IDENTIFISERT_SAK.name,
                    TIDSHENDELSE_TYPE_KEY to "AO_BP20",
                    TIDSHENDELSE_ID_KEY to "123-123-123",
                    SAK_ID_KEY to sakId,
                    DATO_KEY to datoFom,
                    DRYRUN to false,
                ),
            )

        with(inspector.apply { sendTestMessage(melding.toJson()) }.inspektør) {
            size shouldBe 1
            field(0, EVENT_NAME_KEY).asString() shouldBe EventNames.TIDSHENDELSE.name
            field(0, TIDSHENDELSE_STEG_KEY).asString() shouldBe VURDERT_LOEPENDE_YTELSE.name
            field(0, TIDSHENDELSE_TYPE_KEY).asString() shouldBe "AO_BP20"
            field(0, TIDSHENDELSE_ID_KEY).asString() shouldBe "123-123-123"
            field(0, HENDELSE_DATA_KEY)["loependeYtelse"].asBoolean() shouldBe true
            field(
                0,
                HENDELSE_DATA_KEY,
            )["loependeYtelse_januar2024_behandlingId"].asString() shouldBe behandlingId.toString()
            field(0, DRYRUN).asBoolean() shouldBe false
        }

        verify { vedtakService.harLoependeYtelserFra(sakId, datoFom.plusMonths(1)) }
        verify { vedtakService.harLoependeYtelserFra(sakId, datoFomJanuar2024) }
    }

    @Test
    fun `skal lese melding og returnere negativt svar for loepende ytelse`() {
        every { vedtakService.harLoependeYtelserFra(sakId, datoFom.plusMonths(1)) } returns
            LoependeYtelseDTO(erLoepende = false, underSamordning = false, dato = datoFom)

        val melding =
            JsonMessage.newMessage(
                EventNames.TIDSHENDELSE.name,
                mapOf(
                    TIDSHENDELSE_STEG_KEY to VedtakAldersovergangStepEvents.IDENTIFISERT_SAK.name,
                    TIDSHENDELSE_TYPE_KEY to "AO_BP20",
                    TIDSHENDELSE_ID_KEY to "432-987-234",
                    SAK_ID_KEY to sakId,
                    DATO_KEY to datoFom,
                    DRYRUN to true,
                ),
            )

        with(inspector.apply { sendTestMessage(melding.toJson()) }.inspektør) {
            size shouldBe 1
            field(0, EVENT_NAME_KEY).asString() shouldBe EventNames.TIDSHENDELSE.name
            field(0, TIDSHENDELSE_STEG_KEY).asString() shouldBe VURDERT_LOEPENDE_YTELSE.name
            field(0, TIDSHENDELSE_TYPE_KEY).asString() shouldBe "AO_BP20"
            field(0, TIDSHENDELSE_ID_KEY).asString() shouldBe "432-987-234"
            field(0, HENDELSE_DATA_KEY)["loependeYtelse"].asBoolean() shouldBe false
            field(0, DRYRUN).asBoolean() shouldBe true
        }

        verify { vedtakService.harLoependeYtelserFra(sakId, datoFom.plusMonths(1)) }
    }

    @Test
    fun `vilkaarsvurdert skal gaa til fattet og attestert vedtak`() {
        every {
            vedtakService.opprettVedtakFattOgAttester(
                sakId,
                behandlingId,
            )
        } returns mockk<VedtakOgRapid>(relaxed = true)

        val melding =
            JsonMessage.newMessage(
                EventNames.TIDSHENDELSE.name,
                mapOf(
                    TIDSHENDELSE_STEG_KEY to VedtakAldersovergangStepEvents.VILKAARSVURDERT.name,
                    TIDSHENDELSE_TYPE_KEY to "AO_BP20",
                    TIDSHENDELSE_ID_KEY to UUID.randomUUID().toString(),
                    SAK_ID_KEY to sakId,
                    DATO_KEY to datoFom,
                    DRYRUN to false,
                    BEHANDLING_ID_KEY to behandlingId,
                ),
            )

        with(inspector.apply { sendTestMessage(melding.toJson()) }.inspektør) {
            size shouldBe 3 // 1 for vedtak fattet, 1 for attestert, 1 for original melding (med nytt steg)
            field(2, EVENT_NAME_KEY).asString() shouldBe EventNames.TIDSHENDELSE.name
            field(2, TIDSHENDELSE_STEG_KEY).asString() shouldBe VedtakAldersovergangStepEvents.VEDTAK_ATTESTERT.name
        }

        verify { vedtakService.opprettVedtakFattOgAttester(sakId, behandlingId) }
    }

    @Test
    fun `avbrutt treårsopphør fullfører hendelsen uten å publisere vedtak`() {
        val engine =
            MockEngine { request ->
                request.url.encodedPath shouldBe "/api/vedtak/${sakId.sakId}/$behandlingId/automatisk"
                respond(
                    ExceptionResponse(409, "Behandlingen er avbrutt", TRE_AARS_OPPHOER_AVBRUTT, null).toJson(),
                    HttpStatusCode.Conflict,
                    headersOf("Content-Type", ContentType.Application.Json.toString()),
                )
            }
        HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) {
                register(ContentType.Application.Json, JacksonConverter(objectMapper))
            }
        }.use { client ->
            val rapid = TestRapid().apply { TidshendelseRiver(this, VedtakServiceImpl(client, "http://test")) }
            val hendelseId = UUID.randomUUID().toString()
            val melding =
                JsonMessage.newMessage(
                    EventNames.TIDSHENDELSE.name,
                    mapOf(
                        TIDSHENDELSE_STEG_KEY to VedtakAldersovergangStepEvents.VILKAARSVURDERT.name,
                        TIDSHENDELSE_TYPE_KEY to "OMS_DOED_3AAR",
                        TIDSHENDELSE_ID_KEY to hendelseId,
                        SAK_ID_KEY to sakId,
                        DATO_KEY to datoFom,
                        DRYRUN to false,
                        BEHANDLING_ID_KEY to behandlingId,
                    ),
                )

            rapid.sendTestMessage(melding.toJson())

            with(rapid.inspektør) {
                size shouldBe 1
                field(0, TIDSHENDELSE_ID_KEY).asString() shouldBe hendelseId
                field(0, TIDSHENDELSE_STEG_KEY).asString() shouldBe VedtakAldersovergangStepEvents.HOPPET_OVER.name
                field(0, HENDELSE_DATA_KEY)["hoppOverAarsak"].asString() shouldBe TRE_AARS_OPPHOER_AVBRUTT
            }
        }
    }
}
