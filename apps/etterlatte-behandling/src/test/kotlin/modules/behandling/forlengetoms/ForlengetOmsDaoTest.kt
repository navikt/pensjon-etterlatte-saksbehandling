package no.nav.etterlatte.modules.behandling.forlengetoms

import io.kotest.matchers.shouldBe
import no.nav.etterlatte.ConnectionAutoclosingTest
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.modules.behandling.BehandlingDao
import no.nav.etterlatte.modules.behandling.kommerbarnettilgode.KommerBarnetTilGodeDao
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingDao
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.opprettBehandling
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import java.sql.SQLException
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.sql.DataSource

@ExtendWith(DatabaseExtension::class)
class ForlengetOmsDaoTest(
    ds: DataSource,
) {
    private val connection = ConnectionAutoclosingTest(ds)
    private val dao = ForlengetOmsDao(connection)
    private val sakDao = SakSkrivDao(SakendringerDao(connection))
    private val behandlingDao =
        BehandlingDao(
            KommerBarnetTilGodeDao(connection),
            RevurderingDao(connection),
            connection,
        )
    private val kilde = Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now())
    private val utdanning =
        ForlengetOmsAktivitet.Utdanning("Skole", "Studium", JaNei.JA, YearMonth.of(2027, 1), YearMonth.of(2027, 6))

    @Test
    fun `lagrer og henter relevante svar for alle aktivitetstyper`() {
        val aktiviteter =
            listOf(
                utdanning to ForlengetOmsUtfall.INNVILGELSE,
                ForlengetOmsAktivitet.ArbeidsrettetTiltak(
                    "Tiltak",
                    Tiltaksomfang.DELTID,
                    JaNei.NEI,
                    YearMonth.of(2027, 1),
                    YearMonth.of(2027, 6),
                ) to
                    ForlengetOmsUtfall.INNVILGELSE,
                ForlengetOmsAktivitet.IngenAktivitet to ForlengetOmsUtfall.AVSLAG,
            )

        aktiviteter.forEach { (aktivitet, utfall) ->
            val behandlingId = nyBehandling()
            dao.hentAktivitetOgUtfall(behandlingId) shouldBe null

            dao.lagreAktivitet(behandlingId, aktivitet, "Begrunnelse", kilde)

            dao.hentAktivitetOgUtfall(behandlingId) shouldBe
                AktivitetOgUtfall(behandlingId, aktivitet, "Begrunnelse", null, null, kilde, kilde)

            dao.lagreUtfall(behandlingId, utfall, "Vedtaksperiode", kilde)

            dao.hentAktivitetOgUtfall(behandlingId) shouldBe
                AktivitetOgUtfall(behandlingId, aktivitet, "Begrunnelse", utfall, "Vedtaksperiode", kilde, kilde)
        }
    }

    @Test
    fun `ny vurdering av aktivitet fjerner utfall, oppdaterer endret og beholder opprettet`() {
        val behandlingId = nyBehandling()
        dao.lagreAktivitet(behandlingId, utdanning, "Begrunnelse", kilde)
        dao.lagreUtfall(behandlingId, ForlengetOmsUtfall.INNVILGELSE, "Vedtaksperiode", kilde)

        val lagretAv = Grunnlagsopplysning.Saksbehandler("Z654321", kilde.tidspunkt.plus(1, ChronoUnit.HOURS))
        dao.lagreAktivitet(behandlingId, ForlengetOmsAktivitet.IngenAktivitet, "Ny begrunnelse", lagretAv)

        dao.hentAktivitetOgUtfall(behandlingId) shouldBe
            AktivitetOgUtfall(
                behandlingId,
                ForlengetOmsAktivitet.IngenAktivitet,
                "Ny begrunnelse",
                null,
                "Vedtaksperiode",
                kilde,
                lagretAv,
            )
    }

    @Test
    fun `kan ikke lagre vurdering uten tilhoerende behandling`() {
        val behandlingId = UUID.randomUUID()

        assertThrows<SQLException> {
            dao.lagreAktivitet(behandlingId, utdanning, "Begrunnelse", kilde)
        }
        dao.hentAktivitetOgUtfall(behandlingId) shouldBe null
    }

    @Test
    fun `kan ikke lagre utfall uten vurdering av aktivitet`() {
        val behandlingId = nyBehandling()

        assertThrows<Exception> {
            dao.lagreUtfall(behandlingId, ForlengetOmsUtfall.AVSLAG, "Vedtaksperiode", kilde)
        }
        dao.hentAktivitetOgUtfall(behandlingId) shouldBe null
    }

    private fun nyBehandling(): UUID {
        val sak = sakDao.opprettSak("12345678901", SakType.OMSTILLINGSSTOENAD, Enheter.defaultEnhet.enhetNr)
        val behandling =
            opprettBehandling(
                type = BehandlingType.REVURDERING,
                sakId = sak.id,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
            )
        behandlingDao.opprettBehandling(behandling)
        return behandling.id
    }
}
