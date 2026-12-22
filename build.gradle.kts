import com.github.jk1.license.render.InventoryReportRenderer
import com.github.jk1.license.render.JsonReportRenderer
import com.github.jk1.license.render.ReportRenderer
import org.gradle.api.tasks.testing.logging.TestLogEvent

setupRepositories()
setupTestLogging()

fun hentAntallKjerner(): Int {
    val isGithubWorkflow = System.getenv("CI")
    if (isGithubWorkflow != null) {
        return Runtime.getRuntime().availableProcessors()
    }
    return Runtime.getRuntime().availableProcessors() / 2
}
plugins {
    alias(libs.plugins.license) apply true
    alias(libs.plugins.versions) apply true
}

licenseReport {
    renderers = arrayOf<ReportRenderer>(JsonReportRenderer(), InventoryReportRenderer())
    allowedLicensesFile = File("$projectDir/buildSrc/akseptable-lisenser.json")
}

fun Project.setupRepositories() {
    for (sub in subprojects) {
        sub.repositories {
            mavenCentral()
            maven {
                url = uri("https://maven.pkg.github.com/navikt/pensjon-etterlatte-felles")
                credentials {
                    username = "token"
                    password = System.getenv("GITHUB_TOKEN")
                }
            }
            maven {
                url = uri("https://maven.pkg.github.com/navikt/efterlatte-prosessering")
                credentials {
                    username = "x-access-token"
                    password = System.getenv("READER_TOKEN").orEmpty()
                }
            }
        }
    }
}

fun Project.setupTestLogging() {
    for (sub in subprojects) {
        sub.plugins.apply(
            libs.plugins.versions
                .get()
                .pluginId,
        )
        sub.tasks.withType<Test> {
            useJUnitPlatform()
            maxParallelForks = hentAntallKjerner()
            testLogging {
                if (System.getenv("CI") != null) {
                    events(TestLogEvent.FAILED)
                } else {
                    events(TestLogEvent.PASSED, TestLogEvent.SKIPPED, TestLogEvent.FAILED)
                }
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}
