package no.nav.etterlatte.behandling.forlengetoms

import no.nav.etterlatte.behandling.hendelse.getUUID
import no.nav.etterlatte.behandling.objectMapper
import no.nav.etterlatte.common.ConnectionAutoclosing
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.database.setJsonb
import no.nav.etterlatte.libs.database.single
import no.nav.etterlatte.libs.database.singleOrNull
import tools.jackson.module.kotlin.readValue
import java.sql.ResultSet
import java.util.UUID

class ForlengetOmsDao(
    private val connectionAutoclosing: ConnectionAutoclosing,
) {
    private val kolonner = "behandling_id, aktivitet, begrunnelse, utfall, vedtaksperiode_begrunnelse, opprettet, endret"

    fun hentAktivitetOgUtfall(behandlingId: UUID): AktivitetOgUtfall? =
        connectionAutoclosing.hentConnection { connection ->
            connection
                .prepareStatement(
                    """
                    SELECT $kolonner
                    FROM forlenget_oms_vurdering
                    WHERE behandling_id = ?
                    """.trimIndent(),
                ).use { statement ->
                    statement.setObject(1, behandlingId)
                    statement.executeQuery().use { resultSet ->
                        resultSet.singleOrNull { toAktivitetOgUtfall() }
                    }
                }
        }

    /**
     * Lagrer vurderingen av aktivitet. Et tidligere lagret utfall fjernes, fordi det gjaldt en annen vurdering.
     */
    fun lagreAktivitet(
        behandlingId: UUID,
        aktivitet: ForlengetOmsAktivitet,
        begrunnelse: String,
        kilde: Grunnlagsopplysning.Saksbehandler,
    ): AktivitetOgUtfall =
        connectionAutoclosing.hentConnection { connection ->
            connection
                .prepareStatement(
                    """
                    INSERT INTO forlenget_oms_vurdering
                        (behandling_id, aktivitet, begrunnelse, utfall, opprettet, endret)
                    VALUES (?, ?, ?, NULL, ?, ?)
                    ON CONFLICT (behandling_id) DO UPDATE SET
                        aktivitet = excluded.aktivitet,
                        begrunnelse = excluded.begrunnelse,
                        utfall = NULL,
                        endret = excluded.endret
                    RETURNING $kolonner
                    """.trimIndent(),
                ).use { statement ->
                    statement.setObject(1, behandlingId)
                    statement.setJsonb(2, aktivitet)
                    statement.setString(3, begrunnelse)
                    statement.setJsonb(4, kilde)
                    statement.setJsonb(5, kilde)
                    statement.executeQuery().use { resultSet ->
                        resultSet.single { toAktivitetOgUtfall() }
                    }
                }
        }

    fun lagreUtfall(
        behandlingId: UUID,
        utfall: ForlengetOmsUtfall,
        vedtaksperiodeBegrunnelse: String,
        kilde: Grunnlagsopplysning.Saksbehandler,
    ): AktivitetOgUtfall =
        connectionAutoclosing.hentConnection { connection ->
            connection
                .prepareStatement(
                    """
                    UPDATE forlenget_oms_vurdering
                    SET utfall = ?, vedtaksperiode_begrunnelse = ?, endret = ?
                    WHERE behandling_id = ?
                    RETURNING $kolonner
                    """.trimIndent(),
                ).use { statement ->
                    statement.setString(1, utfall.name)
                    statement.setString(2, vedtaksperiodeBegrunnelse)
                    statement.setJsonb(3, kilde)
                    statement.setObject(4, behandlingId)
                    statement.executeQuery().use { resultSet ->
                        resultSet.single { toAktivitetOgUtfall() }
                    }
                }
        }

    private fun ResultSet.toAktivitetOgUtfall() =
        AktivitetOgUtfall(
            behandlingId = getUUID("behandling_id"),
            aktivitet = objectMapper.readValue(getString("aktivitet")),
            begrunnelse = getString("begrunnelse"),
            utfall = getString("utfall")?.let { ForlengetOmsUtfall.valueOf(it) },
            vedtaksperiodeBegrunnelse = getString("vedtaksperiode_begrunnelse"),
            opprettet = objectMapper.readValue(getString("opprettet")),
            endret = objectMapper.readValue(getString("endret")),
        )
}
