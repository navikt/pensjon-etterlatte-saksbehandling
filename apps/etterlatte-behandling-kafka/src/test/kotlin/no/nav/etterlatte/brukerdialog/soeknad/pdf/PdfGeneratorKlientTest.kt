package no.nav.etterlatte.brukerdialog.soeknad.pdf

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.content.TextContent
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.funksjonsbrytere.PdfgenrsFeatureToggle
import no.nav.etterlatte.libs.common.event.SoeknadInnsendt
import no.nav.etterlatte.libs.common.innsendtsoeknad.ForventetInntektTilNesteAar
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.FritekstSvar
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.InnsendtSoeknad
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.Opplysning
import no.nav.etterlatte.libs.common.innsendtsoeknad.forlengetomstillingsstoenad.ForlengetOmstillingsstoenad
import no.nav.etterlatte.libs.common.objectMapper
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tools.jackson.module.kotlin.treeToValue

internal class PdfGeneratorKlientTest {
    @Test
    fun `Sender begge aars inntekt til PDF-generering for forlenget OMS`() =
        runBlocking {
            val hendelse = objectMapper.readTree(javaClass.getResource("/innsendtsoeknad/forlenget_omstillingsstoenad.json")!!.readText())
            val original = objectMapper.treeToValue<ForlengetOmstillingsstoenad>(hendelse[SoeknadInnsendt.skjemaInfoKey])
            val soeknad =
                original.copy(
                    inntektNesteAar =
                        ForventetInntektTilNesteAar(
                            arbeidsinntekt = Opplysning(FritekstSvar("345000")),
                            naeringsinntekt = null,
                            afpInntekt = null,
                            inntektFraUtland = null,
                            andreInntekter = null,
                            noeSomKanPaavirkeInntekten = null,
                        ),
                )
            val pdf = "%PDF-1.7".toByteArray()
            HttpClient(
                MockEngine { request ->
                    assertEquals(
                        "http://ey-pdfgenrs/api/v1/genpdf/eypdfgen/forlenget_omstillingsstoenad_v1",
                        request.url.toString(),
                    )
                    val payload = objectMapper.readTree(assertInstanceOf(TextContent::class.java, request.body).text)
                    assertEquals(
                        original.inntekt.arbeidsinntekt!!
                            .svar.innhold,
                        payload["inntekt"]["arbeidsinntekt"]["svar"]["innhold"].textValue(),
                    )
                    assertEquals(
                        "345000",
                        payload["inntektNesteAar"]["arbeidsinntekt"]["svar"]["innhold"].textValue(),
                    )
                    respond(pdf)
                },
            ).use { httpClient ->
                val klient =
                    PdfGeneratorKlient(
                        httpClient,
                        "http://ey-pdfgen/api/v1/genpdf/eypdfgen",
                        "http://ey-pdfgenrs/api/v1/genpdf/eypdfgen",
                        { it == "forlenget_omstillingsstoenad_v1" },
                    )
                assertArrayEquals(pdf, klient.genererPdf(soeknad, "forlenget_omstillingsstoenad_v1"))
            }
        }

    @ParameterizedTest
    @CsvSource(
        "forlenget_omstillingsstoenad_v1, false, ey-pdfgenrs",
        "omstillingsstoenad_v1, false, ey-pdfgen",
        "omstillingsstoenad_v1, true, ey-pdfgenrs",
    )
    fun `bruker pdfgenrs for forlenget OMS og beholder bryterstyring for eksisterende maler`(
        mal: String,
        bryterAktiv: Boolean,
        forventetHost: String,
    ) = runBlocking {
        val featureToggleService = mockk<FeatureToggleService>()
        every { featureToggleService.isEnabled(any(), false, any()) } returns bryterAktiv
        val pdf = "%PDF-1.7".toByteArray()
        val hendelse = objectMapper.readTree(javaClass.getResource("/innsendtsoeknad/forlenget_omstillingsstoenad.json")!!.readText())
        val soeknad = objectMapper.treeToValue<InnsendtSoeknad>(hendelse[SoeknadInnsendt.skjemaInfoKey])

        HttpClient(
            MockEngine {
                assertEquals("http://$forventetHost/api/v1/genpdf/eypdfgen/$mal", it.url.toString())
                respond(pdf)
            },
        ).use { httpClient ->
            val klient =
                PdfGeneratorKlient(
                    httpClient,
                    "http://ey-pdfgen/api/v1/genpdf/eypdfgen",
                    "http://ey-pdfgenrs/api/v1/genpdf/eypdfgen",
                    { PdfgenrsFeatureToggle.brukPdfgenrs(it, featureToggleService) },
                )

            assertArrayEquals(pdf, klient.genererPdf(soeknad, mal))
        }
    }
}
