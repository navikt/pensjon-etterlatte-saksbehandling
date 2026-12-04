package no.nav.etterlatte.testdata.features.opprettFamilie

import io.kotest.matchers.shouldBe
import io.ktor.client.request.forms.submitForm
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.etterlatte.testdata.dolly.BestillingStatus
import no.nav.etterlatte.testdata.dolly.DollyInterface
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullAndEmptySource
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.LocalDate
import java.time.LocalDateTime

class OpprettFamilieTest {
    private val dollyService = mockk<DollyInterface>()
    private val bestilling = slot<String>()
    private val objectMapper = jacksonObjectMapper()

    @Test
    fun `sender valgt doedsdato til Dolly`() =
        testApplication {
            application {
                routing(OpprettFamilie(dollyService, dev = true).routes)
            }
            every { dollyService.hentTestGruppeId(any(), any()) } returns 1L
            every { dollyService.opprettBestilling(capture(bestilling), 1L, any()) } returns BestillingStatus(1L, true)

            val response = client.submitForm("/opprett", parametere("2023-02-15"))

            response.status shouldBe HttpStatusCode.OK
            hentDoedsdato().toLocalDate() shouldBe LocalDate.of(2023, 2, 15)
        }

    @ParameterizedTest
    @NullAndEmptySource
    fun `beholder standard doedsdato naar dato mangler eller er tom`(doedsdato: String?) =
        testApplication {
            application {
                routing(OpprettFamilie(dollyService, dev = true).routes)
            }
            every { dollyService.hentTestGruppeId(any(), any()) } returns 1L
            every { dollyService.opprettBestilling(capture(bestilling), 1L, any()) } returns BestillingStatus(1L, true)

            val tidligst = LocalDateTime.now().minusDays(7)
            val response = client.submitForm("/opprett", parametere(doedsdato))
            val senest = LocalDateTime.now().minusDays(7)

            response.status shouldBe HttpStatusCode.OK
            hentDoedsdato().let { !it.isBefore(tidligst) && !it.isAfter(senest) } shouldBe true
        }

    @Test
    fun `avviser ugyldig doedsdato uten aa opprette bestilling`() =
        testApplication {
            application {
                routing(OpprettFamilie(dollyService, dev = true).routes)
            }

            val response = client.submitForm("/opprett", parametere("2023-02-30"))

            response.status shouldBe HttpStatusCode.BadRequest
            verify(exactly = 0) { dollyService.opprettBestilling(any(), any(), any()) }
        }

    private fun hentDoedsdato(): LocalDateTime =
        LocalDateTime.parse(
            objectMapper.readTree(bestilling.captured).at("/pdldata/person/doedsfall/0/doedsdato").asString(),
        )

    private fun parametere(doedsdato: String?): Parameters =
        Parameters.build {
            append("gjenlevendeAlder", "40")
            append("helsoesken", "0")
            append("halvsoeskenAvdoed", "0")
            doedsdato?.let { append("doedsdato", it) }
        }
}
