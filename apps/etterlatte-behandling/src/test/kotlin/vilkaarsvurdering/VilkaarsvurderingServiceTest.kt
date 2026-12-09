package no.nav.etterlatte.vilkaarsvurdering

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.Runs
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.ConnectionAutoclosingTest
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.behandling.BehandlingService
import no.nav.etterlatte.behandling.BehandlingStatusService
import no.nav.etterlatte.behandling.BehandlingStatusServiceImpl
import no.nav.etterlatte.behandling.domain.Behandling
import no.nav.etterlatte.behandling.domain.Foerstegangsbehandling
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.behandling.sakId2
import no.nav.etterlatte.foerstegangsbehandling
import no.nav.etterlatte.grunnlag.GrunnlagService
import no.nav.etterlatte.ktor.token.simpleSaksbehandler
import no.nav.etterlatte.libs.common.Enhetsnummer
import no.nav.etterlatte.libs.common.Vedtaksloesning
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.PersonMedSakerOgRoller
import no.nav.etterlatte.libs.common.behandling.Prosesstype
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.SakidOgRolle
import no.nav.etterlatte.libs.common.behandling.Saksrolle
import no.nav.etterlatte.libs.common.grunnlag.Grunnlag
import no.nav.etterlatte.libs.common.grunnlag.Metadata
import no.nav.etterlatte.libs.common.grunnlag.Opplysning
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.Opplysningstype.SOEKNAD_MOTTATT_DATO
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.SoeknadMottattDato
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.tidspunkt.toLocalDatetimeUTC
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Delvilkaar
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Lovreferanse
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Utfall
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Vilkaar
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarType
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarTypeOgUtfall
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarVurderingData
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Vilkaarsvurdering
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingMedBehandlingGrunnlagsversjon
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingResultat
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VurdertVilkaar
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.libs.testdata.grunnlag.AVDOED2_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.AVDOED_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.GrunnlagTestData
import no.nav.etterlatte.libs.testdata.grunnlag.SOEKER_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.kilde
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import no.nav.etterlatte.revurdering
import no.nav.etterlatte.vilkaarsvurdering.dao.DelvilkaarDao
import no.nav.etterlatte.vilkaarsvurdering.dao.VilkaarsvurderingDao
import no.nav.etterlatte.vilkaarsvurdering.service.BehandlingVirkningstidspunktIkkeFastsatt
import no.nav.etterlatte.vilkaarsvurdering.service.BehandlingstilstandException
import no.nav.etterlatte.vilkaarsvurdering.service.KanIkkeKopiereVilkaarForSammeAvdoedeFraBehandling
import no.nav.etterlatte.vilkaarsvurdering.service.VilkaarsvurderingManglerResultat
import no.nav.etterlatte.vilkaarsvurdering.service.VilkaarsvurderingService
import no.nav.etterlatte.vilkaarsvurdering.service.VirkningstidspunktIkkeSattException
import no.nav.etterlatte.vilkaarsvurdering.service.VirkningstidspunktSamsvarerIkke
import no.nav.etterlatte.vilkaarsvurdering.vilkaar.BarnepensjonVilkaar2024
import no.nav.etterlatte.vilkaarsvurdering.vilkaar.OmstillingstoenadVilkaar
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.YearMonth
import java.util.UUID
import java.util.UUID.randomUUID
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VilkaarsvurderingServiceTest(
    private val ds: DataSource,
) {
    companion object {
        @RegisterExtension
        val dbExtension = DatabaseExtension()
    }

    private lateinit var vilkaarsvurderingServiceImpl: VilkaarsvurderingService
    private lateinit var repository: VilkaarsvurderingDao
    private val behandlingService = mockk<BehandlingService>()
    private val behandlingStatus: BehandlingStatusService = mockk<BehandlingStatusServiceImpl>()
    private val grunnlagService = mockk<GrunnlagService>()
    private val behandlingId: UUID = randomUUID()

    private val brukerTokenInfo = simpleSaksbehandler()
    private val grunnlagMock: Grunnlag = mockk()

    @BeforeAll
    fun beforeAll() {
        val metadataMock = mockk<Metadata>()
        every { grunnlagMock.metadata } returns metadataMock
        every { metadataMock.versjon } returns 1
        val saksbehandler = mockSaksbehandler("User")
        nyKontekstMedBrukerOgDatabase(saksbehandler, ds)
    }

    @BeforeEach
    fun beforeEach() {
        coEvery {
            grunnlagService.hentOpplysningsgrunnlag(any())
        } returns GrunnlagTestData().hentOpplysningsgrunnlag()
        every { behandlingStatus.settVilkaarsvurdert(any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(any()) } returns
            mockk<Behandling>().apply {
                every { id } returns randomUUID()
                every { sak.id } returns sakId1
                every { sak.sakType } returns SakType.BARNEPENSJON
                every { type } returns BehandlingType.FØRSTEGANGSBEHANDLING
                every { prosesstype } returns Prosesstype.MANUELL
                every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt()
                every { revurderingsaarsak() } returns null
            }

        repository = VilkaarsvurderingDao(ConnectionAutoclosingTest(ds), DelvilkaarDao())
        vilkaarsvurderingServiceImpl =
            VilkaarsvurderingService(
                VilkaarsvurderingDao(ConnectionAutoclosingTest(ds), DelvilkaarDao()),
                behandlingService,
                grunnlagService,
                behandlingStatus,
                mockk(relaxed = true),
            )
    }

    @AfterEach
    fun afterEach() {
        clearAllMocks()
        dbExtension.resetDb()
    }

    @Test
    fun `Skal opprette vilkaarsvurdering for foerstegangsbehandling barnepensjon med grunnlagsopplysninger`() {
        val (vilkaarsvurdering) =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            }

        vilkaarsvurdering shouldNotBe null
        vilkaarsvurdering.behandlingId shouldBe behandlingId
        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContainExactly
            listOf(
                VilkaarType.BP_FORMAAL_2024,
                VilkaarType.BP_DOEDSFALL_FORELDER_2024,
                VilkaarType.BP_YRKESSKADE_AVDOED_2024,
                VilkaarType.BP_ALDER_BARN_2024,
                VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024,
                VilkaarType.BP_VURDERING_AV_EKSPORT_2024,
                VilkaarType.BP_FORUTGAAENDE_MEDLEMSKAP_2024,
                VilkaarType.BP_FORUTGAAENDE_MEDLEMSKAP_EOES_2024,
            )
    }

    @Test
    fun `Ny vilkaarsvurdering for BP med virk fom 1-1-2024 skal ha vilkaar etter nytt regelverk`() {
        coEvery { behandlingService.hentBehandling(any()) } returns
            mockk<Behandling>().apply {
                every { id } returns randomUUID()
                every { sak.id } returns sakId1
                every { sak.sakType } returns SakType.BARNEPENSJON
                every { type } returns BehandlingType.FØRSTEGANGSBEHANDLING
                every { virkningstidspunkt } returns
                    VirkningstidspunktTestData
                        .virkningstidsunkt()
                        .copy(dato = YearMonth.of(2024, 1))
                every { revurderingsaarsak() } returns null
            }

        val (vilkaarsvurdering) =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            }

        vilkaarsvurdering shouldNotBe null
        vilkaarsvurdering.behandlingId shouldBe behandlingId
        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContainExactly
            listOf(
                VilkaarType.BP_FORMAAL_2024,
                VilkaarType.BP_DOEDSFALL_FORELDER_2024,
                VilkaarType.BP_YRKESSKADE_AVDOED_2024,
                VilkaarType.BP_ALDER_BARN_2024,
                VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024,
                VilkaarType.BP_VURDERING_AV_EKSPORT_2024,
                VilkaarType.BP_FORUTGAAENDE_MEDLEMSKAP_2024,
                VilkaarType.BP_FORUTGAAENDE_MEDLEMSKAP_EOES_2024,
            )
    }

    @Test
    fun `Skal slette vilkaarsvurdering`() {
        runBlocking { vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo) }
        vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId) shouldNotBe null
        coEvery { behandlingStatus.settOpprettet(behandlingId, brukerTokenInfo, any()) } just Runs

        runBlocking { vilkaarsvurderingServiceImpl.slettVilkaarsvurdering(behandlingId, brukerTokenInfo) }
        vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId) shouldBe null
    }

    @Test
    fun `Skal opprette vilkaarsvurdering for foerstegangsbehandling omstillingssoeknad med grunnlagsopplysninger`() {
        coEvery { behandlingService.hentBehandling(any()) } returns
            mockk<Behandling>().apply {
                every { id } returns randomUUID()
                every { sak.id } returns sakId2
                every { sak.sakType } returns SakType.OMSTILLINGSSTOENAD
                every { type } returns BehandlingType.FØRSTEGANGSBEHANDLING
                every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt()
                every { revurderingsaarsak() } returns null
            }

        val soeknadMottattDato = LocalDateTime.now()
        val soeknadMottattDatoOpplysning =
            Opplysning.Konstant(
                randomUUID(),
                kilde,
                SoeknadMottattDato(mottattDato = soeknadMottattDato).toJsonNode(),
            )
        val grunnlag =
            GrunnlagTestData(
                opplysningsmapSakOverrides = mapOf(SOEKNAD_MOTTATT_DATO to soeknadMottattDatoOpplysning),
            ).hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag

        val (vilkaarsvurdering) = vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)

        vilkaarsvurdering shouldNotBe null
        vilkaarsvurdering.behandlingId shouldBe behandlingId
        vilkaarsvurdering.vilkaar shouldHaveSize OmstillingstoenadVilkaar.inngangsvilkaar().size
        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContain VilkaarType.OMS_ETTERLATTE_LEVER
        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContain VilkaarType.OMS_DOEDSFALL
    }

    @Test
    fun `Skal oppdatere en vilkaarsvurdering med vilkaar som har oppfylt hovedvilkaar`() {
        val vilkaarsvurdering = runBlocking { opprettVilkaarsvurdering() }

        val vurdering = vilkaarsVurderingData()
        val vurdertVilkaar =
            VurdertVilkaar(
                vilkaarId = vilkaarsvurdering.hentVilkaarMedHovedvilkaarType(VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024)?.id!!,
                hovedvilkaar =
                    VilkaarTypeOgUtfall(
                        type = VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024,
                        resultat = Utfall.OPPFYLT,
                    ),
                vurdering = vurdering,
            )

        runBlocking {
            val vilkaarsvurderingOppdatert =
                vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(behandlingId, brukerTokenInfo, vurdertVilkaar)

            vilkaarsvurderingOppdatert shouldNotBe null
            vilkaarsvurderingOppdatert.vilkaar
                .first { it.hovedvilkaar.type == VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024 }
                .let { vilkaar ->
                    vilkaar.hovedvilkaar.resultat shouldBe Utfall.OPPFYLT
                    vilkaar.unntaksvilkaar.forEach {
                        it.resultat shouldBe null
                    }
                    vilkaar.vurdering?.let {
                        it.saksbehandler shouldBe vurdering.saksbehandler
                        it.kommentar shouldBe vurdering.kommentar
                        it.tidspunkt shouldNotBe null
                    }
                }
        }
    }

    @Test
    fun `Skal oppdatere en vilkaarsvurdering med vilkaar som har oppfylt unntaksvilkaar`() {
        val vilkaarsvurdering = runBlocking { opprettVilkaarsvurdering() }

        val vurdering = vilkaarsVurderingData()
        val vurdertVilkaar =
            VurdertVilkaar(
                vilkaarId = vilkaarsvurdering.hentVilkaarMedHovedvilkaarType(VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024)?.id!!,
                hovedvilkaar =
                    VilkaarTypeOgUtfall(
                        type = VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024,
                        resultat = Utfall.IKKE_OPPFYLT,
                    ),
                unntaksvilkaar =
                    VilkaarTypeOgUtfall(
                        type = VilkaarType.BP_FORTSATT_MEDLEMSKAP_UNNTAK_FORELDRE_MINST_20_AAR_SAMLET_BOTID_2024,
                        resultat = Utfall.OPPFYLT,
                    ),
                vurdering = vurdering,
            )

        runBlocking {
            val vilkaarsvurderingOppdatert =
                vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                    behandlingId,
                    brukerTokenInfo,
                    vurdertVilkaar,
                )

            vilkaarsvurderingOppdatert shouldNotBe null
            vilkaarsvurderingOppdatert.vilkaar
                .first { it.hovedvilkaar.type == VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024 }
                .let { vilkaar ->
                    vilkaar.hovedvilkaar.resultat shouldBe Utfall.IKKE_OPPFYLT
                    val unntaksvilkaar =
                        vilkaar.unntaksvilkaar.first { it.type == vurdertVilkaar.unntaksvilkaar?.type }
                    unntaksvilkaar.resultat shouldBe Utfall.OPPFYLT

                    vilkaar.vurdering?.let {
                        it.saksbehandler shouldBe vurdering.saksbehandler
                        it.kommentar shouldBe vurdering.kommentar
                        it.tidspunkt shouldNotBe null
                    }
                }
        }
    }

    @Test
    fun `Skal oppdatere vilkaarsvurdering med vilkaar som ikke har oppfylt hovedvilkaar el unntaksvilkaar`() {
        val vilkaarsvurdering = runBlocking { opprettVilkaarsvurdering() }

        val vurdering = vilkaarsVurderingData()
        val vurdertVilkaar =
            VurdertVilkaar(
                vilkaarId = vilkaarsvurdering.hentVilkaarMedHovedvilkaarType(VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024)?.id!!,
                hovedvilkaar =
                    VilkaarTypeOgUtfall(
                        type = VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024,
                        resultat = Utfall.IKKE_OPPFYLT,
                    ),
                vurdering = vurdering,
            )

        runBlocking {
            val vilkaarsvurderingOppdatert =
                vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                    behandlingId,
                    brukerTokenInfo,
                    vurdertVilkaar,
                )

            vilkaarsvurderingOppdatert shouldNotBe null
            vilkaarsvurderingOppdatert.vilkaar
                .first { it.hovedvilkaar.type == VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024 }
                .let { vilkaar ->
                    vilkaar.hovedvilkaar.resultat shouldBe Utfall.IKKE_OPPFYLT
                    vilkaar.unntaksvilkaar.forEach {
                        it.resultat shouldBe Utfall.IKKE_OPPFYLT
                    }
                    vilkaar.vurdering?.let {
                        it.saksbehandler shouldBe vurdering.saksbehandler
                        it.kommentar shouldBe vurdering.kommentar
                        it.tidspunkt shouldNotBe null
                    }
                }
        }
    }

    @Test
    fun `skal ikke lagre hvis status-sjekk mot behandling feiler`() {
        val vilkaarsvurdering = runBlocking { opprettVilkaarsvurdering() }
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } throws BehandlingstilstandException()

        val vurdering = vilkaarsVurderingData()
        val vurdertVilkaar =
            VurdertVilkaar(
                vilkaarId = vilkaarsvurdering.hentVilkaarMedHovedvilkaarType(VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024)?.id!!,
                hovedvilkaar =
                    VilkaarTypeOgUtfall(
                        type = VilkaarType.BP_FORTSATT_MEDLEMSKAP_2024,
                        resultat = Utfall.IKKE_OPPFYLT,
                    ),
                vurdering = vurdering,
            )

        runBlocking {
            assertThrows<BehandlingstilstandException> {
                vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(behandlingId, brukerTokenInfo, vurdertVilkaar)
            }
            val actual = vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)
            actual shouldBe vilkaarsvurdering
        }
    }

    @Test
    fun `kan opprette og kopiere vilkaarsvurdering fra forrige behandling`() {
        val grunnlag: Grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        val nyBehandlingId = randomUUID()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs

        runBlocking {
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            val vilkaarsvurdering = vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)!!
            vilkaarsvurdering.vilkaar.forEach { vilkaar ->
                vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                    behandlingId,
                    brukerTokenInfo,
                    VurdertVilkaar(
                        vilkaar.id,
                        VilkaarTypeOgUtfall(vilkaar.hovedvilkaar.type, Utfall.OPPFYLT),
                        null,
                        VilkaarVurderingData("kommentar", LocalDateTime.now(), "saksbehandler"),
                    ),
                )
            }
            vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                behandlingId,
                brukerTokenInfo,
                VilkaarsvurderingResultat(
                    VilkaarsvurderingUtfall.OPPFYLT,
                    "kommentar",
                    LocalDateTime.now(),
                    "saksbehandler",
                ),
            )
        }

        val vilkaarsvurdering = vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)!!
        val (kopiertVilkaarsvurdering) =
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(
                nyBehandlingId,
                vilkaarsvurdering.behandlingId,
                brukerTokenInfo,
            )

        Assertions.assertNotNull(kopiertVilkaarsvurdering.resultat)
        Assertions.assertEquals(vilkaarsvurdering.resultat, kopiertVilkaarsvurdering.resultat)
        Assertions.assertEquals(
            vilkaarsvurdering.vilkaar.map { it.vurdering },
            kopiertVilkaarsvurdering.vilkaar.map { it.vurdering },
        )
    }

    @Test
    fun `revurdering kopierer forrige vilkaarsvurdering ved opprettelse`() {
        val grunnlag: Grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        val revurderingId = randomUUID()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(revurderingId) } returns
            mockk {
                every { id } returns revurderingId
                every { sak.id } returns sakId1
                every { sak.sakType } returns SakType.BARNEPENSJON
                every { type } returns BehandlingType.REVURDERING
                every { prosesstype } returns Prosesstype.MANUELL
                every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt()
                every { revurderingsaarsak() } returns Revurderingaarsak.REGULERING
            }

        every { behandlingService.hentSisteIverksatteBehandling(any()) } returns
            foerstegangsbehandling(
                behandlingId,
                sakId1,
            )

        val foerstegangsvilkaar =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
                val vilkaarsvurdering = vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)!!
                vilkaarsvurdering.vilkaar.forEach { vilkaar ->
                    vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                        behandlingId,
                        brukerTokenInfo,
                        VurdertVilkaar(
                            vilkaar.id,
                            VilkaarTypeOgUtfall(vilkaar.hovedvilkaar.type, Utfall.OPPFYLT),
                            null,
                            VilkaarVurderingData("kommentar", LocalDateTime.now(), "saksbehandler"),
                        ),
                    )
                }
                vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                    behandlingId,
                    brukerTokenInfo,
                    VilkaarsvurderingResultat(
                        VilkaarsvurderingUtfall.OPPFYLT,
                        "kommentar",
                        LocalDateTime.now(),
                        "saksbehandler",
                    ),
                )

                vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)!!
            }

        val (revurderingsvilkaar) =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(
                    revurderingId,
                    brukerTokenInfo,
                )
            }
        assertIsSimilar(foerstegangsvilkaar, revurderingsvilkaar)
        verify(exactly = 1) { behandlingStatus.settVilkaarsvurdert(revurderingId, brukerTokenInfo, false) }
    }

    @Test
    fun `revurdering kopierer ikke forrige vilkaarsvurdering ved opprettelse naar kopierVedRevurdering er false`() {
        val grunnlag: Grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        val revurderingId = randomUUID()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(revurderingId) } returns
            mockk {
                every { id } returns revurderingId
                every { sak.id } returns sakId1
                every { sak.sakType } returns SakType.BARNEPENSJON
                every { type } returns BehandlingType.REVURDERING
                every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt()
                every { revurderingsaarsak() } returns Revurderingaarsak.REGULERING
            }

        every { behandlingService.hentSisteIverksatteBehandling(any()) } returns
            foerstegangsbehandling(
                behandlingId,
                sakId1,
            )

        runBlocking {
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            val vilkaarsvurdering = vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)!!
            vilkaarsvurdering.vilkaar.forEach { vilkaar ->
                vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                    behandlingId,
                    brukerTokenInfo,
                    VurdertVilkaar(
                        vilkaar.id,
                        VilkaarTypeOgUtfall(vilkaar.hovedvilkaar.type, Utfall.OPPFYLT),
                        null,
                        VilkaarVurderingData("kommentar", LocalDateTime.now(), "saksbehandler"),
                    ),
                )
            }
            vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                behandlingId,
                brukerTokenInfo,
                VilkaarsvurderingResultat(
                    VilkaarsvurderingUtfall.OPPFYLT,
                    "kommentar",
                    LocalDateTime.now(),
                    "saksbehandler",
                ),
            )

            vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)!!
        }

        val (nyeVilkaar) =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(
                    revurderingId,
                    brukerTokenInfo,
                    false,
                )
            }

        nyeVilkaar.resultat shouldBe null
        nyeVilkaar.vilkaar.forEach { it.vurdering shouldBe null }
        verify(exactly = 0) { behandlingStatus.settVilkaarsvurdert(revurderingId, brukerTokenInfo, false) }
    }

    @Test
    fun `forlenget OMS oppretter kun gjeldende vilkaar`() {
        every { behandlingService.hentBehandling(behandlingId) } returns
            revurdering(
                id = behandlingId,
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2027, 1)),
            )

        val (vilkaarsvurdering) =
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(
                behandlingId,
                brukerTokenInfo,
                kopierVedRevurdering = false,
            )

        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContainExactlyInAnyOrder
            listOf(
                VilkaarType.OMS_GJENLEVENDES_MEDLEMSKAP,
                VilkaarType.OMS_DAGENS_SIVILSTAND,
            )
    }

    @Test
    fun `annen OMS revurdering beholder alle loepende vilkaar`() {
        every { behandlingService.hentBehandling(behandlingId) } returns
            revurdering(
                id = behandlingId,
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.ANNEN,
                virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2027, 1)),
            )

        val (vilkaarsvurdering) =
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(
                behandlingId,
                brukerTokenInfo,
                kopierVedRevurdering = false,
            )

        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContainExactlyInAnyOrder
            OmstillingstoenadVilkaar.loependevilkaar().map { it.hovedvilkaar.type }
        vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldNotContain VilkaarType.OMS_DAGENS_SIVILSTAND
    }

    @Test
    fun `forlenget OMS kopierer kun gjeldende vilkaar men krever et nytt eksplisitt utfall`() {
        val opprinneligBehandlingId = randomUUID()
        val nyBehandlingId = randomUUID()
        val vilkaar =
            opprettVilkaarsvurderingMedVurderingOgResultat(
                opprinneligBehandlingId,
                OmstillingstoenadVilkaar.loependevilkaar(),
            )
        val nyBehandling =
            revurdering(
                id = nyBehandlingId,
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2027, 1)),
            )
        every { behandlingService.hentBehandling(nyBehandlingId) } returns nyBehandling

        val (kopiert) =
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(
                nyBehandlingId,
                opprinneligBehandlingId,
                brukerTokenInfo,
            )

        kopiert.resultat shouldBe null
        val beholdteVilkaar =
            vilkaar.vilkaar.filterNot {
                it.hovedvilkaar.type in
                    listOf(
                        VilkaarType.OMS_ETTERLATTE_LEVER,
                        VilkaarType.OMS_DOEDSFALL,
                        VilkaarType.OMS_OEVRIGE_VILKAAR,
                        VilkaarType.OMS_OVERLAPPENDE_YTELSER,
                        VilkaarType.OMS_YRKESSKADE,
                        VilkaarType.OMS_AVDOEDES_MEDLEMSKAP,
                        VilkaarType.OMS_AVDOEDES_MEDLEMSKAP_EOES,
                        VilkaarType.OMS_VURDERING_AV_EKSPORT,
                        VilkaarType.OMS_RETT_UTEN_TIDSBEGRENSNING,
                        VilkaarType.OMS_AKTIVITETSPLIKT,
                        VilkaarType.OMS_SIVILSTAND,
                    )
            }
        kopiert.vilkaar.map { it.hovedvilkaar.type } shouldContainExactlyInAnyOrder
            listOf(
                VilkaarType.OMS_DAGENS_SIVILSTAND,
                VilkaarType.OMS_GJENLEVENDES_MEDLEMSKAP,
            )
        kopiert.vilkaar
            .filter { it.hovedvilkaar.type == VilkaarType.OMS_GJENLEVENDES_MEDLEMSKAP }
            .map { it.vurdering } shouldBe beholdteVilkaar.map { it.vurdering }
        val dagensSivilstand = kopiert.vilkaar.single { it.hovedvilkaar.type == VilkaarType.OMS_DAGENS_SIVILSTAND }
        dagensSivilstand.vurdering shouldBe null
        dagensSivilstand.hovedvilkaar.resultat shouldBe null
        repository.hent(opprinneligBehandlingId) shouldBe vilkaar
        verify(exactly = 0) { behandlingStatus.settVilkaarsvurdert(nyBehandlingId, brukerTokenInfo, false) }
    }

    @Test
    fun `forlenget OMS kan vilkaarsvurderes uten virkningstidspunkt, men utfall krever virkningstidspunkt`() {
        val behandling = revurderingUtenVirkningstidspunkt(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.FORLENGET_OMS)
        every { behandlingService.hentBehandling(behandling.id) } returns behandling
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs

        val (opprettet) =
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling.id, brukerTokenInfo, kopierVedRevurdering = false)
        opprettet.virkningstidspunkt shouldBe null

        val vilkaar = opprettet.vilkaar.first()
        val vurdert =
            vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                behandling.id,
                brukerTokenInfo,
                VurdertVilkaar(
                    vilkaarId = vilkaar.id,
                    hovedvilkaar = VilkaarTypeOgUtfall(type = vilkaar.hovedvilkaar.type, resultat = Utfall.OPPFYLT),
                    vurdering = vilkaarsVurderingData(),
                ),
            )
        vurdert.vilkaar
            .single { it.id == vilkaar.id }
            .hovedvilkaar.resultat shouldBe Utfall.OPPFYLT

        VilkaarsvurderingUtfall.entries.forEach { utfall ->
            assertThrows<BehandlingVirkningstidspunktIkkeFastsatt> {
                vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                    behandling.id,
                    brukerTokenInfo,
                    vilkaarsvurderingResultat(utfall),
                )
            }
        }
        assertThrows<BehandlingVirkningstidspunktIkkeFastsatt> {
            vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandling.id, brukerTokenInfo)
        }
        repository.hent(behandling.id)!!.resultat shouldBe null
        verify(exactly = 0) { behandlingStatus.settVilkaarsvurdert(behandling.id, brukerTokenInfo, false) }
    }

    @ParameterizedTest
    @EnumSource(VilkaarsvurderingUtfall::class)
    fun `forlenget OMS faar virkningstidspunkt i vilkaarsvurderingen naar utfallet lagres`(utfall: VilkaarsvurderingUtfall) {
        val utenVirkningstidspunkt =
            revurderingUtenVirkningstidspunkt(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.FORLENGET_OMS)
        val virkningstidspunkt = YearMonth.of(2027, Month.JANUARY)
        var behandling: Behandling = utenVirkningstidspunkt
        every { behandlingService.hentBehandling(utenVirkningstidspunkt.id) } answers { behandling }
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs

        vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling.id, brukerTokenInfo, kopierVedRevurdering = false)
        behandling =
            revurdering(
                id = utenVirkningstidspunkt.id,
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(virkningstidspunkt),
            )

        val (lagret) =
            vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                behandling.id,
                brukerTokenInfo,
                vilkaarsvurderingResultat(utfall),
            )

        lagret.virkningstidspunkt shouldBe virkningstidspunkt
        lagret.resultat?.utfall shouldBe utfall
        vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandling.id, brukerTokenInfo) shouldBe true
    }

    @Test
    fun `forlenget OMS kan kopiere vilkaarsvurdering uten virkningstidspunkt`() {
        val opprinneligBehandlingId = randomUUID()
        opprettVilkaarsvurderingMedVurderingOgResultat(opprinneligBehandlingId, OmstillingstoenadVilkaar.loependevilkaar())
        val behandling = revurderingUtenVirkningstidspunkt(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.FORLENGET_OMS)
        every { behandlingService.hentBehandling(behandling.id) } returns behandling

        val (kopiert) =
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(behandling.id, opprinneligBehandlingId, brukerTokenInfo)

        kopiert.virkningstidspunkt shouldBe null
        kopiert.resultat shouldBe null
    }

    @ParameterizedTest
    @EnumSource(VilkaarsvurderingUtfall::class)
    fun `forlenget OMS med utfall uten virkningstidspunkt er ikke gyldig`(utfall: VilkaarsvurderingUtfall) {
        val behandling = revurderingUtenVirkningstidspunkt(SakType.OMSTILLINGSSTOENAD, Revurderingaarsak.FORLENGET_OMS)
        every { behandlingService.hentBehandling(behandling.id) } returns behandling
        lagreVilkaarsvurderingUtenVirkningstidspunkt(
            behandling.id,
            OmstillingstoenadVilkaar.forlengetOmsVilkaar(),
            utfall,
        )

        assertThrows<BehandlingVirkningstidspunktIkkeFastsatt> {
            vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandling.id, brukerTokenInfo)
        }
    }

    private fun behandlingerSomMaaHaVirkningstidspunkt() =
        listOf(
            Arguments.of(
                "førstegangsbehandling barnepensjon",
                foerstegangsbehandling(id = randomUUID(), sakId = sakId1, virkningstidspunkt = null),
            ),
            Arguments.of(
                "førstegangsbehandling omstillingsstønad",
                foerstegangsbehandling(
                    id = randomUUID(),
                    sakId = sakId1,
                    sakType = SakType.OMSTILLINGSSTOENAD,
                    virkningstidspunkt = null,
                ),
            ),
            Arguments.of(
                "revurdering barnepensjon",
                revurderingUtenVirkningstidspunkt(SakType.BARNEPENSJON, Revurderingaarsak.ANNEN),
            ),
            Arguments.of(
                "revurdering barnepensjon med årsak forlenget OMS",
                revurderingUtenVirkningstidspunkt(SakType.BARNEPENSJON, Revurderingaarsak.FORLENGET_OMS),
            ),
            Arguments.of(
                "automatisk regulering omstillingsstønad",
                revurderingUtenVirkningstidspunkt(
                    SakType.OMSTILLINGSSTOENAD,
                    Revurderingaarsak.REGULERING,
                    Prosesstype.AUTOMATISK,
                ),
            ),
        ) +
            listOf(
                Revurderingaarsak.ETTEROPPGJOER,
                Revurderingaarsak.INNTEKTSENDRING,
                Revurderingaarsak.AKTIVITETSPLIKT,
                Revurderingaarsak.ANNEN,
            ).map { aarsak ->
                Arguments.of(
                    "revurdering omstillingsstønad med årsak $aarsak",
                    revurderingUtenVirkningstidspunkt(SakType.OMSTILLINGSSTOENAD, aarsak),
                )
            }

    @ParameterizedTest(name = "{0}")
    @MethodSource("behandlingerSomMaaHaVirkningstidspunkt")
    fun `vilkaarsvurdering krever virkningstidspunkt for alle andre behandlinger enn forlenget OMS`(
        beskrivelse: String,
        behandling: Behandling,
    ) {
        val opprinneligBehandlingId = randomUUID()
        repository.opprettVilkaarsvurdering(
            Vilkaarsvurdering(
                behandlingId = opprinneligBehandlingId,
                grunnlagVersjon = 1L,
                virkningstidspunkt = YearMonth.of(2024, Month.JANUARY),
                vilkaar = OmstillingstoenadVilkaar.loependevilkaar(),
            ),
        )
        every { behandlingService.hentBehandling(behandling.id) } returns behandling
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs

        assertThrows<VirkningstidspunktIkkeSattException> {
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling.id, brukerTokenInfo)
        }
        assertThrows<VirkningstidspunktIkkeSattException> {
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(behandling.id, opprinneligBehandlingId, brukerTokenInfo)
        }
        repository.hent(behandling.id) shouldBe null

        repository.opprettVilkaarsvurdering(
            Vilkaarsvurdering(
                behandlingId = behandling.id,
                grunnlagVersjon = 1L,
                virkningstidspunkt = YearMonth.of(2024, Month.JANUARY),
                vilkaar = OmstillingstoenadVilkaar.loependevilkaar(),
            ),
        )
        VilkaarsvurderingUtfall.entries.forEach { utfall ->
            assertThrows<BehandlingVirkningstidspunktIkkeFastsatt> {
                vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                    behandling.id,
                    brukerTokenInfo,
                    vilkaarsvurderingResultat(utfall),
                )
            }
        }
        assertThrows<BehandlingVirkningstidspunktIkkeFastsatt> {
            vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandling.id, brukerTokenInfo)
        }
        repository.hent(behandling.id)!!.resultat shouldBe null
        verify(exactly = 0) { behandlingStatus.settVilkaarsvurdert(behandling.id, brukerTokenInfo, false) }
    }

    @Test
    fun `kopier vilkaarsvurdering gir NullpointerException hvis det ikke finnes tidligere vilkaarsvurdering`() {
        assertThrows<NullPointerException> {
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(
                randomUUID(),
                behandlingId,
                brukerTokenInfo,
            )
        }
    }

    @Test
    fun `skal legge til nye og fjerne slettede vilkaar ved kopiering av vilkaarsvurdering - totalvurdering slettes`() {
        val nyBehandlingId = randomUUID()
        val opprinneligBehandlingId = randomUUID()

        coEvery { behandlingService.hentBehandling(nyBehandlingId) } returns behandling()

        opprettVilkaarsvurderingMedVurderingOgResultat(
            behandlingId = opprinneligBehandlingId,
            vilkaar = ikkeGjeldendeVilkaar(),
        )

        val (vilkaarsvurderingMedKopierteOppdaterteVilkaar) =
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(
                nyBehandlingId,
                opprinneligBehandlingId,
                brukerTokenInfo,
            )

        with(vilkaarsvurderingMedKopierteOppdaterteVilkaar.vilkaar.map { it.hovedvilkaar.type }) {
            val gjeldendeVilkaar = BarnepensjonVilkaar2024.inngangsvilkaar()

            this shouldNotContain VilkaarType.BP_FORMAAL
            this shouldContainAll gjeldendeVilkaar.map { it.hovedvilkaar.type }
            this shouldHaveSize gjeldendeVilkaar.size
        }

        vilkaarsvurderingMedKopierteOppdaterteVilkaar.resultat shouldBe null

        verify { behandlingService.hentBehandling(any()) }

        verify(exactly = 1) { behandlingStatus.settVilkaarsvurdert(any(), brukerTokenInfo, true) }
        verify(exactly = 0) { behandlingStatus.settVilkaarsvurdert(any(), brukerTokenInfo, false) }
    }

    @Test
    fun `skal ikke endre vilkaar ved kopiering av vilkaarsvurdering ved regulering - totalvurdering er uforandret`() {
        val nyBehandlingId = randomUUID()
        val opprinneligBehandlingId = randomUUID()

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(nyBehandlingId) } returns
            behandling(
                behandlingstype = BehandlingType.REVURDERING,
                revurderingaarsak = Revurderingaarsak.REGULERING,
            )

        opprettVilkaarsvurderingMedVurderingOgResultat(
            behandlingId = opprinneligBehandlingId,
            vilkaar =
                ikkeGjeldendeVilkaar().map {
                    it.copy(vurdering = vurdering())
                },
        )

        val (vilkaarsvurderingMedKopierteOppdaterteVilkaar) =
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(
                nyBehandlingId,
                opprinneligBehandlingId,
                brukerTokenInfo,
            )

        with(vilkaarsvurderingMedKopierteOppdaterteVilkaar.vilkaar.map { it.hovedvilkaar.type }) {
            val gjeldendeVilkaar = ikkeGjeldendeVilkaar()

            this shouldContainAll gjeldendeVilkaar.map { it.hovedvilkaar.type }
            this shouldHaveSize gjeldendeVilkaar.size
        }

        vilkaarsvurderingMedKopierteOppdaterteVilkaar.resultat shouldNotBe null
        verify(exactly = 1) { behandlingStatus.settVilkaarsvurdert(any(), brukerTokenInfo, true) }
        verify(exactly = 1) { behandlingStatus.settVilkaarsvurdert(any(), brukerTokenInfo, false) }
    }

    @Test
    fun `skal kopiere eksisterende vilkaarsvurdering uten endringer paa vilkaar - totalvurdering er uforandret`() {
        val nyBehandlingId = randomUUID()
        val opprinneligBehandlingId = randomUUID()

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(nyBehandlingId) } returns behandling()

        opprettVilkaarsvurderingMedVurderingOgResultat(
            behandlingId = opprinneligBehandlingId,
            vilkaar =
                BarnepensjonVilkaar2024.inngangsvilkaar().map {
                    it.copy(vurdering = vurdering())
                },
        )

        val (vilkaarsvurderingMedKopierteOppdaterteVilkaar) =
            vilkaarsvurderingServiceImpl.kopierVilkaarsvurdering(
                nyBehandlingId,
                opprinneligBehandlingId,
                brukerTokenInfo,
            )

        vilkaarsvurderingMedKopierteOppdaterteVilkaar.resultat shouldNotBe null

        verify(exactly = 1) { behandlingStatus.settVilkaarsvurdert(any(), brukerTokenInfo, true) }
        verify(exactly = 1) { behandlingStatus.settVilkaarsvurdert(any(), brukerTokenInfo, false) }
    }

    @Test
    fun `Er ikke yrkesskade hvis ikke det er en yrkesskade oppfylt delvilkaar`() {
        every { behandlingStatus.settVilkaarsvurdert(any(), any()) } just Runs
        val (vilkaarsvurdering) =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            }

        vilkaarsvurdering shouldNotBe null
        vilkaarsvurdering.behandlingId shouldBe behandlingId
        vilkaarsvurdering.toDto(0L).isYrkesskade() shouldBe false
    }

    @Test
    fun `Er yrkesskade hvis det er en yrkesskade oppfylt delvilkaar`() {
        val (vilkaarsvurdering) =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            }

        val delvilkaar =
            vilkaarsvurdering.vilkaar.find { it.hovedvilkaar.type == VilkaarType.BP_YRKESSKADE_AVDOED_2024 }

        runBlocking {
            vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                behandlingId,
                brukerTokenInfo,
                VurdertVilkaar(
                    delvilkaar!!.id,
                    VilkaarTypeOgUtfall(VilkaarType.BP_YRKESSKADE_AVDOED_2024, Utfall.OPPFYLT),
                    null,
                    vilkaarsVurderingData(),
                ),
            )
        }

        val oppdatertVilkaarsvurdering =
            runBlocking {
                vilkaarsvurderingServiceImpl.hentVilkaarsvurdering(behandlingId)
            }

        oppdatertVilkaarsvurdering shouldNotBe null
        oppdatertVilkaarsvurdering!!.behandlingId shouldBe behandlingId
        oppdatertVilkaarsvurdering.toDto(0L).isYrkesskade() shouldBe true
    }

    @Test
    fun `skal sjekke gyldighet og oppdatere status hvis vilkaarsvurdering er oppfylt men status er OPPRETTET`() {
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag()
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(any()) } returns
            behandling(behandlingStatus = BehandlingStatus.OPPRETTET)

        val statusOppdatert =
            runBlocking {
                vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
                vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                    behandlingId = behandlingId,
                    brukerTokenInfo = brukerTokenInfo,
                    resultat = vilkaarsvurderingResultat(VilkaarsvurderingUtfall.OPPFYLT),
                )
                vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandlingId, brukerTokenInfo)
            }

        statusOppdatert shouldBe true

        verify(exactly = 3) { behandlingStatus.settVilkaarsvurdert(behandlingId, brukerTokenInfo, true) }
        verify(exactly = 2) { behandlingStatus.settVilkaarsvurdert(behandlingId, brukerTokenInfo, false) }
    }

    @Test
    fun `skal kun inkludere vilkaar OMS_SIVILSTAND ved revurdering`() {
        val virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.now())
        val foerstegangsbehandling =
            foerstegangsbehandling(
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                virkningstidspunkt = virkningstidspunkt,
            )
        val revurdering =
            revurdering(
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                virkningstidspunkt = virkningstidspunkt,
                revurderingAarsak = Revurderingaarsak.ANNEN,
            )

        coEvery { behandlingService.hentBehandling(foerstegangsbehandling.id) } returns foerstegangsbehandling
        coEvery { behandlingService.hentBehandling(revurdering.id) } returns revurdering
        coEvery { behandlingService.hentSisteIverksatteBehandling(sakId1) } returns foerstegangsbehandling

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        every { behandlingStatus.settOpprettet(any(), any(), any()) } just Runs

        val vilkaarsvurderingFoerstegangsbehandling =
            runBlocking { opprettVilkaarsvurderingOgFyllUtAlleVurderinger(foerstegangsbehandling.id) }

        val vilkaarsvurderingRevurdering =
            runBlocking { vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(revurdering.id, brukerTokenInfo) }

        vilkaarsvurderingFoerstegangsbehandling.vilkaarsvurdering.vilkaar.size shouldBe OmstillingstoenadVilkaar.inngangsvilkaar().size
        vilkaarsvurderingFoerstegangsbehandling.vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldNotContain
            VilkaarType.OMS_SIVILSTAND
        vilkaarsvurderingRevurdering.vilkaarsvurdering.vilkaar.size shouldBe OmstillingstoenadVilkaar.loependevilkaar().size
        vilkaarsvurderingRevurdering.vilkaarsvurdering.vilkaar.map { it.hovedvilkaar.type } shouldContain VilkaarType.OMS_SIVILSTAND
    }

    @Test
    fun `skal identifisere eksisterende vilkaarsvurdering med felles avdoed og kopiere vilkaar fra denne`() {
        val avdoed1 = AVDOED_FOEDSELSNUMMER

        val behandling1 = foerstegangsbehandling(sakId = sakId1)
        val behandling2 = foerstegangsbehandling(sakId = sakId2, behandlingStatus = BehandlingStatus.OPPRETTET)

        coEvery { behandlingService.hentBehandling(behandling1.id) } returns behandling1
        coEvery { behandlingService.hentBehandling(behandling2.id) } returns behandling2
        every { behandlingService.hentBehandlingerForSak(any()) } returns listOf(behandling1, behandling2)

        every { grunnlagService.hentPersongalleri(sakId1) } returns mockk { every { avdoed } returns listOf(avdoed1.value) }
        every { grunnlagService.hentPersongalleri(sakId2) } returns mockk { every { avdoed } returns listOf(avdoed1.value) }
        every { grunnlagService.hentSakerOgRoller(avdoed1) } returns
            PersonMedSakerOgRoller(
                avdoed1.value,
                listOf(
                    SakidOgRolle(sakId1, Saksrolle.AVDOED),
                    SakidOgRolle(sakId2, Saksrolle.AVDOED),
                ),
            )

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        every { behandlingStatus.settOpprettet(any(), any(), any()) } just Runs

        // Oppretter først en vilkårsvurdering som er ferdig behandlet i sak 1
        val vilkaarsvurderingSak1 = runBlocking { opprettVilkaarsvurderingOgFyllUtAlleVurderinger(behandling1.id) }

        // Oppretter så en vilkårsvurdering i sak 2 (ingen vilkår er behandlet forløpig på denne)
        val vilkaarsvurderingSak2 =
            runBlocking { vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling2.id, brukerTokenInfo) }

        // Sjekker om det finnes behandling hvor det er felles avdød
        val behandlingMedFellesAvdoed =
            vilkaarsvurderingServiceImpl.finnBehandlingMedVilkaarsvurderingForSammeAvdoede(behandling2.id)

        vilkaarsvurderingSak1.vilkaarsvurdering.behandlingId shouldBe behandling1.id

        // Kopier vilkår fra vilkårsvurderingen for sak 1 til vilkårsvurderingen for sak 2
        val vilkaarsvurderingMedKopierteVilkaar =
            vilkaarsvurderingServiceImpl.kopierVilkaarForAvdoede(
                vilkaarsvurderingSak2.vilkaarsvurdering.behandlingId,
                behandlingMedFellesAvdoed!!,
                brukerTokenInfo,
            )

        with(vilkaarsvurderingMedKopierteVilkaar) {
            this.behandlingId shouldBe behandling2.id
            this.vilkaar.filter { it.vurdering != null }.forEach { it.kopiertFraVilkaarId shouldNotBe null }
            this.vilkaar.count { it.vurdering != null } shouldBe 5
        }
    }

    @Test
    fun `skal feile dersom det forsoekes aa kopiere vilkaar fra ikke gyldig kilde behandling`() {
        val avdoed1 = AVDOED_FOEDSELSNUMMER

        val behandling1 = foerstegangsbehandling(sakId = sakId1)
        val behandling2 = foerstegangsbehandling(sakId = sakId2, behandlingStatus = BehandlingStatus.OPPRETTET)

        coEvery { behandlingService.hentBehandling(behandling1.id) } returns behandling1
        coEvery { behandlingService.hentBehandling(behandling2.id) } returns behandling2
        every { behandlingService.hentBehandlingerForSak(any()) } returns listOf(behandling1, behandling2)

        every { grunnlagService.hentPersongalleri(sakId1) } returns mockk { every { avdoed } returns listOf(avdoed1.value) }
        every { grunnlagService.hentPersongalleri(sakId2) } returns mockk { every { avdoed } returns listOf(avdoed1.value) }
        every { grunnlagService.hentSakerOgRoller(avdoed1) } returns
            PersonMedSakerOgRoller(
                avdoed1.value,
                listOf(
                    SakidOgRolle(sakId1, Saksrolle.AVDOED),
                    SakidOgRolle(sakId2, Saksrolle.AVDOED),
                ),
            )

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        every { behandlingStatus.settOpprettet(any(), any(), any()) } just Runs

        // Oppretter først en vilkårsvurdering som er ferdig behandlet i sak 1
        val vilkaarsvurderingSak1 = runBlocking { opprettVilkaarsvurderingOgFyllUtAlleVurderinger(behandling1.id) }

        // Oppretter så en vilkårsvurdering i sak 2 (ingen vilkår er behandlet forløpig på denne)
        val vilkaarsvurderingSak2 =
            runBlocking { vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling2.id, brukerTokenInfo) }

        vilkaarsvurderingSak1.vilkaarsvurdering.behandlingId shouldBe behandling1.id

        // Kopier vilkår fra vilkårsvurderingen for sak 1 til vilkårsvurderingen for sak 2
        assertThrows<KanIkkeKopiereVilkaarForSammeAvdoedeFraBehandling> {
            vilkaarsvurderingServiceImpl.kopierVilkaarForAvdoede(
                vilkaarsvurderingSak2.vilkaarsvurdering.behandlingId,
                randomUUID(), // en tilfeldig behandling
                brukerTokenInfo,
            )
        }
    }

    @Test
    fun `skal kunne kopiere vilkaarsvurdering hvis behandling i annen sak har felles avdoede`() {
        val avdoed1 = AVDOED_FOEDSELSNUMMER
        val avdoed2 = AVDOED2_FOEDSELSNUMMER

        val behandling1 = foerstegangsbehandling(sakId = sakId1)
        val behandling2 = foerstegangsbehandling(sakId = sakId2, behandlingStatus = BehandlingStatus.OPPRETTET)

        coEvery { behandlingService.hentBehandling(behandling1.id) } returns behandling1
        coEvery { behandlingService.hentBehandling(behandling2.id) } returns behandling2
        every { behandlingService.hentBehandlingerForSak(any()) } returns listOf(behandling1, behandling2)

        every { grunnlagService.hentPersongalleri(sakId1) } returns
            mockk { every { avdoed } returns listOf(avdoed1.value, avdoed2.value) }
        every { grunnlagService.hentPersongalleri(sakId2) } returns
            mockk { every { avdoed } returns listOf(avdoed1.value, avdoed2.value) }
        every { grunnlagService.hentSakerOgRoller(avdoed1) } returns
            PersonMedSakerOgRoller(
                avdoed1.value,
                listOf(
                    SakidOgRolle(sakId1, Saksrolle.AVDOED),
                    SakidOgRolle(sakId2, Saksrolle.AVDOED),
                ),
            )
        every { grunnlagService.hentSakerOgRoller(avdoed2) } returns
            PersonMedSakerOgRoller(
                avdoed2.value,
                listOf(
                    SakidOgRolle(sakId1, Saksrolle.AVDOED),
                    SakidOgRolle(sakId2, Saksrolle.AVDOED),
                ),
            )

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        every { behandlingStatus.settOpprettet(any(), any(), any()) } just Runs

        // Oppretter først en vilkårsvurdering som er ferdig behandlet i sak 1
        runBlocking { opprettVilkaarsvurderingOgFyllUtAlleVurderinger(behandling1.id) }

        // Oppretter så en vilkårsvurdering i sak 2 (ingen vilkår er behandlet forløpig på denne)
        runBlocking { vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling2.id, brukerTokenInfo) }

        // Sjekker om det finnes behandling hvor det er felles avdød
        val behandlingMedFellesAvdoed =
            vilkaarsvurderingServiceImpl.finnBehandlingMedVilkaarsvurderingForSammeAvdoede(behandling2.id)

        behandlingMedFellesAvdoed shouldBe behandling1.id
    }

    @Test
    fun `skal ikke kunne kopiere vilkaarsvurdering hvis behandling i annen sak ikke har helt like avdoede`() {
        val avdoed1 = AVDOED_FOEDSELSNUMMER
        val avdoed2 = AVDOED2_FOEDSELSNUMMER

        val behandling1 = foerstegangsbehandling(sakId = sakId1)
        val behandling2 = foerstegangsbehandling(sakId = sakId2, behandlingStatus = BehandlingStatus.OPPRETTET)

        coEvery { behandlingService.hentBehandling(behandling1.id) } returns behandling1
        coEvery { behandlingService.hentBehandling(behandling2.id) } returns behandling2
        every { behandlingService.hentBehandlingerForSak(any()) } returns listOf(behandling1, behandling2)

        every { grunnlagService.hentPersongalleri(sakId1) } returns
            mockk { every { avdoed } returns listOf(avdoed1.value, avdoed2.value) }
        every { grunnlagService.hentPersongalleri(sakId2) } returns mockk { every { avdoed } returns listOf(avdoed1.value) }

        every { grunnlagService.hentSakerOgRoller(avdoed1) } returns
            PersonMedSakerOgRoller(
                avdoed1.value,
                listOf(
                    SakidOgRolle(sakId1, Saksrolle.AVDOED),
                    SakidOgRolle(sakId2, Saksrolle.AVDOED),
                ),
            )

        every { grunnlagService.hentSakerOgRoller(avdoed2) } returns
            PersonMedSakerOgRoller(
                avdoed2.value,
                listOf(
                    SakidOgRolle(sakId1, Saksrolle.AVDOED),
                ),
            )

        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        every { behandlingStatus.settOpprettet(any(), any(), any()) } just Runs

        // Oppretter først en vilkårsvurdering som er ferdig behandlet i sak 1
        runBlocking { opprettVilkaarsvurderingOgFyllUtAlleVurderinger(behandling1.id) }

        // Oppretter så en vilkårsvurdering i sak 2 (ingen vilkår er behandlet forløpig på denne)
        runBlocking { vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandling2.id, brukerTokenInfo) }

        // Sjekker om det finnes behandling hvor det er felles avdød
        val behandlingMedFellesAvdoed =
            vilkaarsvurderingServiceImpl.finnBehandlingMedVilkaarsvurderingForSammeAvdoede(behandling2.id)

        behandlingMedFellesAvdoed shouldBe null
    }

    private fun foerstegangsbehandling(
        soeker: Folkeregisteridentifikator = SOEKER_FOEDSELSNUMMER,
        sakType: SakType = SakType.BARNEPENSJON,
        sakId: SakId,
        behandlingId: UUID = randomUUID(),
        behandlingStatus: BehandlingStatus = BehandlingStatus.VILKAARSVURDERT,
    ): Behandling =
        Foerstegangsbehandling(
            id = behandlingId,
            sak =
                Sak(
                    ident = soeker.value,
                    id = sakId,
                    sakType = sakType,
                    enhet = Enhetsnummer.ukjent,
                    adressebeskyttelse = null,
                    erSkjermet = false,
                ),
            status = behandlingStatus,
            virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.now()),
            soeknadMottattDato = LocalDateTime.now(),
            behandlingOpprettet = LocalDateTime.now(),
            sistEndret = LocalDateTime.now(),
            vedtaksloesning = Vedtaksloesning.GJENNY,
            boddEllerArbeidetUtlandet = null,
            sendeBrev = true,
            gyldighetsproeving = null,
            kommerBarnetTilgode = null,
            utlandstilknytning = null,
        )

    private fun opprettVilkaarsvurderingOgFyllUtAlleVurderinger(behandlingIdSak1: UUID): VilkaarsvurderingMedBehandlingGrunnlagsversjon {
        val opprettetVilkaarsvurdering =
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingIdSak1, brukerTokenInfo)

        opprettetVilkaarsvurdering.vilkaarsvurdering.vilkaar.forEach {
            vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                behandlingIdSak1,
                simpleSaksbehandler(),
                VurdertVilkaar(
                    it.id,
                    VilkaarTypeOgUtfall(it.hovedvilkaar.type, Utfall.OPPFYLT),
                    null,
                    vilkaarsVurderingData(),
                ),
            )
        }

        return vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
            behandlingId = behandlingIdSak1,
            brukerTokenInfo = brukerTokenInfo,
            resultat = vilkaarsvurderingResultat(VilkaarsvurderingUtfall.OPPFYLT),
        )
    }

    @Test
    fun `skal feile ved sjekking av gyldighet dersom vilkaarsvurdering mangler totalvurdering`() {
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag()
        coEvery { behandlingService.hentBehandling(any()) } returns behandling()

        runBlocking {
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)

            assertThrows<VilkaarsvurderingManglerResultat> {
                vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandlingId, brukerTokenInfo)
            }
        }
    }

    @Test
    fun `skal feile ved sjekking av gyldighet dersom vilkaarsvurdering har virk som avviker fra behandling`() {
        val virkBehandling = YearMonth.of(2023, 1)

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag()
        every { behandlingStatus.settVilkaarsvurdert(any(), any(), any()) } just Runs
        coEvery { behandlingService.hentBehandling(any()) } returns
            behandling(virk = virkBehandling) andThen // opprettelse
            behandling(virk = virkBehandling) andThen // oppdatering ved totalvurdering
            behandling() // sjekk av gyldighet

        runBlocking {
            vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo)
            vilkaarsvurderingServiceImpl.oppdaterTotalVurdering(
                behandlingId = behandlingId,
                brukerTokenInfo = brukerTokenInfo,
                resultat = vilkaarsvurderingResultat(VilkaarsvurderingUtfall.OPPFYLT),
            )

            assertThrows<VirkningstidspunktSamsvarerIkke> {
                vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandlingId, brukerTokenInfo)
            }
        }
    }

    @Test
    fun `skal feile ved sjekking av gyldighet dersom vilkaarsvurdering mangler virk og behandlingen ikke er forlenget OMS`() {
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag()
        coEvery { behandlingService.hentBehandling(any()) } returns behandling()
        lagreVilkaarsvurderingUtenVirkningstidspunkt(
            behandlingId,
            BarnepensjonVilkaar2024.inngangsvilkaar(),
            VilkaarsvurderingUtfall.OPPFYLT,
        )

        assertThrows<VirkningstidspunktSamsvarerIkke> {
            vilkaarsvurderingServiceImpl.sjekkGyldighetOgOppdaterBehandlingStatus(behandlingId, brukerTokenInfo)
        }
    }

    private fun revurderingUtenVirkningstidspunkt(
        sakType: SakType,
        revurderingsaarsak: Revurderingaarsak,
        prosesstype: Prosesstype = Prosesstype.MANUELL,
    ) = revurdering(
        sakId = sakId1,
        sakType = sakType,
        revurderingAarsak = revurderingsaarsak,
        virkningstidspunkt = null,
        prosesstype = prosesstype,
    )

    private fun lagreVilkaarsvurderingUtenVirkningstidspunkt(
        behandlingId: UUID,
        vilkaar: List<Vilkaar>,
        utfall: VilkaarsvurderingUtfall,
    ) {
        val vilkaarsvurdering =
            repository.opprettVilkaarsvurdering(
                Vilkaarsvurdering(
                    behandlingId = behandlingId,
                    grunnlagVersjon = 1L,
                    virkningstidspunkt = null,
                    vilkaar = vilkaar,
                ),
            )
        repository.lagreVilkaarsvurderingResultat(
            behandlingId = behandlingId,
            vilkaarsvurderingId = vilkaarsvurdering.id,
            virkningstidspunkt = null,
            resultat = vilkaarsvurderingResultat(utfall),
        )
    }

    private fun opprettVilkaarsvurderingMedVurderingOgResultat(
        behandlingId: UUID,
        vilkaar: List<Vilkaar>,
    ): Vilkaarsvurdering {
        val opprettetVilkaarsvudering =
            repository.opprettVilkaarsvurdering(
                Vilkaarsvurdering(
                    behandlingId = behandlingId,
                    grunnlagVersjon = 1L,
                    virkningstidspunkt = YearMonth.of(2024, Month.JANUARY),
                    vilkaar = vilkaar,
                ),
            )

        opprettetVilkaarsvudering.vilkaar.forEach { vilkaar ->
            vilkaarsvurderingServiceImpl.oppdaterVurderingPaaVilkaar(
                behandlingId,
                simpleSaksbehandler(),
                VurdertVilkaar(
                    vilkaar.id,
                    VilkaarTypeOgUtfall(vilkaar.hovedvilkaar.type, Utfall.OPPFYLT),
                    null,
                    VilkaarVurderingData("kommentar", LocalDateTime.now(), "saksbehandler"),
                ),
            )
        }

        return repository.lagreVilkaarsvurderingResultat(
            behandlingId = opprettetVilkaarsvudering.behandlingId,
            vilkaarsvurderingId = opprettetVilkaarsvudering.id,
            virkningstidspunkt = LocalDate.of(2024, 1, 1),
            resultat =
                VilkaarsvurderingResultat(
                    utfall = VilkaarsvurderingUtfall.OPPFYLT,
                    kommentar = "Oppfylt",
                    tidspunkt = LocalDateTime.now(),
                    saksbehandler = "Z123456",
                ),
        )
    }

    private fun ikkeGjeldendeVilkaar(): List<Vilkaar> =
        BarnepensjonVilkaar2024
            .inngangsvilkaar()
            .subList(0, 2) // Reduserer til de 3 første vilkårene
            .toMutableList()
            .apply {
                // Legger til et mocket vilkår
                add(
                    Vilkaar(
                        hovedvilkaar =
                            Delvilkaar(
                                type = VilkaarType.BP_FORMAAL,
                                tittel = "Tittel",
                                beskrivelse = "Beskrivelse",
                                spoersmaal = "Spørsmål",
                                lovreferanse =
                                    Lovreferanse(
                                        paragraf = "§ 18-1",
                                    ),
                            ),
                    ),
                )
            }

    private fun grunnlag() = GrunnlagTestData().hentOpplysningsgrunnlag()

    private fun behandling(
        behandlingStatus: BehandlingStatus = BehandlingStatus.OPPRETTET,
        virk: YearMonth = YearMonth.now(),
        behandlingstype: BehandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
        revurderingaarsak: Revurderingaarsak? = null,
    ) = mockk<Behandling> {
        every { id } returns behandlingId
        every { sak.id } returns sakId1
        every { sak.sakType } returns SakType.BARNEPENSJON
        every { prosesstype } returns Prosesstype.MANUELL
        every { status } returns behandlingStatus
        every { type } returns behandlingstype
        every { revurderingsaarsak() } returns revurderingaarsak
        every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt(virk)
    }

    private fun vurdering() =
        VilkaarVurderingData(
            kommentar = "kommentar",
            tidspunkt = LocalDateTime.now(),
            saksbehandler = "Z123456",
        )

    private fun assertIsSimilar(
        v1: Vilkaarsvurdering,
        v2: Vilkaarsvurdering,
    ) {
        Assertions.assertEquals(v1.resultat, v2.resultat)
        Assertions.assertEquals(v1.virkningstidspunkt, v2.virkningstidspunkt)
        Assertions.assertEquals(v1.grunnlagVersjon, v2.grunnlagVersjon)

        v1.vilkaar.forEach { v1Vilkaar ->
            val v2Vilkaar = v2.vilkaar.find { it.hovedvilkaar.type == v1Vilkaar.hovedvilkaar.type }
            Assertions.assertNotNull(v2Vilkaar)
            Assertions.assertEquals(v1Vilkaar.vurdering, v2Vilkaar?.vurdering)
            Assertions.assertEquals(v1Vilkaar.hovedvilkaar, v2Vilkaar?.hovedvilkaar)
            Assertions.assertEquals(v1Vilkaar.unntaksvilkaar, v2Vilkaar?.unntaksvilkaar)
        }
    }

    private fun opprettVilkaarsvurdering(): Vilkaarsvurdering =
        vilkaarsvurderingServiceImpl.opprettVilkaarsvurdering(behandlingId, brukerTokenInfo).vilkaarsvurdering

    private fun vilkaarsVurderingData() = VilkaarVurderingData("en kommentar", Tidspunkt.now().toLocalDatetimeUTC(), "saksbehandler")

    private fun vilkaarsvurderingResultat(utfall: VilkaarsvurderingUtfall) =
        VilkaarsvurderingResultat(
            utfall = utfall,
            kommentar = "Kommentar",
            tidspunkt = LocalDateTime.now(),
            saksbehandler = "Saksbehandler",
        )
}
