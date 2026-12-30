// Everything that touches a card: the USB reader's protocol, the two file systems, the doctor and the kits.
// Plain JVM and no Android, so that all of it is tested on card images, with fsck as the judge.
plugins { id("org.jetbrains.kotlin.jvm") }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies { testImplementation(kotlin("test")) }

tasks.test {
    useJUnitPlatform()
    systemProperty("junit.jupiter.execution.parallel.enabled", "true")
    systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
    maxHeapSize = "6g" // several 128 GB cards at once
    inputs.dir("src/test/kits").withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("testKits")
    inputs.dir(rootProject.file("kits")).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("kits")
    systemProperty("mlm.root", rootProject.projectDir.absolutePath)
    systemProperty("mlm.seed", System.getProperty("mlm.seed") ?: "0")
    systemProperty("mlm.rounds", System.getProperty("mlm.rounds") ?: "60")
    System.getProperty("mlm.only")?.let { systemProperty("mlm.only", it) }
    System.getProperty("mlm.dump")?.let { systemProperty("mlm.dump", it) }
    testLogging {
        events("failed", "skipped")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// The card reader as a program: the app's tests use it too
sourceSets["test"].kotlin.srcDir("src/fake/kotlin")
