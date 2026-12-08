import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

buildscript {
    configurations.classpath { resolutionStrategy.activateDependencyLocking() }
}

plugins {
    `java-library`
    `maven-publish`
    signing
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

// Javadoc examples live in src/snippets and are compiled, so every example tracks the API.
val snippets: SourceSet = sourceSets.create("snippets") {
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
}

dependencies {
    "snippetsCompileOnly"(libs.servlet.api)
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
        // Flags external snippets (class=... region=...), which javadoc resolves and checks.
        disable("InvalidSnippet")
        option("NullAway:OnlyNullMarked", "true")
        option("NullAway:JSpecifyMode", "true")
    }
}

tasks.named<JavaCompile>("compileTestJava") {
    // Tests read the shared vectors with loose, checked-at-runtime JSON.
    options.errorprone.check("NullAway", CheckSeverity.OFF)
}

tasks.named<Javadoc>("javadoc") {
    dependsOn(tasks.named("compileSnippetsJava"))
    (options as StandardJavadocDocletOptions).addStringOption(
        "-snippet-path", snippets.java.srcDirs.first().absolutePath)
}

tasks.check { dependsOn(tasks.named("compileSnippetsJava"), tasks.javadoc) }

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

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            pom {
                name = "udibo-http-error"
                description = project.description
                url = "https://github.com/udibo/http-error"
                licenses {
                    license {
                        name = "MIT"
                        url = "https://github.com/udibo/http-error/blob/main/LICENSE"
                    }
                }
                developers {
                    developer {
                        id = "udibo"
                        name = "Udibo"
                        url = "https://udibo.com"
                    }
                }
                scm {
                    url = "https://github.com/udibo/http-error"
                    connection = "scm:git:https://github.com/udibo/http-error.git"
                    developerConnection = "scm:git:ssh://git@github.com/udibo/http-error.git"
                }
                issueManagement {
                    system = "GitHub"
                    url = "https://github.com/udibo/http-error/issues"
                }
            }
        }
    }
    repositories {
        // A local Maven layout: the clean-consumer build reads it, and the release workflow
        // zips it for the Central Publisher Portal. Nothing here uploads anywhere.
        maven {
            name = "staging"
            url = uri(layout.buildDirectory.dir("staging-deploy"))
        }
    }
}

// Signing runs only when the release workflow supplies a key; local and CI builds stay unsigned.
signing {
    val key = providers.environmentVariable("JAVA_SIGNING_KEY").orNull
    if (key != null) {
        useInMemoryPgpKeys(key, providers.environmentVariable("JAVA_SIGNING_PASSWORD").orNull)
        sign(publishing.publications["maven"])
    }
}

// The version comes from a `java/vX.Y.Z` tag in the release workflow.
providers.gradleProperty("releaseVersion").orNull?.let { version = it }
