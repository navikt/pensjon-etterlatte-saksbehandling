package no.nav.etterlatte.beregningkafka

import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.rapidsandrivers.EVENT_NAME_KEY
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningBeregningResultat
import no.nav.etterlatte.omregning.OmregningHendelseType
import no.nav.etterlatte.omregning.OmregningKontrolltall
import no.nav.etterlatte.rapidsandrivers.BEREGNING_KEY
import no.nav.etterlatte.rapidsandrivers.EventNames
import no.nav.etterlatte.rapidsandrivers.KONTEKST_KEY
import no.nav.etterlatte.rapidsandrivers.Kontekst
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.AVKORTING_ETTER
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.AVKORTING_FOER
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.BEREGNING_BELOEP_ETTER
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.BEREGNING_BELOEP_FOER
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.BEREGNING_BRUKT_OMREGNINGSFAKTOR
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.BEREGNING_G_ETTER
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents.BEREGNING_G_FOER
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.FileNotFoundException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

internal class OmregningsHendelserTest {
    private val beregningService = mockk<BeregningService>()
    private val inspector = TestRapid().apply { OmregningHendelserBeregningRiver(this, beregningService) }

    private val behandlingId = UUID.fromString("11bf9683-4edb-403c-99da-b6ec6ff7fc31")
    private val forrigeBehandlingId = UUID.fromString("1be3d0dd-97be-4ccb-a71c-b3254ce7ae0a")

    @Test
    fun `kaller behandling med omregningsdata og legger kontrolltallene paa beregna`() {
        val request = slot<OmregningBeregningRequest>()
        coEvery { beregningService.beregnOmregning(behandlingId, capture(request)) } returns
            OmregningBeregningResultat(
                kontrolltall =
                    OmregningKontrolltall(
                        beloepFoer = 1000,
                        beloepEtter = 1050,
                        grunnbeloepFoer = 118620,
                        grunnbeloepEtter = 124028,
                        omregningsfaktor = BigDecimal("1.05000000000000"),
                        avkortingFoer = 200,
                        avkortingEtter = 210,
                    ),
            )

        inspector.sendTestMessage(fullMelding)

        assertEquals(
            OmregningBeregningRequest(
                forrigeBehandlingId = forrigeBehandlingId,
                sakType = SakType.BARNEPENSJON,
                fraDato = LocalDate.of(2023, 2, 8),
                revurderingaarsak = Revurderingaarsak.REGULERING,
                inntektsjustering = null,
            ),
            request.captured,
        )
        assertEquals(1, inspector.inspektør.size)
        val melding = inspector.inspektør.message(0)
        assertEquals(OmregningHendelseType.BEREGNA.lagEventnameForType(), melding[EVENT_NAME_KEY].asText())
        assertEquals(1000, melding[BEREGNING_BELOEP_FOER].intValue())
        assertEquals(1050, melding[BEREGNING_BELOEP_ETTER].intValue())
        assertEquals(118620, melding[BEREGNING_G_FOER].intValue())
        assertEquals(124028, melding[BEREGNING_G_ETTER].intValue())
        assertEquals(0, BigDecimal("1.05").compareTo(melding[BEREGNING_BRUKT_OMREGNINGSFAKTOR].decimalValue()))
        assertEquals(200, melding[AVKORTING_FOER].intValue())
        assertEquals(210, melding[AVKORTING_ETTER].intValue())
        assertFalse(melding.has(BEREGNING_KEY))
    }

    @Test
    fun `publiserer beregna uten kontrolltall naar behandling ikke returnerer noen`() {
        coEvery { beregningService.beregnOmregning(behandlingId, any()) } returns OmregningBeregningResultat(kontrolltall = null)

        inspector.sendTestMessage(fullMelding)

        assertEquals(1, inspector.inspektør.size)
        val melding = inspector.inspektør.message(0)
        assertEquals(OmregningHendelseType.BEREGNA.lagEventnameForType(), melding[EVENT_NAME_KEY].asText())
        assertFalse(melding.has(BEREGNING_BELOEP_FOER))
        assertFalse(melding.has(AVKORTING_FOER))
    }

    @Test
    fun `publiserer feila og ikke beregna naar behandling feiler`() {
        coEvery { beregningService.beregnOmregning(any(), any()) } throws RuntimeException("Utenfor toleransegrense")

        inspector.sendTestMessage(fullMelding)

        coVerify(exactly = 1) { beregningService.beregnOmregning(behandlingId, any()) }
        assertEquals(1, inspector.inspektør.size)
        val melding = inspector.inspektør.message(0)
        assertEquals(EventNames.FEILA.lagEventnameForType(), melding[EVENT_NAME_KEY].asText())
        assertEquals(Kontekst.OMREGNING.name, melding[KONTEKST_KEY].asText())
    }

    companion object {
        val fullMelding = readFile("/omregningshendelse.json")
    }
}

fun readFile(file: String) =
    OmregningsHendelserTest::class.java.getResource(file)?.readText()
        ?: throw FileNotFoundException("Fant ikke filen $file")
