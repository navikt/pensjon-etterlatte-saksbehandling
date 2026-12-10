package no.nav.etterlatte.behandling.forlengetoms

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.behandling.BehandlingDao
import no.nav.etterlatte.behandling.BehandlingService
import no.nav.etterlatte.behandling.domain.Revurdering
import no.nav.etterlatte.behandling.domain.TilstandException
import no.nav.etterlatte.behandling.kommerbarnettilgode.KommerBarnetTilGodeDao
import no.nav.etterlatte.behandling.revurdering.RevurderingDao
import no.nav.etterlatte.behandling.revurdering.RevurderingService
import no.nav.etterlatte.behandling.revurdering.RevurderingToggle
import no.nav.etterlatte.common.ConnectionAutoclosingImpl
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.Virkningstidspunkt
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Delvilkaar
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Lovreferanse
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Utfall
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Vilkaar
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarType
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarVurderingData
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Vilkaarsvurdering
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingMedBehandlingGrunnlagsversjon
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingResultat
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import no.nav.etterlatte.opprettBehandling
import no.nav.etterlatte.revurdering
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID
import javax.sql.DataSource

@ExtendWith(DatabaseExtension::class)
class ForlengetOmsServiceTest(
    private val ds: DataSource,
) {
    private val connection = ConnectionAutoclosingImpl(ds)
    private val dao = ForlengetOmsDao(connection)
    private val revurderingDao = RevurderingDao(connection)
    private val behandlingDao = BehandlingDao(KommerBarnetTilGodeDao(connection), revurderingDao, connection)
    private val behandlingService = mockk<BehandlingService>()
    private val vilkaarsvurderingService = mockk<VilkaarsvurderingService>()
    private val toggles = mockk<FeatureToggleService>()
    private val bruker = mockk<BrukerTokenInfo>()
    private val revurderingService =
        RevurderingService(
            oppgaveService = mockk(),
            grunnlagService = mockk(),
            behandlingHendelser = mockk(),
            behandlingDao = behandlingDao,
            hendelseDao = mockk(),
            kommerBarnetTilGodeService = mockk(),
            revurderingDao = revurderingDao,
            aktivitetspliktDao = mockk(),
            aktivitetspliktKopierService = mockk(),
            featureToggleService = toggles,
        )
    private val service = ForlengetOmsService(dao, behandlingService, revurderingService, vilkaarsvurderingService, toggles)
    private val periode = RevurderingInfo.ForlengetOms(YearMonth.of(2027, 1), YearMonth.of(2027, 6))
    private val aktivitetRequest =
        LagreForlengetOmsAktivitet(
            aktivitet = ForlengetOmsAktivitet.Utdanning("Skole", "Studium", JaNei.JA),
            begrunnelse = "Begrunnelse",
            fom = periode.fom,
            tom = periode.tom,
        )
    private val innvilgelse = LagreForlengetOmsUtfall(ForlengetOmsUtfall.INNVILGELSE)
    private val avslag = LagreForlengetOmsUtfall(ForlengetOmsUtfall.AVSLAG)
    private lateinit var behandlingId: UUID
    private lateinit var vilkaarsvurdering: Vilkaarsvurdering

    @BeforeEach
    fun setup() {
        nyKontekstMedBrukerOgDatabase(mockSaksbehandler("Z123456"), ds)
        every { bruker.ident() } returns "Z123456"
        every { toggles.isEnabled(RevurderingToggle.FORLENGET_OMS, false) } returns true
        inTransaction {
            val sak =
                SakSkrivDao(SakendringerDao(connection)).opprettSak(
                    "12345678901",
                    SakType.OMSTILLINGSSTOENAD,
                    Enheter.defaultEnhet.enhetNr,
                )
            val behandling =
                opprettBehandling(
                    BehandlingType.REVURDERING,
                    sak.id,
                    revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                    virkningstidspunkt = null,
                )
            behandlingDao.opprettBehandling(behandling)
            behandlingId = behandling.id
        }
        vilkaarsvurdering =
            Vilkaarsvurdering(
                behandlingId = behandlingId,
                grunnlagVersjon = 1,
                virkningstidspunkt = null,
                vilkaar =
                    listOf(
                        Vilkaar(
                            hovedvilkaar =
                                Delvilkaar(
                                    type = VilkaarType.OMS_DAGENS_SIVILSTAND,
                                    lovreferanse = Lovreferanse(""),
                                    resultat = Utfall.IKKE_OPPFYLT,
                                ),
                            vurdering = VilkaarVurderingData("Begrunnelse", LocalDateTime.now(), "Z123456"),
                        ),
                    ),
            )
        every { behandlingService.hentBehandling(behandlingId) } answers { behandlingDao.hentBehandling(behandlingId) }
        coEvery { behandlingService.erGyldigVirkningstidspunkt(behandlingId, any(), false) } returns true
        coEvery {
            behandlingService.oppdaterVirkningstidspunkt(behandlingId, any(), bruker, any(), any())
        } answers {
            val virkningstidspunkt =
                Virkningstidspunkt.create(secondArg(), arg(3), null, Grunnlagsopplysning.Saksbehandler.create("Z123456"))
            val behandling = behandlingDao.hentBehandling(behandlingId)!!.oppdaterVirkningstidspunkt(virkningstidspunkt)
            behandlingDao.lagreNyttVirkningstidspunkt(behandlingId, virkningstidspunkt)
            behandlingDao.lagreStatus(behandling)
            virkningstidspunkt
        }
        every { vilkaarsvurderingService.hentVilkaarsvurdering(behandlingId) } answers { vilkaarsvurdering }
        every { vilkaarsvurderingService.oppdaterTotalVurdering(behandlingId, bruker, any()) } answers {
            vilkaarsvurdering = vilkaarsvurdering.copy(resultat = thirdArg<VilkaarsvurderingResultat>())
            behandlingDao.lagreStatus(behandlingDao.hentBehandling(behandlingId)!!.tilVilkaarsvurdert())
            VilkaarsvurderingMedBehandlingGrunnlagsversjon(vilkaarsvurdering, 1)
        }
    }

    @AfterEach
    fun cleanup() {
        Kontekst.remove()
    }

    private fun lagreAktivitet(request: LagreForlengetOmsAktivitet = aktivitetRequest) =
        inTransaction { runBlocking { service.lagreAktivitet(behandlingId, request, bruker) } }

    private fun lagreUtfall(request: LagreForlengetOmsUtfall = innvilgelse) =
        inTransaction { service.lagreUtfall(behandlingId, request, bruker) }

    private fun hentRevurdering() = inTransaction { behandlingDao.hentBehandling(behandlingId) as Revurdering }

    @Test
    fun `lagring av aktivitet setter periode og fra og med-maaned som virkningstidspunkt`() {
        val lagret = lagreAktivitet()

        lagret.vurdering.aktivitet shouldBe aktivitetRequest.aktivitet
        lagret.vurdering.begrunnelse shouldBe aktivitetRequest.begrunnelse
        lagret.vurdering.utfall shouldBe null
        lagret.periode shouldBe periode
        lagret.virkningstidspunkt.dato shouldBe periode.fom
        val behandling = hentRevurdering()
        behandling.virkningstidspunkt?.dato shouldBe periode.fom
        behandling.opphoerFraOgMed shouldBe periode.tom.plusMonths(1)
        behandling.revurderingInfo?.revurderingInfo shouldBe periode
        behandling.status shouldBe BehandlingStatus.OPPRETTET
        inTransaction { service.hentAktivitetOgUtfall(behandlingId) shouldBe lagret.vurdering }
    }

    @Test
    fun `uendret fra og med-maaned oppdaterer ikke virkningstidspunktet paa nytt`() {
        lagreAktivitet()
        lagreAktivitet(aktivitetRequest.copy(begrunnelse = "Ny begrunnelse"))

        coVerify(exactly = 1) { behandlingService.oppdaterVirkningstidspunkt(behandlingId, periode.fom, bruker, any(), any()) }

        val nyFom = periode.fom.plusMonths(1)
        lagreAktivitet(aktivitetRequest.copy(fom = nyFom))

        coVerify(exactly = 1) { behandlingService.oppdaterVirkningstidspunkt(behandlingId, nyFom, bruker, any(), any()) }
        hentRevurdering().virkningstidspunkt?.dato shouldBe nyFom
    }

    @Test
    fun `ingen aktivitet uten til dato fjerner en tidligere lagret periode`() {
        lagreAktivitet()

        val lagret =
            lagreAktivitet(aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.IngenAktivitet, tom = null))

        lagret.periode shouldBe null
        val behandling = hentRevurdering()
        behandling.opphoerFraOgMed shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
        behandling.virkningstidspunkt?.dato shouldBe periode.fom
    }

    @Test
    fun `ugyldig virkningstidspunkt lagrer ingenting`() {
        coEvery { behandlingService.erGyldigVirkningstidspunkt(behandlingId, any(), false) } returns false

        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }

        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
        val behandling = hentRevurdering()
        behandling.virkningstidspunkt shouldBe null
        behandling.opphoerFraOgMed shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
    }

    @Test
    fun `ufullstendig vurdering av aktivitet avvises`() {
        val ugyldige =
            listOf(
                aktivitetRequest.copy(begrunnelse = " "),
                aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.Utdanning(" ", "Studium", JaNei.JA)),
                aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.Utdanning("Skole", " ", JaNei.JA)),
                aktivitetRequest.copy(
                    aktivitet = ForlengetOmsAktivitet.ArbeidsrettetTiltak(" ", Tiltaksomfang.HELTID, JaNei.JA),
                ),
                aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.IngenAktivitet),
                aktivitetRequest.copy(tom = periode.fom.minusMonths(1)),
            )
        ugyldige.forEach {
            assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet(it) }
        }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
        hentRevurdering().virkningstidspunkt shouldBe null
    }

    @Test
    fun `innvilgelse lagrer totalvurdering med begrunnelsen fra aktiviteten`() {
        lagreAktivitet()

        val lagret = lagreUtfall()

        lagret.vurdering.utfall shouldBe ForlengetOmsUtfall.INNVILGELSE
        lagret.periode shouldBe periode
        lagret.vilkaarsvurdering.resultat?.utfall shouldBe VilkaarsvurderingUtfall.OPPFYLT
        lagret.vilkaarsvurdering.resultat?.kommentar shouldBe aktivitetRequest.begrunnelse
        lagret.vilkaarsvurdering.vilkaar
            .single()
            .hovedvilkaar.resultat shouldBe Utfall.IKKE_OPPFYLT
        hentRevurdering().status shouldBe BehandlingStatus.VILKAARSVURDERT
    }

    @Test
    fun `avslag fjerner en tidligere lagret periode`() {
        lagreAktivitet()

        val lagret = lagreUtfall(avslag)

        lagret.periode shouldBe null
        lagret.vurdering.utfall shouldBe ForlengetOmsUtfall.AVSLAG
        lagret.vilkaarsvurdering.resultat?.utfall shouldBe VilkaarsvurderingUtfall.IKKE_OPPFYLT
        val behandling = hentRevurdering()
        behandling.opphoerFraOgMed shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
        behandling.virkningstidspunkt?.dato shouldBe periode.fom
    }

    @Test
    fun `utfall krever lagret aktivitet og virkningstidspunkt`() {
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall(avslag) }

        inTransaction {
            dao.lagreAktivitet(
                behandlingId,
                aktivitetRequest.aktivitet,
                aktivitetRequest.begrunnelse,
                Grunnlagsopplysning.Saksbehandler.create("Z123456"),
            )
        }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall(avslag) }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
    }

    @Test
    fun `innvilgelse krever lagret til og med-maaned`() {
        lagreAktivitet(aktivitetRequest.copy(tom = null))

        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
    }

    @Test
    fun `innvilgelse avvises uten aktivitet eller ved utdanning under 50 prosent`() {
        lagreAktivitet(aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.IngenAktivitet, tom = null))
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        lagreAktivitet(aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.Utdanning("Skole", "Studium", JaNei.NEI)))
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        lagreUtfall(avslag).vurdering.utfall shouldBe ForlengetOmsUtfall.AVSLAG
    }

    @Test
    fun `deltid og manglende aktivitetsplan hindrer ikke innvilgelse`() {
        val tiltak = ForlengetOmsAktivitet.ArbeidsrettetTiltak("Tiltak", Tiltaksomfang.DELTID, JaNei.NEI)
        lagreAktivitet(aktivitetRequest.copy(aktivitet = tiltak))

        lagreUtfall().vurdering.aktivitet shouldBe tiltak
    }

    @Test
    fun `vilkaar uten vurdering hindrer lagring av utfall`() {
        lagreAktivitet()
        vilkaarsvurdering =
            vilkaarsvurdering.copy(vilkaar = vilkaarsvurdering.vilkaar.map { it.copy(vurdering = null) })

        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
    }

    @Test
    fun `feil ved lagring av totalvurdering ruller tilbake utfallet`() {
        lagreAktivitet()
        every { vilkaarsvurderingService.oppdaterTotalVurdering(behandlingId, bruker, any()) } throws
            IllegalStateException("Feil ved lagring")

        assertThrows<IllegalStateException> { lagreUtfall(avslag) }

        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
        val behandling = hentRevurdering()
        behandling.revurderingInfo?.revurderingInfo shouldBe periode
        behandling.status shouldBe BehandlingStatus.OPPRETTET
    }

    @Test
    fun `lagret utfall og deaktivert toggle hindrer endring`() {
        lagreAktivitet()
        lagreUtfall()
        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        every { toggles.isEnabled(RevurderingToggle.FORLENGET_OMS, false) } returns false
        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
    }

    @Test
    fun `attestert og iverksatt behandling kan ikke endres`() {
        val sakId = inTransaction { behandlingDao.hentBehandling(behandlingId)!!.sak.id }
        listOf(BehandlingStatus.ATTESTERT, BehandlingStatus.IVERKSATT).forEach { status ->
            every { behandlingService.hentBehandling(behandlingId) } returns
                revurdering(
                    id = behandlingId,
                    sakId = sakId,
                    sakType = SakType.OMSTILLINGSSTOENAD,
                    status = status,
                    revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                )
            assertThrows<TilstandException.KanIkkeRedigere> { lagreAktivitet() }
            assertThrows<TilstandException.KanIkkeRedigere> { lagreUtfall() }
        }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
    }

    @Test
    fun `vanlig revurdering kan ikke lagre vurdering for forlenget OMS`() {
        val sakId = inTransaction { behandlingDao.hentBehandling(behandlingId)!!.sak.id }
        every { behandlingService.hentBehandling(behandlingId) } returns
            revurdering(
                id = behandlingId,
                sakId = sakId,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.ANNEN,
            )
        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
    }
}
