 package no.nav.etterlatte.brukerdialog.soeknad

import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import org.junit.jupiter.api.Test

internal class SoeknadSkyggeRiverTest {
    private val toggles = mockk<FeatureToggleService> { every { isEnabled(any(), any()) } returns false }
    private val rapid = TestRapid().apply { SoeknadSkyggeRiver(this, mockk(), toggles) }

    @Test
    fun `slipper ikke gjennom kompatibilitetsevent fra prosesseringsloepet i innsendt-soeknad`() {
        rapid.sendTestMessage(melding(""","@mottaksflyt":"PROSESSERING""""))
        verify(exactly = 0) { toggles.isEnabled(any(), any()) }

        rapid.sendTestMessage(melding(""))
        verify(exactly = 1) { toggles.isEnabled(any(), any()) }
    }

    private fun melding(ekstra: String) =
        """{"@event_name":"soeknad_innsendt","@lagret_soeknad_id":1,"@fnr_soeker":"1","@skjema_info":{}$ekstra}"""
}
