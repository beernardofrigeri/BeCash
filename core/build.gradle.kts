// Regras e cálculos em Kotlin puro (sem Android): reaproveitáveis numa futura versão para computador.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

providers.gradleProperty("becashBuildDir").orNull?.let {
    layout.buildDirectory.set(file("$it-core"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
