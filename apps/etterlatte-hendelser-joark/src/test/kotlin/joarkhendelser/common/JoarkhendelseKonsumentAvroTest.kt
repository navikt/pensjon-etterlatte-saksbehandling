package no.nav.etterlatte.joarkhendelser.common

import io.confluent.kafka.serializers.KafkaAvroDeserializer
import io.confluent.kafka.serializers.KafkaAvroSerializer
import io.mockk.mockk
import no.nav.etterlatte.kafka.Avrokonstanter
import no.nav.joarkjournalfoeringhendelser.JournalfoeringHendelseRecord
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.common.serialization.StringDeserializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Properties
import java.util.UUID

internal class JoarkhendelseKonsumentAvroTest {
    private val topic = "teamdokumenthandtering.aapen-dok-journalfoering"

    // Avro-oppsettet speiler KafkaEnvironment, men bruker Confluents innebygde Schema Registry-mock
    private val avroKonfig =
        mapOf(
            Avrokonstanter.SCHEMA_REGISTRY_URL_CONFIG to "mock://${UUID.randomUUID()}",
            Avrokonstanter.SPECIFIC_AVRO_READER_CONFIG to true,
        )

    @Test
    fun `JournalfoeringHendelseRecord avvises foer konsumenten er opprettet og kan deserialiseres etterpaa`() {
        val hendelse = journalfoeringHendelse()
        val serializer = KafkaAvroSerializer().apply { configure(avroKonfig, false) }
        val deserializer = KafkaAvroDeserializer().apply { configure(avroKonfig, false) }

        // Forutsetter at ingen annen test i samme JVM har opprettet JoarkhendelseKonsument
        val feilFoerRegistrering = assertThrows<Exception> { serializer.serialize(topic, hendelse) }
        assertInstanceOf(SecurityException::class.java, rotaarsak(feilFoerRegistrering))

        val konsument = opprettKonsument()
        try {
            val lest = deserializer.deserialize(topic, serializer.serialize(topic, hendelse))

            assertInstanceOf(JournalfoeringHendelseRecord::class.java, lest)
            assertEquals(hendelse, lest)
        } finally {
            konsument.consumer.close()
            serializer.close()
            deserializer.close()
        }
    }

    private fun opprettKonsument() =
        JoarkhendelseKonsument(
            topic = topic,
            kafkaProperties =
                Properties().apply {
                    put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092")
                    put(ConsumerConfig.GROUP_ID_CONFIG, "joarkhendelse-avro-test")
                    put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java)
                    put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer::class.java)
                    putAll(avroKonfig)
                },
            joarkHendelseHandler = mockk(),
        )

    private fun journalfoeringHendelse() =
        JournalfoeringHendelseRecord
            .newBuilder()
            .setHendelsesId(UUID.randomUUID().toString())
            .setVersjon(1)
            .setHendelsesType("JournalpostMottatt")
            .setJournalpostId(123456789L)
            .setJournalpostStatus("MOTTATT")
            .setTemaGammelt("EYB")
            .setTemaNytt("EYB")
            .setMottaksKanal("NAV_NO")
            .setKanalReferanseId("kanalReferanseId")
            .setBehandlingstema("ab0255")
            .build()

    private fun rotaarsak(feil: Throwable): Throwable = generateSequence(feil) { it.cause }.last()
}
