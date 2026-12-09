package no.nav.etterlatte.modules.behandling.aktivitetsplikt.vurdering

import no.nav.etterlatte.common.ConnectionAutoclosing
import no.nav.etterlatte.libs.common.aktivitetsplikt.UnntakFraAktivitetDto
import no.nav.etterlatte.libs.common.aktivitetsplikt.UnntakFraAktivitetsplikt
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.krev
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.database.setSakId
import no.nav.etterlatte.libs.database.singleOrNull
import no.nav.etterlatte.libs.database.toList
import no.nav.etterlatte.modules.behandling.aktivitetsplikt.AktivitetspliktVurderingOpprettetDato
import no.nav.etterlatte.modules.behandling.hendelse.getUUID
import no.nav.etterlatte.modules.behandling.objectMapper
import tools.jackson.module.kotlin.readValue
import java.sql.Date
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID

class AktivitetspliktUnntakDao(
    private val connectionAutoclosing: ConnectionAutoclosing,
) {
    fun upsertUnntak(
        unntak: LagreAktivitetspliktUnntak,
        sakId: SakId,
        kilde: Grunnlagsopplysning.Kilde,
        oppgaveId: UUID? = null,
        behandlingId: UUID? = null,
    ) = connectionAutoclosing.hentConnection {
        if (oppgaveId == null && behandlingId == null) {
            throw InternfeilException(
                "Mottok både oppgaveId og behandlingId for oppdatering av unntak. " +
                    "Unntak er koblet på enten oppgave eller behandling.",
            )
        }
        if (oppgaveId != null && behandlingId != null) {
            throw InternfeilException("Må koble unntak på en behandling eller en oppgave")
        }

        with(it) {
            val stmt =
                prepareStatement(
                    """
                        INSERT INTO aktivitetsplikt_unntak(id, sak_id, behandling_id, oppgave_id, unntak, fom, tom, opprettet, endret, beskrivelse) 
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                        unntak = excluded.unntak,
                        fom = excluded.fom,
                        tom = excluded.tom,
                        endret = excluded.endret,
                        beskrivelse = excluded.beskrivelse
                    """.trimMargin(),
                )
            stmt.setObject(1, unntak.id ?: UUID.randomUUID())
            stmt.setSakId(2, sakId)
            stmt.setObject(3, behandlingId)
            stmt.setObject(4, oppgaveId)
            stmt.setString(5, unntak.unntak.name)
            stmt.setDate(6, unntak.fom?.let { fom -> Date.valueOf(fom) })
            stmt.setDate(7, unntak.tom?.let { tom -> Date.valueOf(tom) })
            stmt.setString(8, kilde.toJson())
            stmt.setString(9, kilde.toJson())
            stmt.setString(10, unntak.beskrivelse)

            stmt.executeUpdate()
        }
    }

    fun slettUnntakForBehandling(
        unntakId: UUID,
        behandlingId: UUID,
    ) = connectionAutoclosing.hentConnection {
        with(it) {
            val stmt =
                prepareStatement(
                    """
                        DELETE FROM aktivitetsplikt_unntak
                        WHERE id = ? AND behandling_id = ?
                    """.trimMargin(),
                )
            stmt.setObject(1, unntakId)
            stmt.setObject(2, behandlingId)

            val endret = stmt.executeUpdate()
            krev(endret == 1) {
                "Fant ingen unntak for behandlingId: $behandlingId unntakid: $unntakId"
            }
        }
    }

    fun slettUnntakForOppgave(
        oppgaveId: UUID,
        unntakId: UUID,
    ) {
        connectionAutoclosing.hentConnection {
            with(it) {
                val stmt =
                    prepareStatement(
                        """
                        DELETE FROM aktivitetsplikt_unntak
                        WHERE id = ? AND oppgave_id = ?
                        """.trimIndent(),
                    )
                stmt.setObject(1, unntakId)
                stmt.setObject(2, oppgaveId)

                val endret = stmt.executeUpdate()
                krev(endret == 1) {
                    "Fant ingen unntak for oppgaveId: $oppgaveId unntakid: $unntakId"
                }
            }
        }
    }

    fun hentUnntakForOppgave(oppgaveId: UUID): List<AktivitetspliktUnntak> =
        connectionAutoclosing.hentConnection {
            with(it) {
                val stmt =
                    prepareStatement(
                        """
                        SELECT id, sak_id, behandling_id, oppgave_id, unntak, fom, tom, opprettet, endret, beskrivelse
                        FROM aktivitetsplikt_unntak
                        WHERE oppgave_id = ?
                        """.trimMargin(),
                    )
                stmt.setObject(1, oppgaveId)

                stmt.executeQuery().toList { toUnntak() }
            }
        }

    fun hentNyesteUnntak(sakId: SakId): List<AktivitetspliktUnntak> =
        connectionAutoclosing.hentConnection {
            with(it) {
                val stmt =
                    prepareStatement(
                        """
                        SELECT behandling_id, oppgave_id FROM aktivitetsplikt_unntak
                        WHERE sak_id = ?
                        ORDER BY endret::jsonb ->> 'tidspunkt' DESC
                        LIMIT 1
                        """.trimIndent(),
                    )
                stmt.setSakId(1, sakId)
                val (behandlingId, oppgaveId) =
                    stmt.executeQuery().singleOrNull {
                        getString("behandling_id") to getString("oppgave_id")
                    } ?: return@hentConnection emptyList()

                if (behandlingId != null) {
                    hentUnntakForBehandling(UUID.fromString(behandlingId))
                } else {
                    krevIkkeNull(oppgaveId) {
                        "Har en vurdering av aktivitet som ikke er knyttet til en oppgave eller en behandling"
                    }
                    hentUnntakForOppgave(UUID.fromString(oppgaveId))
                }
            }
        }

    fun hentUnntakForBehandling(behandlingId: UUID): List<AktivitetspliktUnntak> =
        connectionAutoclosing.hentConnection {
            with(it) {
                val stmt =
                    prepareStatement(
                        """
                        SELECT id, sak_id, behandling_id, oppgave_id, unntak, fom, tom, opprettet, endret, beskrivelse
                        FROM aktivitetsplikt_unntak
                        WHERE behandling_id = ?
                        """.trimMargin(),
                    )
                stmt.setObject(1, behandlingId)

                stmt.executeQuery().toList { toUnntak() }
            }
        }

    fun kopierUnntakTilBehandling(
        unntakId: UUID,
        behandlingId: UUID,
    ) = connectionAutoclosing.hentConnection {
        with(it) {
            val stmt =
                prepareStatement(
                    """
                    INSERT INTO aktivitetsplikt_unntak(id, sak_id, behandling_id, unntak, fom, tom, opprettet, endret, beskrivelse)
                    SELECT gen_random_uuid(), sak_id, ?, unntak, fom, tom, opprettet, endret, beskrivelse
                    FROM aktivitetsplikt_unntak
                    WHERE id = ?
                    """.trimMargin(),
                )
            stmt.setObject(1, behandlingId)
            stmt.setObject(2, unntakId)

            stmt.executeUpdate()
        }
    }

    fun kopierUnntakTilOppgave(
        unntakId: UUID,
        oppgaveId: UUID,
    ) = connectionAutoclosing.hentConnection {
        with(it) {
            val stmt =
                prepareStatement(
                    """
                    INSERT INTO aktivitetsplikt_unntak(id, sak_id, oppgave_id, unntak, fom, tom, opprettet, endret, beskrivelse)
                    SELECT gen_random_uuid(), sak_id, ?, unntak, fom, tom, opprettet, endret, beskrivelse
                    FROM aktivitetsplikt_unntak
                    WHERE id = ?
                    """.trimMargin(),
                )
            stmt.setObject(1, oppgaveId)
            stmt.setObject(2, unntakId)

            stmt.executeUpdate()
        }
    }

    private fun ResultSet.toUnntak() =
        AktivitetspliktUnntak(
            id = getUUID("id"),
            sakId = SakId(getLong("sak_id")),
            behandlingId = getString("behandling_id")?.let { UUID.fromString(it) },
            oppgaveId = getString("oppgave_id")?.let { UUID.fromString(it) },
            unntak = AktivitetspliktUnntakType.valueOf(getString("unntak")),
            fom = getDate("fom")?.toLocalDate(),
            tom = getDate("tom")?.toLocalDate(),
            opprettet = objectMapper.readValue(getString("opprettet")),
            endret = objectMapper.readValue(getString("endret")),
            beskrivelse = getString("beskrivelse"),
        )
}

data class AktivitetspliktUnntak(
    val id: UUID,
    val sakId: SakId,
    val behandlingId: UUID? = null,
    val oppgaveId: UUID? = null,
    val unntak: AktivitetspliktUnntakType,
    val fom: LocalDate?,
    val tom: LocalDate?,
    override val opprettet: Grunnlagsopplysning.Kilde,
    val endret: Grunnlagsopplysning.Kilde?,
    val beskrivelse: String,
) : AktivitetspliktVurderingOpprettetDato {
    fun toDto(): UnntakFraAktivitetDto =
        UnntakFraAktivitetDto(
            unntak =
                when (this.unntak) {
                    AktivitetspliktUnntakType.OMSORG_BARN_UNDER_ETT_AAR -> {
                        UnntakFraAktivitetsplikt.OMSORG_BARN_UNDER_ETT_AAR
                    }

                    AktivitetspliktUnntakType.OMSORG_BARN_SYKDOM -> {
                        UnntakFraAktivitetsplikt.OMSORG_BARN_SYKDOM
                    }

                    AktivitetspliktUnntakType.MANGLENDE_TILSYNSORDNING_SYKDOM -> {
                        UnntakFraAktivitetsplikt.MANGLENDE_TILSYNSORDNING_SYKDOM
                    }

                    AktivitetspliktUnntakType.SYKDOM_ELLER_REDUSERT_ARBEIDSEVNE -> {
                        UnntakFraAktivitetsplikt.SYKDOM_ELLER_REDUSERT_ARBEIDSEVNE
                    }

                    AktivitetspliktUnntakType.GRADERT_UFOERETRYGD -> {
                        UnntakFraAktivitetsplikt.GRADERT_UFOERETRYGD
                    }

                    AktivitetspliktUnntakType.MIDLERTIDIG_SYKDOM -> {
                        UnntakFraAktivitetsplikt.MIDLERTIDIG_SYKDOM
                    }

                    AktivitetspliktUnntakType.FOEDT_1963_ELLER_TIDLIGERE_OG_LAV_INNTEKT -> {
                        UnntakFraAktivitetsplikt.FOEDT_1963_ELLER_TIDLIGERE_OG_LAV_INNTEKT
                    }
                },
            fom = fom,
            tom = tom,
        )
}

data class LagreAktivitetspliktUnntak(
    val id: UUID? = null,
    val unntak: AktivitetspliktUnntakType,
    val fom: LocalDate?,
    val tom: LocalDate?,
    val beskrivelse: String,
)

enum class AktivitetspliktUnntakType(
    val lesbartNavn: String,
) {
    OMSORG_BARN_UNDER_ETT_AAR("Omsorg for barn under ett år"),
    OMSORG_BARN_SYKDOM("Omsorg for barn som har sykdom, skade eller funksjonshemming"),
    MANGLENDE_TILSYNSORDNING_SYKDOM("Manglende tilsynsordning ved sykdom"),
    SYKDOM_ELLER_REDUSERT_ARBEIDSEVNE("Bruker har sykdom, redusert arbeidsevne, AAP"),
    GRADERT_UFOERETRYGD("Gradert uføretrygd"),
    MIDLERTIDIG_SYKDOM("Midlertidig sykdom"),
    FOEDT_1963_ELLER_TIDLIGERE_OG_LAV_INNTEKT("Bruker er født i 1963 eller tidligere og har lav inntekt"),
}
