plugins {
    `kotlin-dsl`
}

dependencies {
    // Reads class files for verifyApiLinkage. 9.11 reads Java 25 class files (Paper 26.x).
    implementation("org.ow2.asm:asm:9.11.1")
}

kotlin {
    jvmToolchain(21)
}
