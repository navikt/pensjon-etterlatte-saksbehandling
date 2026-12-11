plugins {
    id("etterlatte.common")
    id("etterlatte.postgres")
}

dependencies {
    implementation(project(":libs:saksbehandling-common"))
    implementation(project(":libs:etterlatte-kafka"))
    implementation(project(":libs:etterlatte-ktor"))
    implementation(project(":libs:etterlatte-database"))
    implementation(project(":libs:etterlatte-sporingslogg"))
    implementation(project(":libs:rapidsandrivers-extras"))
    implementation(project(":libs:etterlatte-jobs"))
    implementation(project(":libs:etterlatte-behandling-model"))
    implementation(project(":libs:etterlatte-oppgave-model"))
    implementation(project(":libs:etterlatte-funksjonsbrytere"))
    implementation(project(":libs:etterlatte-pdl-model"))
    implementation(project(":libs:etterlatte-vedtaksvurdering-model"))
    implementation(project(":libs:etterlatte-institusjonsopphold-model"))
    implementation(project(":libs:etterlatte-tilbakekreving-model"))
    implementation(project(":libs:etterlatte-brev-model"))
    implementation(project(":libs:etterlatte-vilkaarsvurdering-model"))
    implementation(project(":libs:etterlatte-tidshendelser-model"))
    implementation(project(":libs:etterlatte-trygdetid-model"))
    implementation(project(":libs:etterlatte-beregning-model"))
    implementation(project(":libs:etterlatte-omregning-model"))
    implementation(project(":libs:etterlatte-inntektsjustering-model"))
    implementation(project(":libs:etterlatte-brev-model"))
    implementation(project(":libs:etterlatte-vedtaksvurdering-model"))
    implementation(project(":libs:etterlatte-regler"))

    implementation(libs.prosessering.core)
    implementation(libs.prosessering.postgres)
    implementation(libs.prosessering.ktor)

    implementation(libs.cache.caffeine)
    implementation(libs.navfelles.tokenvalidationktor) {
        exclude("io.ktor", "ktor-server")
    }

    implementation(libs.brevbaker.api)

    implementation(libs.database.kotliquery)

    testImplementation(libs.ktor.clientcontentnegotiation)
    testImplementation(libs.ktor.clientmock)
    testImplementation(libs.ktor.servertests)
    testImplementation(libs.ktor.jackson)
    testImplementation(libs.navfelles.mockoauth2server)
    testImplementation(libs.test.kotest.assertionscore)
    testImplementation(project(":libs:etterlatte-funksjonsbrytere"))
    testImplementation(testFixtures((project(":libs:etterlatte-ktor"))))
    testImplementation(testFixtures(project(":libs:etterlatte-database")))
    testImplementation(testFixtures((project(":libs:etterlatte-funksjonsbrytere"))))
    testImplementation(testFixtures((project(":libs:saksbehandling-common"))))
    testImplementation(libs.test.navfelles.rapidsandriversktor)
    testImplementation(project(":apps:etterlatte-beregning")) {
        isTransitive = false
        attributes {
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.CLASSES))
        }
    }
}

tasks {
    withType<Test> {
        useJUnitPlatform()
        maxParallelForks = 1
    }

    register<Test>("beregningProduksjonsreglerTest") {
        description = "Sammenligner beregningsflytene med uendrede produksjonsregler i en egen JVM"
        group = "verification"
        testClassesDirs =
            sourceSets.test
                .get()
                .output.classesDirs
        classpath = sourceSets.test.get().runtimeClasspath
        environment("TEST_RUNNER", "true")
        filter {
            includeTestsMatching("no.nav.etterlatte.modules.beregning.BeregningDatakildeIntegrationTest")
        }
        useJUnitPlatform {
            includeTags("beregning-produksjonsregler")
        }
    }

    test {
        maxParallelForks = 2
        dependsOn("beregningProduksjonsreglerTest")
        useJUnitPlatform {
            excludeTags("beregning-produksjonsregler")
        }
    }
}
