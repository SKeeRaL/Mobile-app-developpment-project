plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
}

kotlin {
    jvmToolchain(17)
}

sourceSets {
    test {
        // The oracle's vectors are read in place; never copied (docs/test-vectors is owned by the kit).
        resources.srcDir(rootProject.file("docs/test-vectors"))
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

// SPEC 11: >= 95 % line coverage on the logic packages (DTOs excluded). `./gradlew :core:koverVerify`.
kover {
    reports {
        filters {
            excludes {
                packages("com.splittrip.core.api")
            }
        }
        verify {
            rule {
                minBound(95)
            }
        }
    }
}
