plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    `maven-publish`
}

group = "xyz.xenondevs"
version = "1.5"

dependencies {
    api(libs.slf4j.api)
    implementation(libs.bundles.ktor)
    implementation(libs.gson)
    implementation(libs.commons.compress)
}

java {
    withSourcesJar()
}

kotlin {
    jvmToolchain(25)
}

publishing {
    repositories {
        maven {
            name = "xenondevs"
            url = uri("https://repo.xenondevs.xyz/releases/")
            credentials(PasswordCredentials::class)
        }
    }
    
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}
