import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

buildscript {
    configurations.classpath { resolutionStrategy.activateDependencyLocking() }
}

plugins {
    `java-library`
    jacoco
    alias(libs.plugins.spotless)
    alias(libs.plugins.errorprone)
}

group = "com.udibo"
version = "0.1.0-SNAPSHOT"
description = "HTTP errors as RFC 9457 Problem Details"

repositories { mavenCentral() }

dependencyLocking { lockAllConfigurations() }

java {
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    implementation(libs.jackson.core)
    api(libs.jspecify)
    compileOnly(libs.servlet.api)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.servlet.api)
    testRuntimeOnly(libs.junit.launcher)

    errorprone(libs.errorprone.core)
    errorprone(libs.nullaway)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    options.errorprone {
        disableWarningsInGeneratedCode = true
        check("NullAway", CheckSeverity.ERROR)
        option("NullAway:OnlyNullMarked", "true")
        option("NullAway:JSpecifyMode", "true")
    }
}

tasks.named<JavaCompile>("compileTestJava") {
    // Tests read the shared vectors with loose, checked-at-runtime JSON.
    options.errorprone.check("NullAway", CheckSeverity.OFF)
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).apply {
        addBooleanOption("Xdoclint:all", true)
        addBooleanOption("Werror", true)
        encoding = "UTF-8"
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("udibo.conformance.dir", rootDir.resolve("../conformance").absolutePath)
    finalizedBy(tasks.jacocoTestReport)
}

jacoco { toolVersion = libs.versions.jacoco.get() }

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports { xml.required = true }
}

tasks.jacocoTestCoverageVerification {
    violationRules {
        rule {
            limit { counter = "LINE"; minimum = "0.90".toBigDecimal() }
            limit { counter = "BRANCH"; minimum = "0.85".toBigDecimal() }
        }
    }
}

tasks.check { dependsOn(tasks.jacocoTestCoverageVerification) }

spotless {
    java {
        googleJavaFormat(libs.versions.google.java.format.get())
        target("src/**/*.java", "scripts/**/*.java")
    }
    kotlinGradle { target("*.gradle.kts") }
}

// `./gradlew resolveAndLockAll --write-locks` refreshes gradle.lockfile after a version change.
tasks.register("resolveAndLockAll") {
    notCompatibleWithConfigurationCache("resolves every configuration at execution time")
    doFirst { require(gradle.startParameter.isWriteDependencyLocks) { "run with --write-locks" } }
    doLast { configurations.filter { it.isCanBeResolved }.forEach { it.resolve() } }
}
