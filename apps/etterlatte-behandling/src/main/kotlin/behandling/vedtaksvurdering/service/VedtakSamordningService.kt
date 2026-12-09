package no.nav.etterlatte.behandling.vedtaksvurdering.service

import no.nav.etterlatte.behandling.vedtaksvurdering.Vedtak
import no.nav.etterlatte.behandling.vedtaksvurdering.VedtakInnhold
import no.nav.etterlatte.behandling.vedtaksvurdering.Vedtakstidslinje
import no.nav.etterlatte.behandling.vedtaksvurdering.VedtaksvurderingRepository
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.sak.VedtakSak
import no.nav.etterlatte.libs.common.vedtak.AvkortetYtelsePeriode
import no.nav.etterlatte.libs.common.vedtak.Behandling
import no.nav.etterlatte.libs.common.vedtak.Utbetalingsperiode
import no.nav.etterlatte.libs.common.vedtak.VedtakSamordningDto
import no.nav.etterlatte.libs.common.vedtak.VedtakSamordningPeriode
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class VedtakSamordningService(
    private val repository: VedtaksvurderingRepository,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun hentVedtak(vedtakId: Long): VedtakSamordningDto? {
        logger.debug("Henter vedtak med id=$vedtakId")
        return repository.hentVedtak(vedtakId)?.let {
            val avkortetYtelsePerioder = repository.hentAvkortetYtelsePerioder(setOf(vedtakId))
            it.toSamordningsvedtakDto(avkortetYtelsePerioder)
        }
    }

    fun hentVedtaksliste(
        fnr: Folkeregisteridentifikator,
        sakType: SakType,
        fomDato: LocalDate,
    ): List<VedtakSamordningDto> {
        val sakId =
            repository
                .hentFerdigstilteVedtakForPerson(fnr, sakType)

        return sammenstiltVedtaksliste(
            vedtakListe = sakId,
            tilOgMedBehandlingId = null,
            fomDato = fomDato,
        )
    }

    fun hentVedtaksliste(
        sakId: SakId,
        fomDato: LocalDate,
        tilOgMedBehandlingId: UUID? = null,
    ): List<VedtakSamordningDto> {
        logger.debug("Henter og sammenstiller vedtaksliste")
        val ferdigstilteVedtak =
            repository
                .hentFerdigstilteVedtak(sakId)

        return sammenstiltVedtaksliste(ferdigstilteVedtak, tilOgMedBehandlingId, fomDato)
    }

    fun sammenstiltVedtaksliste(
        vedtakListe: List<Vedtak>,
        tilOgMedBehandlingId: UUID?,
        fomDato: LocalDate,
    ): List<VedtakSamordningDto> {
        val sammenstiltVedtaksliste =
            Vedtakstidslinje(
                vedtakListe
                    .begrensTilOgMedBehandling(tilOgMedBehandlingId),
            ).sammenstill(YearMonth.of(fomDato.year, fomDato.month))

        val avkortetYtelsePerioderByVedtak =
            repository
                .hentAvkortetYtelsePerioder(sammenstiltVedtaksliste.map { it.id }.toSet())
                .groupBy { it.vedtakId }

        return sammenstiltVedtaksliste.map {
            val avkortetYtelsePerioder = avkortetYtelsePerioderByVedtak[it.id] ?: emptyList()
            it.toSamordningsvedtakDto(avkortetYtelsePerioder)
        }
    }
}

/**
 * Avgrenser vedtakene til de som er attestert til og med [tilOgMedBehandlingId] sitt vedtak.
 */
private fun List<Vedtak>.begrensTilOgMedBehandling(tilOgMedBehandlingId: UUID?): List<Vedtak> {
    if (tilOgMedBehandlingId == null) {
        return this
    }
    val tilOgMedVedtak =
        firstOrNull { it.behandlingId == tilOgMedBehandlingId && it.attestasjon != null }
            ?: throw InternfeilException(
                "Fant ingen attestert vedtak for behandling=$tilOgMedBehandlingId å avgrense vedtakstidslinjen til",
            )
    return filter {
        it.attestasjon != null && !it.attestasjon.tidspunkt.isAfter(tilOgMedVedtak.attestasjon!!.tidspunkt)
    }
}

private fun Vedtak.toSamordningsvedtakDto(avkortetYtelsePerioder: List<AvkortetYtelsePeriode>): VedtakSamordningDto {
    val innhold = innhold as VedtakInnhold.Behandling

    return VedtakSamordningDto(
        vedtakId = id,
        fnr = soeker.value,
        status = status,
        sak = VedtakSak(soeker.value, sakType, sakId),
        type = type,
        vedtakFattet = vedtakFattet,
        attestasjon = attestasjon,
        behandling =
            Behandling(
                innhold.behandlingType,
                behandlingId,
                innhold.revurderingAarsak,
            ),
        virkningstidspunkt = innhold.virkningstidspunkt,
        beregning = innhold.beregning,
        perioder =
            avkortetYtelsePerioder
                // Vi har allerede fjernet overlappende utbetalingsperioder i tidslinjen for vedtak
                .filter { it.fom in innhold.utbetalingsperioder.map { it.periode.fom } }
                .map { it.toSamordningVedtakPeriode(innhold.utbetalingsperioder) },
    )
}

private fun AvkortetYtelsePeriode.toSamordningVedtakPeriode(utbetalingsperioder: List<Utbetalingsperiode>): VedtakSamordningPeriode {
    val justertPeriode = utbetalingsperioder.firstOrNull { this.fom == it.periode.fom }

    return VedtakSamordningPeriode(
        fom = fom,
        tom = justertPeriode?.periode?.tom ?: tom,
        ytelseFoerAvkorting = ytelseFoerAvkorting,
        ytelseEtterAvkorting = ytelseEtterAvkorting,
    )
}
