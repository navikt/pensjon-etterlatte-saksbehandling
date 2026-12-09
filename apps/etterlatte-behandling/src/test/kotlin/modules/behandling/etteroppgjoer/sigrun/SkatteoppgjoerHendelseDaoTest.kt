package no.nav.etterlatte.modules.behandling.etteroppgjoer.sigrun

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.etterlatte.ConnectionAutoclosingTest
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.User
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.ExtendWith
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ExtendWith(DatabaseExtension::class)
class SkatteoppgjoerHendelseDaoTest(
    val dataSource: DataSource,
) {
    private lateinit var sakSkrivDao: SakSkrivDao
    private lateinit var skatteoppgjoerHendelserDao: SkatteoppgjoerHendelserDao

    @BeforeAll
    fun setup() {
        sakSkrivDao = SakSkrivDao(SakendringerDao(ConnectionAutoclosingTest(dataSource)))
        skatteoppgjoerHendelserDao = SkatteoppgjoerHendelserDao(ConnectionAutoclosingTest(dataSource))

        nyKontekstMedBrukerOgDatabase(
            mockk<User>().also { every { it.name() } returns this::class.java.simpleName },
            dataSource,
        )
    }

    @BeforeEach
    fun resetTabell() {
        dataSource.connection.use {
            it.prepareStatement("""TRUNCATE TABLE etteroppgjoer_hendelse_kjoering CASCADE""").executeUpdate()
        }
    }

    @Test
    fun `skal lagre kjoering og hente siste kjoering`() {
        val sisteRegistreringstidspunkt = Tidspunkt.now()

        for (sekvensnummer in 1..5) {
            val kjoering =
                HendelserKjoering(
                    sisteSekvensnummer = sekvensnummer.toLong(),
                    antallHendelser = 100 + sekvensnummer,
                    antallRelevante = 10 + sekvensnummer,
                    sisteRegistreringstidspunkt =
                        if (sekvensnummer == 5) sisteRegistreringstidspunkt else null,
                )

            skatteoppgjoerHendelserDao.lagreKjoering(kjoering)
        }

        with(skatteoppgjoerHendelserDao.hentSisteKjoering()) {
            sisteSekvensnummer shouldBe 5
            antallHendelser shouldBe 105
            antallRelevante shouldBe 15
            nesteSekvensnummer() shouldBe 6
            sisteRegistreringstidspunkt shouldBe sisteRegistreringstidspunkt
        }
    }
}
