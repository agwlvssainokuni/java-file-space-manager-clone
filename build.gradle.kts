/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import net.ltgt.gradle.errorprone.errorprone

plugins {
    `java-library`
    `java-test-fixtures`
    id("net.ltgt.errorprone") version "4.3.0"
    id("com.diffplug.spotless") version "7.2.1"
    jacoco
}

group = "cherry.filespace"
version = "0.0.0"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    api("org.jspecify:jspecify:1.0.0")
    errorprone("com.google.errorprone:error_prone_core:2.53.0")
    errorprone("com.uber.nullaway:nullaway:0.14.4")
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation(testFixtures(project()))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testFixturesApi("com.tngtech.archunit:archunit-junit5:1.5.1")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.compileJava {
    options.errorprone {
        option("NullAway:OnlyNullMarked", "true")
        option("NullAway:JSpecifyMode", "true")
        error("NullAway")
    }
}

tasks.compileTestFixturesJava {
    options.errorprone.disable("NullAway")
}

tasks.compileTestJava {
    options.errorprone.disable("NullAway")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.test {
    doFirst {
        systemProperty("nullawayProbeClasspath",
            files(configurations.annotationProcessor, configurations.compileClasspath).asPath)
    }
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        html.required = true
        xml.required = true
    }
}

jacoco {
    toolVersion = "0.8.16"
}

spotless {
    java {
        target("src/**/*.java", "src/main/java/**/package-info.java",
            "src/test/resources/nullaway-probe/**/*.java")
        licenseHeaderFile(rootProject.file("LICENSE_HEADER"), "(package |@org\\.jspecify)")
    }
    format("gradle") {
        target("*.gradle.kts")
        licenseHeaderFile(rootProject.file("LICENSE_HEADER"), "(import |plugins \\{|rootProject\\.name)")
    }
}
