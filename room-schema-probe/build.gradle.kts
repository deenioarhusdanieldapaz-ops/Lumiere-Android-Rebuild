plugins {
    kotlin("jvm") version "2.4.21"
}

dependencies {
    implementation("com.google.devtools.ksp:symbol-processing-api:2.3.12")
}

kotlin {
    jvmToolchain(17)
}
