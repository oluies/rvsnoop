// Copyright: Copyright © 2006-2010 Ian Phillips and Örjan Lundberg.
// License:   Apache Software License (Version 2.0)
//
// ============================================================================================
// DRAFT — feature 001-gradle-build-automation.
// Authored by /speckit-implement WITHOUT a build environment (no Gradle, no JDK 17, no network,
// no proprietary TIBCO jars). It has NOT been compiled, run, or verified. Treat every choice
// below as a reviewable proposal, especially: dependency coordinates (see gradle/libs.versions.toml
// and research.md R2), the Java 17 runtime compatibility of Guice/db4o (research.md R3), and the
// PMD ruleset (research.md R4). Do NOT delete build.xml / lib/*.jar until this is proven (task
// T017 cut-over is intentionally not performed).
// ============================================================================================

plugins {
    java
    application
    pmd
    // SpotBugs (maintained successor to the FindBugs the Ant build used). Community plugin —
    // version must be confirmed/resolvable. Commented until verified to keep the script loadable.
    // id("com.github.spotbugs") version "6.0.18"
}

group = "org.rvsnoop"
version = "1.6.2"

java {
    toolchain {
        // Maintainer decision (clarification 2026-06-09): Java 17 floor via toolchains.
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

repositories {
    mavenCentral()
    // Some mapped/legacy coordinates may live in other public repos; add as confirmed by T005.
}

// --- Non-standard source layout (matches the existing Ant project) -----------------------------
sourceSets {
    named("main") {
        java.setSrcDirs(listOf("src/main"))
        // Packaged resources: icons/banners under src/resources, plus *.properties co-located in
        // src/main (excluding commons-logging.properties), mirroring the Ant `jar` target.
        resources.setSrcDirs(listOf("src/resources"))
    }
    named("test") {
        java.setSrcDirs(listOf("src/test"))
        resources.setSrcDirs(listOf("src/test"))
    }
}

dependencies {
    implementation(libs.log4j)
    implementation(libs.beansbinding)
    implementation(libs.bsaf)
    implementation(libs.commons.cli)
    implementation(libs.db4o)
    implementation(libs.eventbus)
    implementation(libs.glazedlists)
    implementation(libs.guava)
    implementation(libs.guice)
    implementation(libs.jgoodies.forms)
    implementation(libs.xom)

    testImplementation(libs.junit)

    // Proprietary TIBCO jars — never committed; resolved from an external location (local path
    // property / env, or secured CI directory). compileOnly + test runtime, like the Ant build.
    val tibrv = tibcoJar("tibrvJar", "TIBRV_JAR", "tibrvj.jar")
    val tibsdk = tibcoJar("tibsdkJar", "TIBSDK_JAR", "TIBCOrt.jar")
    compileOnly(files(tibrv, tibsdk))
    testRuntimeOnly(files(tibrv, tibsdk))
}

// Resolve a proprietary jar from a -P property or environment variable. Does NOT fail at
// configuration time (so tasks that don't need it still run); compile/test fail clearly via the
// doFirst check below when the jar is genuinely absent (FR-005 / FR-015).
fun tibcoJar(propName: String, envName: String, displayName: String): String {
    val fromProp = findProperty(propName) as String?
    val fromEnv = System.getenv(envName)
    return fromProp ?: fromEnv ?: ""
}

fun assertTibcoPresent() {
    listOf("tibrvJar" to "tibrvj.jar", "tibsdkJar" to "TIBCOrt.jar").forEach { (prop, name) ->
        val path = (findProperty(prop) as String?) ?: ""
        require(path.isNotBlank() && file(path).exists()) {
            "Required proprietary TIBCO library '$name' not found. Set -P$prop=<path> or the " +
                "matching env var. It is intentionally not bundled in this repository."
        }
    }
}

application {
    mainClass.set("org.rvsnoop.ui.RvSnoopApplication")
}

tasks.named<JavaCompile>("compileJava") {
    doFirst { assertTibcoPresent() }
}

tasks.named<ProcessResources>("processResources") {
    // Co-located *.properties from src/main (the Ant jar packaged these), minus the logging file.
    from("src/main") {
        include("**/*.properties")
        exclude("commons-logging.properties")
    }
}

tasks.named<Test>("test") {
    useJUnit() // JUnit 4.4
    // RecordLedgerTest is abstract in the Ant build; exclude it.
    exclude("org/rvsnoop/RecordLedgerTest.class")
}

tasks.named<Jar>("jar") {
    manifest {
        attributes(
            "Implementation-Title" to "RvSnoop",
            "Implementation-Version" to version,
            "Implementation-Vendor" to "Örjan Lundberg & Ian Phillips",
            "Implementation-URL" to "http://rvsnoop.org/",
        )
    }
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).apply {
        author(true)
        version(true)
        use(true)
        // protected access, matching the Ant javadoc target
        // (StandardJavadocDocletOptions defaults to protected)
    }
}

pmd {
    isIgnoreFailures = true // report-only parity (Ant `analyze` produced reports, not gates)
    ruleSetFiles = files("etc/rvsnoop.pmd")
    ruleSets = emptyList() // use only the project ruleset
    // NOTE: etc/rvsnoop.pmd uses PMD 4.2-era syntax; pin toolVersion or migrate the ruleset
    // (research.md R4) before relying on this.
}

// `distZip` / `distTar` come from the application plugin and bundle the jar + runtime libs.
// The bin/ launch scripts, docs, and -src.zip from the Ant `dist` target still need wiring here.
// TODO(T015): extend the distribution to match the rvsnoop-<version> layout once the build runs.
