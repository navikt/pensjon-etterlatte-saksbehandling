package no.nav.etterlatte.libs.common.oppgave

import no.nav.etterlatte.libs.common.Enhetsnummer
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.tidspunkt.toLocalDatetimeUTC
import no.nav.etterlatte.libs.common.tidspunkt.toTidspunkt
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.vedtaksvurdering.VedtakHendelse
import java.time.YearMonth
import java.util.UUID

data class OppgaveSaksbehandler(
    val ident: String,
    val navn: String? = null,
)

data class OppgaveIntern(
    val id: UUID,
    val status: Status,
    val enhet: Enhetsnummer,
    val sakId: SakId,
    val kilde: OppgaveKilde? = null,
    val type: OppgaveType,
    val saksbehandler: OppgaveSaksbehandler? = null,
    val forrigeSaksbehandlerIdent: String? = null,
    val referanse: String,
    val gjelderAar: Int? = null,
    val gruppeId: String?,
    val merknad: String? = null,
    val opprettet: Tidspunkt,
    val sakType: SakType,
    val fnr: String? = null,
    val frist: Tidspunkt?,
) {
    fun manglerSaksbehandler(): Boolean = saksbehandler == null

    fun erAvsluttet(): Boolean = status.erAvsluttet()

    fun erIkkeAvsluttet() = status.erIkkeAvsluttet()

    fun erAttestering(): Boolean = status == Status.ATTESTERING

    fun erFerdigstilt(): Boolean = status == Status.FERDIGSTILT

    fun typeKanAttesteres() =
        type in
            listOf(
                OppgaveType.FOERSTEGANGSBEHANDLING,
                OppgaveType.REVURDERING,
                OppgaveType.FORLENGET_OMS,
                OppgaveType.KRAVPAKKE_UTLAND,
                OppgaveType.TILBAKEKREVING,
                OppgaveType.KLAGE,
            )
}

data class OppgavebenkStats(
    val antallOppgavelistaOppgaver: Long,
    val antallMinOppgavelisteOppgaver: Long,
)

enum class Status {
    NY,
    UNDER_BEHANDLING,
    PAA_VENT,
    ATTESTERING,
    UNDERKJENT,
    FERDIGSTILT,
    FEILREGISTRERT,
    AVBRUTT,
    ;

    fun erAvsluttet(): Boolean =
        when (this) {
            NY,
            UNDER_BEHANDLING,
            PAA_VENT,
            ATTESTERING,
            UNDERKJENT,
            -> false

            FERDIGSTILT,
            FEILREGISTRERT,
            AVBRUTT,
            -> true
        }

    fun erIkkeAvsluttet(): Boolean = !erAvsluttet()
}

enum class OppgaveKilde {
    HENDELSE,
    DOEDSHENDELSE,
    BEHANDLING,
    GENERELL_BEHANDLING,
    EKSTERN,
    EESSI,
    TILBAKEKREVING,
    GJENOPPRETTING,
    SAKSBEHANDLER,
    BRUKERDIALOG,
    BRUKERDIALOG_SELVBETJENING,
}

enum class OppgaveType {
    FOERSTEGANGSBEHANDLING,
    REVURDERING,
    FORLENGET_OMS,
    VURDER_KONSEKVENS,
    GOSYS,
    KRAVPAKKE_UTLAND,
    KLAGE,
    KLAGE_SVAR_KABAL,
    TILBAKEKREVING,
    OMGJOERING,
    JOURNALFOERING,
    TILLEGGSINFORMASJON,
    GJENOPPRETTING_ALDERSOVERGANG, // Saker som ble opphørt i Pesys etter 18 år gammel regelverk
    MANGLER_SOEKNAD,
    AKTIVITETSPLIKT,
    AKTIVITETSPLIKT_12MND,
    AKTIVITETSPLIKT_REVURDERING,
    AKTIVITETSPLIKT_INFORMASJON_VARIG_UNNTAK,
    GENERELL_OPPGAVE,
    INNTEKTSOPPLYSNING,
    AARLIG_INNTEKTSJUSTERING,
    MANUELL_UTSENDING_BREV,
    OPPFOELGING,
    MELDT_INN_ENDRING,
    ETTEROPPGJOER,
    ETTEROPPGJOER_OPPRETT_REVURDERING,
    ;

    companion object {
        fun fra(
            behandlingType: BehandlingType,
            revurderingsaarsak: Revurderingaarsak? = null,
        ) = when (behandlingType) {
            BehandlingType.FØRSTEGANGSBEHANDLING -> {
                FOERSTEGANGSBEHANDLING
            }

            BehandlingType.REVURDERING -> {
                if (revurderingsaarsak == Revurderingaarsak.FORLENGET_OMS) FORLENGET_OMS else REVURDERING
            }
        }
    }

    fun senderStatistikk(): Boolean =
        when (this) {
            FOERSTEGANGSBEHANDLING,
            REVURDERING,
            FORLENGET_OMS,
            KLAGE,
            TILBAKEKREVING,
            -> true

            else -> false
        }
}

data class SaksbehandlerEndringDto(
    val saksbehandler: String,
)

data class RedigerFristRequest(
    val frist: Tidspunkt,
)

data class AvbrytAktivitetspliktoppgaveRequest(
    val merknad: String,
)

data class FerdigstillRequest(
    val merknad: String?,
)

data class SakIdOgReferanse(
    val sakId: SakId,
    val referanse: String,
)

data class VedtakEndringDTO(
    val sakIdOgReferanse: SakIdOgReferanse,
    val vedtakHendelse: VedtakHendelse,
    val vedtakType: VedtakType,
    val opphoerFraOgMed: YearMonth? = null,
)

data class NyOppgaveBulkDto(
    val merknad: String,
    val sakIds: List<SakId>,
    val type: OppgaveType,
    val kilde: OppgaveKilde,
)

data class NyOppgaveDto(
    val oppgaveKilde: OppgaveKilde?,
    val oppgaveType: OppgaveType,
    val merknad: String?,
    val referanse: String? = null,
    val frist: Tidspunkt? = null,
    val saksbehandler: String? = null,
    val gruppeId: String? = null,
)

fun opprettNyOppgaveMedReferanseOgSak(
    referanse: String,
    sak: Sak,
    kilde: OppgaveKilde?,
    type: OppgaveType,
    merknad: String?,
    frist: Tidspunkt? = null,
    saksbehandler: String? = null,
    gruppeId: String? = null,
    gjelderAar: Int? = null,
): OppgaveIntern {
    val opprettet = Tidspunkt.now()

    val oppgaveFrist = frist ?: standardfristForOppgave(opprettet, type)

    return OppgaveIntern(
        id = UUID.randomUUID(),
        status = Status.NY,
        enhet = sak.enhet,
        sakId = sak.id,
        kilde = kilde,
        saksbehandler = saksbehandler?.let { OppgaveSaksbehandler(ident = it) },
        referanse = referanse,
        gjelderAar = gjelderAar,
        gruppeId = gruppeId,
        merknad = merknad,
        opprettet = opprettet,
        sakType = sak.sakType,
        fnr = sak.ident,
        frist = oppgaveFrist,
        type = type,
    )
}

fun standardfristForOppgave(
    opprettet: Tidspunkt,
    oppgaveType: OppgaveType,
): Tidspunkt =
    when (oppgaveType) {
        OppgaveType.JOURNALFOERING -> opprettet.toLocalDatetimeUTC().plusDays(1L).toTidspunkt()
        else -> opprettet.toLocalDatetimeUTC().plusMonths(1L).toTidspunkt()
    }

enum class OppgaveSaksbehandlerFilter { ALLE, TILDELT, IKKE_TILDELT }

enum class OppgaveFristFilter { ALLE, HAR_PASSERT, MANGLER_FRIST }

enum class OppgaveOrderBy { OPPRETTET, FRIST, FNR }

data class OppgaveSoekRequest(
    val statuser: List<Status> = emptyList(),
    val typer: List<OppgaveType> = emptyList(),
    val saksbehandlerFilter: OppgaveSaksbehandlerFilter = OppgaveSaksbehandlerFilter.ALLE,
    val saksbehandlerIdent: String? = null,
    val kunInnloggetBruker: Boolean = false,
    val sakType: SakType? = null,
    val enhet: String? = null,
    val fristFilter: OppgaveFristFilter = OppgaveFristFilter.ALLE,
    val sakEllerFnr: String? = null,
    val side: Int = 0,
    val antall: Int = 20,
    val orderBy: OppgaveOrderBy = OppgaveOrderBy.OPPRETTET,
    val orderAsc: Boolean = false,
)

data class OppgaveSoekRespons(
    val oppgaver: List<OppgaveIntern>,
    val totaltAntall: Long,
)
