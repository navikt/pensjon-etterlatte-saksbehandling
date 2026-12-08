package no.nav.etterlatte.brev.batch

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.etterlatte.libs.common.toJson
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.UUID
import javax.sql.DataSource

class BrevBatchDaoRetryTest {
    private val request = BrevBatchService.normaliser(batchRequest())
    private val fingeravtrykk = BrevBatchService.fingeravtrykk(request)

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `rollback og lukking skjer foer nytt forsoek med samme idempotensnoekkel`(feilVedCommit: Boolean) {
        val dataSource = mockk<DataSource>()
        val foerste = mockk<Connection>(relaxUnitFun = true)
        val andre = mockk<Connection>(relaxUnitFun = true)
        val batchId = UUID.randomUUID()
        val noekkel = UUID.randomUUID()
        val foersteInsert = eksisterendeBatch(foerste, batchId)
        val andreInsert = eksisterendeBatch(andre, batchId)
        val feil = PSQLException("Konflikt", PSQLState.SERIALIZATION_FAILURE)
        every { dataSource.connection } returnsMany listOf(foerste, andre)
        if (feilVedCommit) {
            every { foerste.commit() } throws feil
        } else {
            every { foersteInsert.executeUpdate() } throws feil
        }

        val resultat = BrevBatchDao(dataSource).opprett("innsender", noekkel, request, fingeravtrykk)

        assertEquals(batchId, resultat)
        verify(exactly = 2) { dataSource.connection }
        verifyOrder {
            dataSource.connection
            foerste.autoCommit = false
            foersteInsert.executeUpdate()
            foerste.rollback()
            foerste.close()
            dataSource.connection
            andre.autoCommit = false
            andreInsert.executeUpdate()
            andre.commit()
            andre.close()
        }
        listOf(foersteInsert, andreInsert).forEach { statement ->
            verify(exactly = 1) {
                statement.setString(2, "innsender")
                statement.setObject(3, noekkel)
                statement.setString(4, fingeravtrykk)
                statement.setString(5, request.toJson())
            }
        }
        verify(exactly = if (feilVedCommit) 1 else 0) { foerste.commit() }
        verify(exactly = 0) { andre.rollback() }
    }

    private fun eksisterendeBatch(
        connection: Connection,
        batchId: UUID,
    ): PreparedStatement {
        val insert = mockk<PreparedStatement>(relaxUnitFun = true)
        val select = mockk<PreparedStatement>(relaxUnitFun = true)
        val resultat = mockk<ResultSet>(relaxUnitFun = true)
        every { connection.prepareStatement(match { it.startsWith("INSERT INTO brev_batch(") }) } returns insert
        every { connection.prepareStatement(match { it.startsWith("SELECT id, fingeravtrykk") }) } returns select
        every { insert.executeUpdate() } returns 0
        every { select.executeQuery() } returns resultat
        every { resultat.next() } returns true
        every { resultat.getString("fingeravtrykk") } returns fingeravtrykk
        every { resultat.getObject("id", UUID::class.java) } returns batchId
        return insert
    }
}
