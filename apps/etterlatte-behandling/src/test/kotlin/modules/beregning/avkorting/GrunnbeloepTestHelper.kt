package no.nav.etterlatte.modules.beregning.avkorting

import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import no.nav.etterlatte.grunnbeloep.Grunnbeloep
import no.nav.etterlatte.libs.regler.Regel
import no.nav.etterlatte.libs.regler.RegelMeta
import no.nav.etterlatte.libs.regler.RegelReferanse
import no.nav.etterlatte.libs.regler.definerKonstant
import no.nav.etterlatte.libs.regler.velgNyesteGyldige
import no.nav.etterlatte.modules.beregning.avkorting.regler.grunnbeloep
import no.nav.etterlatte.modules.beregning.grunnbeloep.GrunnbeloepRepository

fun mockGrunnbeloepForAvkorting(historiskeGrunnbeloep: List<Grunnbeloep>) {
    mockkObject(GrunnbeloepRepository)
    every { GrunnbeloepRepository.historiskeGrunnbeloep } returns historiskeGrunnbeloep
    mockGrunnbeloepRegel(grunnbeloep, historiskeGrunnbeloep)
}

inline fun <reified G> mockGrunnbeloepRegel(
    regel: Regel<G, Grunnbeloep>,
    historiskeGrunnbeloep: List<Grunnbeloep>,
    historiskRegelId: String = "REGEL-GRUNNBELOEP",
) {
    val testRegel =
        RegelMeta(
            gjelderFra = regel.gjelderFra,
            beskrivelse = regel.beskrivelse,
            regelReferanse = regel.regelReferanse,
        ) velgNyesteGyldige
            historiskeGrunnbeloep.map { beloep ->
                definerKonstant<G, Grunnbeloep>(
                    gjelderFra = beloep.dato.atDay(1),
                    beskrivelse = "Grunnbeløp gyldig fra ${beloep.dato.atDay(1)}",
                    regelReferanse = RegelReferanse(id = historiskRegelId),
                    verdi = beloep,
                )
            }

    mockkObject(regel)
    every { regel.accept(any()) } answers { testRegel.accept(firstArg()) }
    every { regel.anvend(any(), any()) } answers { testRegel.anvend(firstArg(), secondArg()).copy(regel = regel) }
}

fun unmockGrunnbeloepForAvkorting() {
    unmockkObject(GrunnbeloepRepository, grunnbeloep)
}
