plugins {
    id("etterlatte.common")
}

repositories {
    maven("https://maven.pkg.github.com/navikt/teamdokumenthandtering-avro-schemas")
    maven("https://packages.confluent.io/maven/")
}

dependencies {
    implementation(project(":libs:saksbehandling-common"))
    implementation(project(":libs:etterlatte-ktor"))
    implementation(project(":libs:etterlatte-kafka"))
    implementation(project(":libs:etterlatte-oppgave-model"))
    implementation(project(":libs:etterlatte-behandling-model"))

    implementation(libs.kafka.avro) {
        exclude("org.apache.commons", "commons-compress")
    }
    implementation(libs.commons.compress)

    implementation(libs.kafka.avroserializer)

    implementation(libs.teamdokumenthandtering.avroschemas)

    testImplementation(libs.ktor.servertests)
    testImplementation(libs.ktor.clientmock)
    testRuntimeOnly(libs.test.junit.platform.launcher)
}

tasks.test {
    // Avro lagrer klassegodkjenninger globalt i JVM-en, uten automatisk nullstilling mellom tester.
    // JoarkhendelseKonsumentAvroTest forventer at Joark-klassen avvises frem til konsumenten
    // registrerer den. Har en annen test allerede registrert klassen, feiler denne kontrollen.
    // En egen JVM per testklasse hindrer at tidligere godkjenninger gir falske testfeil.
    forkEvery = 1
}
