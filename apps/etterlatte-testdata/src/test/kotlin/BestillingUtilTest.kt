package no.nav.etterlatte.testdata.features.dolly

import io.kotest.matchers.shouldBe
import no.nav.etterlatte.testdata.dolly.BestillingRequest
import org.junit.jupiter.api.Test
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.LocalDateTime

class BestillingUtilTest {
    @Test
    fun `beholder antall dager siden doedsfall for automatiske bestillinger`() {
        val request =
            BestillingRequest(
                helsoesken = 0,
                halvsoeskenAvdoed = 0,
                gruppeId = 1L,
                antall = 1,
                antallDagerSidenDoedsfall = 100,
            )
        val tidligst = LocalDateTime.now().minusDays(100)

        val bestilling = generererBestilling(request)

        val senest = LocalDateTime.now().minusDays(100)
        val doedsdato =
            LocalDateTime.parse(
                jacksonObjectMapper().readTree(bestilling).at("/pdldata/person/doedsfall/0/doedsdato").asString(),
            )
        (!doedsdato.isBefore(tidligst) && !doedsdato.isAfter(senest)) shouldBe true
    }
}
